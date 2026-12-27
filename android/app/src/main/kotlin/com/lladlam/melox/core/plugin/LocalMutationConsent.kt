package com.lladlam.melox.core.plugin

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** Explicit rehearsal/owner-supplied entry. No auto-discovery, installer or saved approval.
 * prepare off-main; show on a resumed activity. All repository/OS-grant/IPC work stays off-main. */
internal class LocalMutationConsent private constructor(private val prompt:SignedLocalMutation.Prompt,
    private val alive:AtomicBoolean, private val serial: (()->JSONObject)->JSONObject) {
    private val shown=AtomicBoolean()
    fun show(activity:Activity,onResult:(Result<JSONObject>)->Unit) {
        check(Looper.myLooper()==Looper.getMainLooper() && !activity.isDestroyed && !activity.isFinishing &&
            shown.compareAndSet(false,true))
        val d=prompt.display
        // Avoid ambiguous controls, including bidi overrides, in arbitrary playlist names.
        fun safe(raw:String)=buildString { raw.forEach { c ->
            if(c.isISOControl() || Character.getType(c)==Character.FORMAT.toInt()) append("\\u%04X".format(c.code)) else append(c)
        } }
        val i=JSONObject(d.intent)
        val op=when(d.method) {
            "createPlaylist" -> "创建歌单"; "renamePlaylist" -> "重命名歌单"; "deletePlaylist" -> "删除歌单（不删除音乐文件）"
            "addTrackToPlaylist" -> "向歌单添加歌曲"; "removePlaylistMember" -> "从歌单移除一个成员"
            else -> "调整歌单成员位置"
        }
        val text=buildString {
            appendLine("操作：$op")
            for((k,label) in listOf("playlistId" to "歌单 ID","name" to "名称","fileKey" to "歌曲 ID",
                "member" to "成员","anchor" to "参照成员","before" to "移至参照成员之前")) {
                if(i.has(k)) append(label).append("：").appendLine(safe(i.get(k).toString()))
            }
            appendLine("来源：${d.source}");appendLine("本地资料版本：${safe(d.ownerRevision)}")
            appendLine("安装版本：${safe(d.installationRevision)}");appendLine("发布者指纹：${d.publisher}")
            append("插件包 SHA-256：${d.digest}")
        }
        val submitted=AtomicBoolean()
        val closed=AtomicBoolean()
        val main=Handler(Looper.getMainLooper())
        lateinit var watcher:Application.ActivityLifecycleCallbacks
        fun close(){ if(closed.compareAndSet(false,true))activity.application.unregisterActivityLifecycleCallbacks(watcher) }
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
        lateinit var dialog:AlertDialog
        dialog=AlertDialog.Builder(activity).setTitle("允许本次歌单修改？").setMessage(text)
            .setNegativeButton("取消",null).setPositiveButton("仅允许这一次"){_,_->
                if(dialog.window?.decorView?.let {it.isShown && it.hasWindowFocus()} != true ||
                    activity.isFinishing || activity.isDestroyed) alive.set(false)
                if(submitted.compareAndSet(false,true)) Thread({
                    val result=runCatching {
                        check(alive.get())
                        val trial=prompt.confirmFromNativeGesture(d)
                        serial { LocalMutationWorker.run(activity.applicationContext,trial,alive::get) }
                    }
                    alive.set(false)
                    main.post{close();if(!activity.isDestroyed&&!activity.isFinishing)onResult(result)}
                },"melox-local-playlist-consent").start()
            }.create()
        dialog.setOnDismissListener {if(!submitted.get()){
            alive.set(false);close()
            if(!activity.isFinishing&&!activity.isDestroyed)onResult(Result.failure(IllegalStateException("PERMISSION_DENIED")))
        }}
        try {
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured=true
        } catch(e:Exception){alive.set(false);close();throw e}
    }
    companion object {
        fun prepare(context:android.content.Context,review:SignedLocalMutation,action:SignedLocalMutation.Action, serial:(()->JSONObject)->JSONObject):LocalMutationConsent {
            check(Looper.myLooper()!=Looper.getMainLooper())
            val alive=AtomicBoolean(true)
            return LocalMutationConsent(review.prompt(context,action,alive::get),alive,serial)
        }
    }
}
