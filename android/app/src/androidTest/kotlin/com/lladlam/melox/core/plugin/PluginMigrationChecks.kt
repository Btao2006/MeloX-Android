package com.lladlam.melox.core.plugin

import android.app.Instrumentation
import android.content.ContextWrapper
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking

/** Offline upgrade test. Only runs the direct script check on fixtures bundled by the test build. */
internal object PluginMigrationChecks {
    private val sources = listOf("bilibili", "jellyfin", "kugou", "kugou-lite", "kuwo",
        "local", "netease", "qishui", "qqmusic", "spotify", "youtube-music")

    fun run(test: Instrumentation, evidence: MutableList<String>, bundledScriptsOnly: Boolean = false) {
        val target = test.targetContext
        val fixtures = File(target.cacheDir, "migration")
        val failed = mutableListOf<String>()
        for (name in sources) {
            val root = File(target.cacheDir, "upgrade-${UUID.randomUUID()}").apply { check(mkdir()) }
            val sandbox = object : ContextWrapper(target) {
                override fun getApplicationContext() = this
                override fun getFilesDir() = root
                override fun getNoBackupFilesDir() = root
            }
            var stage = "parse"
            try {
                fun archive(dir: String): ByteArray {
                    val file = File(fixtures, "$dir/$name.melox-plugin")
                    if (bundledScriptsOnly || !file.exists()) {
                        return test.context.assets.open("migration/$dir/$name.melox-plugin").use { it.readBytes() }
                    }
                    require(file.length() in 1..4 * 1024 * 1024)
                    return file.readBytes()
                }
                val old = archive("old")
                val next = archive("new")
                val candidate = PluginArchiveReader.read(next)
                val id = candidate.manifest.sourceId
                check(id.value == "plugin:org.melox.$name")
                check(PluginArchiveReader.read(old).manifest.sourceId == id)
                val registry = MusicProviderRegistry(emptyList())
                val store = PluginPackageStore(sandbox)
                val factory = PluginManager.ProviderFactory { pkg ->
                    if (bundledScriptsOnly) {
                        // APKSim cannot represent separate Binder UIDs. Inspect only build-time assets,
                        // without a host bridge. Never run scripts from the package store or cache here.
                        val original = when (pkg.archiveSha256) {
                            candidate.archiveSha256 -> candidate
                            else -> PluginArchiveReader.read(old)
                        }
                        check(original.archiveSha256 == pkg.archiveSha256 && original.script == pkg.script && original.manifest == pkg.manifest)
                        com.whl.quickjs.android.QuickJSLoader.init()
                        val js = com.whl.quickjs.wrapper.QuickJSContext.create()
                        try {
                            js.setMemoryLimit(16 * 1024 * 1024)
                            js.setMaxStackSize(256 * 1024)
                            js.evaluate(original.script, "plugin.js")
                            val names = js.evaluate(
                                "JSON.stringify(Object.keys(globalThis.meloxPlugin).filter(k => typeof Object.getOwnPropertyDescriptor(globalThis.meloxPlugin,k)?.value === 'function'))"
                            )
                            val methods = org.json.JSONArray(names.toString())
                            PluginIpcPolicy.requireDeclaredMethods(pkg.manifest, (0 until methods.length()).map { methods.getString(it) }.toSet())
                        } finally {
                            js.close()
                        }
                        return@ProviderFactory PluginManager.LoadedProvider(
                            PluginMusicProvider(pkg.manifest, PluginInvoker { _, _ -> error("no IPC in script check") }, pkg.archiveSha256),
                            java.io.Closeable {}
                        )
                    }
                    val runtime = PluginRuntime(sandbox, pkg)
                    try {
                        val methods = org.json.JSONArray(runBlocking { runtime.invoke("__validate") })
                        PluginIpcPolicy.requireDeclaredMethods(pkg.manifest, (0 until methods.length()).map { methods.getString(it) }.toSet())
                        PluginManager.LoadedProvider(PluginMusicProvider(pkg.manifest, runtime, pkg.archiveSha256), runtime)
                    } catch (t: Throwable) {
                        runtime.close()
                        throw t
                    }
                }
                fun manager() = PluginManager(store, registry, factory)
                fun verify() {
                    check((registry[id] as? PluginMusicProvider)?.archiveDigest == candidate.archiveSha256)
                }
                manager().use {
                    stage = "install old"
                    it.install(old)
                    check(registry[id] == null)
                    it.enable(id)
                    check(registry[id] != null)
                    stage = "upgrade"
                    it.update(id, next, approvedManifest = candidate.manifest)
                    verify()
                }
                manager().use {
                    stage = "restore"
                    it.restore()
                    verify()
                    stage = "disable"
                    it.disable(id)
                    check(registry[id] == null)
                    it.uninstall(id)
                    check(store.read(id) == null)
                    stage = "reinstall"
                    it.install(next)
                    check(registry[id] == null)
                    it.enable(id)
                    verify()
                    it.uninstall(id)
                    check(registry[id] == null && store.read(id) == null)
                }
                evidence += "PASS $name upgrade, restore, disable, uninstall, reinstall"
            } catch (e: Exception) {
                android.util.Log.e("MigrationCheck", "$name $stage", e)
                failed += name
                evidence += "FAIL $name $stage: ${e.javaClass.simpleName} ${e.message?.take(120)}"
            } finally {
                root.deleteRecursively()
            }
        }
        check(failed.isEmpty()) { "Failed sources: $failed" }
        val golden = org.junit.runner.JUnitCore.runClasses(
            com.lladlam.melox.playback.LegacyTrackLocatorGoldenTest::class.java,
            com.lladlam.melox.core.provider.local.StrictLocalIndexRowsTest::class.java,
        )
        check(golden.wasSuccessful()) { golden.failures.joinToString() }
        evidence += "PASS ${golden.runCount} legacy locator and strict local index cases"
    }
}

