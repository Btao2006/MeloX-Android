package com.lladlam.melox.core.plugin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Catalog-only IPC: no access to the V1 HTTP, media, accounts, storage or OS-effect dispatcher. */
internal object PluginCatalogWorker {
    fun run(context: Context, script: String, dispatch: PluginDispatch, catalog: PluginScopedCatalog?,
        interrupt: AtomicReference<(() -> Unit)?>): String {
        require(script.toByteArray(Charsets.UTF_8).size <= PluginIsolatedService.MAX_BYTES)
        val accepting = AtomicBoolean(true)
        fun current() = accepting.get() && dispatch.isCurrent() && catalog?.isCurrent() != false
        check(current()) { "CANCELLED" }
        // This function enters on the IO dispatcher. Native index/identity checks must not block the
        // platform main thread that reports the Binder connection. This boolean exposes no data;
        // the privileged handler checks the live session again before and after each real read.
        val showRead = catalog?.available == true
        val token = UUID.randomUUID().toString()
        val thread = HandlerThread("melox-scoped-catalog").apply { start() }
        val done = CountDownLatch(1)
        val result = AtomicReference<String?>()
        val failure = AtomicReference<Exception?>()
        val remote = AtomicReference<Messenger?>()
        val seen = mutableSetOf<Int>()
        var uid: Int? = null
        fun fail(error: Exception) { accepting.set(false); failure.compareAndSet(null, error); done.countDown() }
        val reply = Messenger(Handler(thread.looper) { message ->
            try {
                if (!current()) { fail(IllegalStateException("CANCELLED")); return@Handler true }
                if (!PluginIpcPolicy.validToken(token, message.data.getString("invocation")) ||
                    message.sendingUid < 0 || message.sendingUid == android.os.Process.myUid()) return@Handler true
                if (uid == null) uid = message.sendingUid
                if (uid != message.sendingUid) return@Handler true
                when (message.what) {
                    PluginIsolatedService.RESULT -> {
                        val error = message.data.getString("error")
                        if (error != null) fail(IllegalStateException(PluginIpcPolicy.errorCode(error)))
                        else {
                            val raw = requireNotNull(message.data.getString("json")); PluginJson.check(raw)
                            result.set(raw); accepting.set(false); done.countDown()
                        }
                    }
                    PluginIsolatedService.HTTP_REQUEST -> {
                        val raw = requireNotNull(message.data.getString("json"))
                        check(PluginIpcPolicy.validHostCall(message.arg1, seen.size + 1, raw.toByteArray(Charsets.UTF_8).size) && seen.add(message.arg1))
                        PluginJson.check(raw, 48 * 1024)
                        val session = checkNotNull(catalog) { "PERMISSION_DENIED" }
                        val data = session.read(JSONObject(raw), ::current)
                        check(current()) { "CANCELLED" }
                        requireNotNull(remote.get()).send(Message.obtain(null, PluginIsolatedService.HTTP_RESULT).apply {
                            arg1 = message.arg1
                            this.data = Bundle().apply {
                                putString("invocation", token)
                                putString("json", JSONObject().put("ok", true).put("value", data).toString())
                            }
                        })
                    }
                }
            } catch (e: Exception) { fail(e) }
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                try {
                    check(accepting.get() && dispatch.isCurrent()) { "CANCELLED" }
                    val worker = Messenger(binder)
                    remote.set(worker)
                    worker.send(Message.obtain(null, PluginIsolatedService.INVOKE).apply {
                        replyTo = reply
                        data = Bundle().apply {
                            putString("script", script); putString("method", dispatch.method)
                            putString("args", dispatch.arguments().toString()); putString("invocation", token)
                            putBoolean("catalogOnly", true); putBoolean("catalogRead", showRead)
                        }
                    })
                } catch (e: Exception) { fail(e) }
            }
            override fun onServiceDisconnected(name: ComponentName) = fail(IllegalStateException("plugin worker disconnected"))
            override fun onNullBinding(name: ComponentName) = fail(IllegalStateException("plugin worker refused binding"))
            override fun onBindingDied(name: ComponentName) = fail(IllegalStateException("plugin worker binding died"))
        }
        val cancel: () -> Unit = {
            fail(IllegalStateException("CANCELLED"))
            runCatching { remote.get()?.send(Message.obtain(null, PluginIsolatedService.CANCEL).apply {
                data = Bundle().apply { putString("invocation", token) }
            }) }
            Unit
        }
        var bound = false
        interrupt.set(cancel)
        try {
            check(current()) { "CANCELLED" }
            bound = context.bindService(Intent(context, PluginIsolatedService::class.java), connection, Context.BIND_AUTO_CREATE)
            check(bound && done.await(12, TimeUnit.SECONDS)) { "plugin worker unavailable" }
            failure.get()?.let { throw it }
            check(dispatch.isCurrent() && catalog?.isCurrent() != false) { "CANCELLED" }
            return checkNotNull(result.get())
        } finally {
            if (result.get() == null) cancel()
            accepting.set(false); interrupt.compareAndSet(cancel, null)
            if (bound) runCatching { context.unbindService(connection) }
            thread.quitSafely()
        }
    }
}
