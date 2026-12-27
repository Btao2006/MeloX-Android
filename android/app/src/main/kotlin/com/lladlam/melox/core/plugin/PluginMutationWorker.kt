package com.lladlam.melox.core.plugin

import android.content.*
import android.os.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Separate caller/binder mode, not a catalogRead and never an arbitrary V1 operation.
 * No guest result is accepted as evidence that a side effect succeeded. Run off-main. */
internal object PluginMutationWorker {
    fun run(context:Context, trial:PluginMutationReview.Trial, args:JSONArray, publicAccountAlias:String, current:()->Boolean):JSONObject {
        require(publicAccountAlias.matches(Regex("[A-Za-z][A-Za-z0-9.-]{0,63}")))
        val app=context.applicationContext
        val token=UUID.randomUUID().toString()
        val thread=HandlerThread("melox-mutation-trial").apply {start()}
        val done=CountDownLatch(1)
        val completed=AtomicBoolean(false)
        val end=AtomicBoolean(false)
        val remote=AtomicReference<Messenger?>()
        var uid:Int?=null
        var called=false
        fun stop(ok:Boolean) {if(end.compareAndSet(false,true)){completed.set(ok);done.countDown()}}
        val reply=Messenger(Handler(thread.looper){m->
            try{
                if(!PluginIpcPolicy.validToken(token,m.data.getString("invocation"))||m.sendingUid<0||m.sendingUid==Process.myUid())return@Handler true
                if(uid==null)uid=m.sendingUid
                if(uid!=m.sendingUid || end.get())return@Handler true
                check(current())
                when(m.what){
                    PluginIsolatedService.HTTP_REQUEST->{
                        val raw=requireNotNull(m.data.getString("json"))
                        check(!called && PluginIpcPolicy.validHostCall(m.arg1,1,raw.toByteArray().size));called=true
                        PluginJson.check(raw,48*1024)
                        val receipt=trial.onMessage(JSONObject(raw))
                        check(current()&&!end.get())
                        requireNotNull(remote.get()).send(Message.obtain(null,PluginIsolatedService.HTTP_RESULT).apply{
                            arg1=1;data=Bundle().apply{putString("invocation",token);putString("json",JSONObject().put("ok",true).put("value",receipt).toString())}
                        })
                    }
                    PluginIsolatedService.RESULT-> stop(m.data.getString("error")==null && m.data.getString("json")=="null")
                    else->stop(false)
                }
            }catch(_:Exception){stop(false)}
            true
        })
        val connection=object:ServiceConnection{
            override fun onServiceConnected(name:ComponentName,binder:IBinder){
                try{
                    check(current()&&!end.get())
                    val w=Messenger(binder);remote.set(w)
                    w.send(Message.obtain(null,PluginIsolatedService.INVOKE).apply{
                        replyTo=reply;data=Bundle().apply {putString("script",trial.script);putString("method","setFavorite")
                            putString("args",args.toString());putString("invocation",token);putBoolean("mutationOnly",true);putString("publicAccountAlias",publicAccountAlias)}
                    })
                }catch(_:Exception){stop(false)}
            }
            override fun onServiceDisconnected(name:ComponentName)=stop(false)
            override fun onNullBinding(name:ComponentName)=stop(false)
            override fun onBindingDied(name:ComponentName)=stop(false)
        }
        var bound=false
        try {
            val complete=try {
            if(current()) bound=app.bindService(Intent(app,PluginIsolatedService::class.java),connection,Context.BIND_AUTO_CREATE)
            var left=24
            while(bound && current() && left-->0 && !done.await(500,TimeUnit.MILLISECONDS)) { /* bounded wait; cancellation cannot replay */ }
            bound && completed.get() && current()
            } catch(_:InterruptedException){Thread.currentThread().interrupt();false}
              catch(_:Exception){false}
            return trial.onClosed(complete)
        }
        finally {
            stop(false)
            if(!completed.get())runCatching{remote.get()?.send(Message.obtain(null,PluginIsolatedService.CANCEL).apply{data=Bundle().apply{putString("invocation",token)}})}
            if(bound)runCatching{app.unbindService(connection)}
            thread.quitSafely()
        }
    }
}