// APKSim discovers JUnit tests instead of driving the custom instrumentation lifecycle.
class PluginMigrationArchiveTest {
    @org.junit.Test fun upgradePreservesLegacyAccountSlots() {
        val test = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(test.context.assets.list("migration/new")?.isNotEmpty() == true)
        val prefix = "migration-" + UUID.randomUUID() + "-"
        val names = mutableSetOf<String>()
        val target = test.targetContext
        val sandbox = object : ContextWrapper(target) {
            override fun getApplicationContext() = this
            override fun getDataDir() = File(target.dataDir, prefix)
            override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
                names += prefix + name
                return target.getSharedPreferences(prefix + name, mode)
            }
        }
        try {
            val slots = mapOf(
                "bilibili" to "melox_bilibili_session", "qqmusic" to "melox_qq_music_session",
                "kuwo" to "melox_kuwo_session", "netease" to "netease_session",
                "kugou" to "melox_kugou_session", "kugou-lite" to "melox_kugou_lite_session",
                "spotify" to "melox_spotify_session", "qishui" to "melox_qishui_session"
            )
            for ((slug, slot) in slots) {
                val secure = com.lladlam.melox.core.account.SecureSessionPreferences
                val prefs = when (slug) {
                    "bilibili", "qqmusic", "kuwo" -> sandbox.getSharedPreferences(slot, 0)
                    "qishui" -> secure.openEncrypted(sandbox, slot)
                    else -> secure.open(sandbox, slot)
                }
                val editor = prefs.edit()
                when (slug) {
                    "bilibili" -> editor.putString("cookie", "SESSDATA=fixture; bili_jct=csrf; DedeUserID=123")
                    "qqmusic" -> editor.putString("cookie", "uin=123; qm_keyst=fixture")
                    "netease" -> editor.putString("cookie_header", "MUSIC_U=fixture")
                    "spotify" -> editor.putString("access_token", "fixture").putString("account_id", "123")
                        .putLong("expires_at", System.currentTimeMillis() + 300000)
                    "qishui" -> editor.putString("sessionid", "fixture").putString("pc_user_id", "123")
                    "kugou", "kugou-lite" -> editor.putString("token", "fixture").putLong("userid", 123L)
                        .putString("mid", "456")
                    else -> editor.putString("token", "fixture").putString("user_id", "123")
                }
                check(editor.putString("unknown", "keep").commit())
                val before = prefs.all.toMap()
                val pkg = test.context.assets.open("migration/new/$slug.melox-plugin").use { PluginArchiveReader.read(it.readBytes()) }
                val auth = requireNotNull(pkg.manifest.authentication)
                fun grant() = LegacyAccountLink.grant(sandbox, pkg.manifest.sourceId, pkg.archiveSha256, auth)
                val first = requireNotNull(grant()) { slug }
                check(first.token == "fixture" || first.fields.values.contains("fixture"))
                check(prefs.all.entries.containsAll(before.entries) && grant()?.fingerprint == first.fingerprint)
                check(prefs.edit().clear().commit())
                check(grant() == null)
                println("PASS $slug legacy account read, retention and logout")
            }
        } finally {
            names.forEach { target.deleteSharedPreferences(it) }
        }
    }

    @org.junit.Test fun bundledQuickJsUpgradeWithoutBinder() {
        val test = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(test.context.assets.list("migration/new")?.isNotEmpty() == true)
        val evidence = mutableListOf<String>()
        try {
            PluginMigrationChecks.run(test, evidence, bundledScriptsOnly = true)
        } finally {
            evidence.forEach { println(it) }
        }
    }

    @org.junit.Test fun upgradesAndRestoresInstalledArchives() {
        val registry = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("migration") == "true" ||
                registry.context.assets.list("migration/new")?.isNotEmpty() == true
        )
        val evidence = mutableListOf<String>()
        try {
            PluginMigrationChecks.run(registry, evidence)
        } finally {
            evidence.forEach { println(it) }
        }
    }
}
