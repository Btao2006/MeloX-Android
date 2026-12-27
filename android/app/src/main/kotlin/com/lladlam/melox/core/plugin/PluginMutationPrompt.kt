package com.lladlam.melox.core.plugin

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Optional owner-initiated signed trial. No production registration, default route or automatic
 * confirmation. prepare is called off-main; only tapping the native positive button creates a ticket. */
internal class PluginMutationPrompt private constructor(
    private val review: PluginMutationReview,
    private val displayed: PluginScopedMutation.Binding,
    private val port: PluginScopedMutation.Port,
    private val alias:String, private val accountLabel:String,
    private val current:()->Boolean,
    private val alive:AtomicBoolean, private val serialize: (()->JSONObject)->JSONObject,
) {
    private val shown=AtomicBoolean()
    fun show(activity:Activity,onResult:(Result<JSONObject>)->Unit) {
        check(Looper.myLooper()==Looper.getMainLooper() && !activity.isFinishing && !activity.isDestroyed)
        check(current() && shown.compareAndSet(false,true))
        val submitted=AtomicBoolean()
        val closed=AtomicBoolean()
        val handler=Handler(Looper.getMainLooper())
        lateinit var watcher:Application.ActivityLifecycleCallbacks
        fun close() {if(closed.compareAndSet(false,true))activity.application.unregisterActivityLifecycleCallbacks(watcher)}
        watcher=object:Application.ActivityLifecycleCallbacks {
            override fun onActivityPaused(a:Activity){if(a===activity){alive.set(false);if(!submitted.get())close()}}
            override fun onActivityDestroyed(a:Activity)=onActivityPaused(a)
            override fun onActivityCreated(a:Activity,b:Bundle?){}
            override fun onActivityStarted(a:Activity){}
            override fun onActivityResumed(a:Activity){}
            override fun onActivityStopped(a:Activity){}
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
        }
        activity.application.registerActivityLifecycleCallbacks(watcher)
        val id=review.arguments.getValue("id") as String
        val favorite=review.arguments.getValue("favorite")==true
        val summary=listOf("账号：$accountLabel","插件：${displayed.scope.source}","目标：$id",
            "操作："+if(favorite)"添加收藏" else "取消收藏","发布者指纹：${review.publisher}","此包 SHA-256：${review.digest}").joinToString("\n")
        lateinit var dialog:AlertDialog
        dialog=AlertDialog.Builder(activity).setTitle("仅允许本次更改？").setMessage(summary)
            .setNegativeButton("取消",null).setPositiveButton("仅允许这一次"){_,_->
                if(submitted.compareAndSet(false,true)) {
                    val gesture=runCatching {
                        check(current() && !activity.isFinishing && !activity.isDestroyed && dialog.window?.decorView?.let { it.isShown && it.hasWindowFocus() } == true)
                        PluginScopedMutation.Ticket.fromExplicitConsent(displayed,review.arguments)
                    }
                    if(gesture.isFailure){alive.set(false);close();onResult(Result.failure(IllegalStateException("PERMISSION_DENIED")))}
                    else Thread({
                        val result=runCatching {
                            serialize {
                                val approved=review.confirm(review.publisher,displayed,review.arguments,gesture.getOrThrow(),port)
                                PluginMutationWorker.run(activity.applicationContext,approved,
                                    JSONArray().put(JSONObject().put("id",id)).put(favorite),alias,current)
                            }
                        }
                        alive.set(false)
                        handler.post {close();if(!activity.isDestroyed&&!activity.isFinishing)onResult(result)}
                    },"melox-mutation-consent").start()
                }
            }.create()
        dialog.setOnDismissListener {if(!submitted.get()){alive.set(false);close();if(!activity.isFinishing&&!activity.isDestroyed)onResult(Result.failure(IllegalStateException("PERMISSION_DENIED")))}}
        try {
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialog.show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured=true
        } catch(e:Exception){alive.set(false);close();throw e}
    }
    companion object {
        fun prepare(epoch:()->Boolean, serialize:(()->JSONObject)->JSONObject, archive:ByteArray, expectedPublisher:String, policy:CatalogScope,
            port:PluginScopedMutation.Port, publicAccountAlias:String, accountLabel:String, id:String, favorite:Boolean):PluginMutationPrompt {
            check(Looper.myLooper()!=Looper.getMainLooper())
            require(publicAccountAlias.matches(Regex("[A-Za-z][A-Za-z0-9.-]{0,63}")) &&
                accountLabel.length in 1..80 && accountLabel.none {it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()} &&
                id.matches(Regex("[A-Za-z0-9_.:-]{1,128}")))
            val alive=AtomicBoolean(true)
            // Dialog and ServiceConnection run on main: check only in-memory lifecycle state there.
            val current={alive.get() && epoch()}
            check(port.isCurrent())
            val bound=port.binding
            val review=PluginMutationReview.open(archive,expectedPublisher,policy,bound,id,favorite,current)
            require(port.arguments==review.arguments)
            return PluginMutationPrompt(review,bound,port,publicAccountAlias,accountLabel,current,alive,serialize)
        }
    }
}
