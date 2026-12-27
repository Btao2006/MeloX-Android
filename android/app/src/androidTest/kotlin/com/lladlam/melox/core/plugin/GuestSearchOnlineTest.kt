package com.lladlam.melox.core.plugin

import androidx.test.platform.app.InstrumentationRegistry
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in smoke test of bundled guest search scripts, HTTP broker and track codec without Binder. */
class GuestSearchOnlineTest {
    @Test fun guestSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("guestOnline") == "true")
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val failures = mutableListOf<String>()
        for (slug in listOf("netease", "bilibili", "kugou", "kugou-lite", "kuwo", "qishui", "qqmusic", "youtube-music")) {
            try {
                val pkg = assets.open("migration/new/$slug.melox-plugin").use { PluginArchiveReader.read(it.readBytes()) }
                val source = MusicSource.entries.single { it.storageValue.replace("_", "") == slug.replace("-", "") }
                check(pkg.manifest.sourceId.value == "plugin:org.melox.$slug")
                check(pkg.archiveSha256 in ReviewedMigrationPackages.catalogReads(source))
                val provider = PluginMusicProvider(pkg.manifest, PluginInvoker { method, args ->
                    check(method == "search")
                    search(pkg, args.toString())
                }, pkg.archiveSha256)
                val result = runBlocking(Dispatchers.IO) { provider.searchSongs("晴天", 1, 5) }
                check(result.items.size in 1..5 && result.items.all { it.id.sourceId == pkg.manifest.sourceId }) { "invalid guest page" }
                println("GUEST PASS $slug count=" + result.items.size)
            } catch (e: Exception) {
                failures += slug
                println("GUEST FAIL $slug " + e.javaClass.simpleName + " " + e.message?.take(90))
            }
        }
        check(failures.isEmpty()) { "Guest search failed: $failures" }
    }

    private fun search(pkg: PluginArchiveReader.Package, args: String): String {
        QuickJSLoader.init()
        val js = QuickJSContext.create()
        val queue = ArrayDeque<Pair<Int, JSONObject>>()
        val storage = mutableMapOf<String, String>()
        var output: String? = null
        var failed = false
        try {
            js.setMemoryLimit(16 * 1024 * 1024)
            js.setMaxStackSize(256 * 1024)
            js.globalObject.setProperty("__finish", JSCallFunction { values ->
                failed = values.first() == true
                output = values[1].toString()
                null
            })
            js.globalObject.setProperty("__http", JSCallFunction { values ->
                queue.addLast((values[0] as Number).toInt() to JSONObject(values[1].toString()))
                null
            })
            js.globalObject.setProperty("__log", JSCallFunction { null })
            js.evaluate(PluginIsolatedService.BOOTSTRAP, "host.js")
            js.evaluate(pkg.script, "plugin.js")
            js.evaluate("__invoke('search',$args,null,false,false,false,false,false)")
            PluginHttpBroker(pkg.manifest, loginJar = null).use { broker ->
                repeat(32) {
                    if (output != null) {
                        check(!failed) { output.orEmpty() }
                        return requireNotNull(output)
                    }
                    val (id, input) = queue.removeFirst()
                    val value: Any? = when (input.getString("operation")) {
                        "http" -> {
                            val req = input.getJSONObject("request")
                            check(!req.has("credential") && !req.has("jar"))
                            JSONObject(broker.request(req.toString())).also { response ->
                                val url = java.net.URI(req.getString("url"))
                                val body = response.getString("body")
                                val root = runCatching { JSONObject(body) }.getOrNull()
                                val count = root?.optJSONObject("data")?.optJSONArray("result")?.length()
                                println("GUEST HTTP " + url.host + url.path + " status=" + response.getInt("status") +
                                    " chars=" + body.length + " code=" + root?.optInt("code") + " rows=" + count)
                            }
                        }
                        "storage.get" -> storage[input.getString("key")]
                        "storage.set" -> { storage[input.getString("key")] = input.getString("value"); true }
                        "storage.remove" -> { storage.remove(input.getString("key")); true }
                        else -> error("unexpected host operation")
                    }
                    val reply = JSONObject().put("ok", true).put("value", value ?: JSONObject.NULL)
                    js.evaluate("__settle($id,$reply)")
                }
            }
            error("host call limit")
        } finally {
            js.close()
        }
    }
}
