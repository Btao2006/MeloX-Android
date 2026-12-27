package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.download.ProviderDownloadIndexCodec
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.playback.SavedQueueEntry
import com.lladlam.melox.playback.selectSavedQueueEntry
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Exercises lifecycle orchestration; Android AtomicFile durability and Binder require device tests. */
class PluginManagerTest {
    private val id = SourceId.parse("plugin:org.example.test")!!
    private val builtin = object : MusicProvider {
        override val source = MusicSource.Netease
        override val displayName = "Built-in"
        override val capabilities = emptySet<MusicCapability>()
    }
    private fun registry(shared: DynamicMusicProviders) = MusicProviderRegistry(listOf(builtin), shared)

    @Test fun interactiveInstallEnablesOnlyMusicAndPreservesManualDisable() {
        val repository = MemoryRepository()
        val ui = registry(DynamicMusicProviders())
        val factory = PluginManager.ProviderFactory { plugin ->
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = plugin.manifest.sourceId
                override val displayName = plugin.manifest.name
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable {})
        }
        val manager = PluginManager(repository, ui, factory)
        manager.installFromUi(archive("1.0.0"))
        assertNull(ui[id])
        manager.uninstall(id)
        manager.installFromUi(archive("1.1.0", music = true))
        assertNotNull(ui[id])
        assertEquals(setOf(id), repository.enabledSources())
        manager.disable(id)
        manager.close()
        val restored = PluginManager(repository, ui, factory)
        restored.restore()
        assertEquals(PluginManager.Status.Disabled, restored.plugins.value[id]?.status)
        assertNull(ui[id])
        restored.close()
    }

    @Test fun installEnableRestoreDisableAndUninstallUpdateSharedRegistry() {
        val repository = MemoryRepository()
        val shared = DynamicMusicProviders()
        val ui = registry(shared)
        val playback = registry(shared)
        var closed = 0
        val factory = PluginManager.ProviderFactory { plugin ->
            val provider = object : MusicProvider {
                override val sourceId = plugin.manifest.sourceId
                override val displayName = plugin.manifest.name
                override val capabilities = emptySet<MusicCapability>()
            }
            PluginManager.LoadedProvider(provider, Closeable { closed++ })
        }
        val manager = PluginManager(repository, ui, factory)
        manager.install(archive("1.0.0"))
        assertNull(playback[id])
        manager.enable(id)
        assertSame(ui[id], playback[id])
        assertEquals(setOf(id), repository.enabledSources())
        manager.update(id, archive("1.1.0"))
        assertEquals("1.1.0", manager.plugins.value[id]?.manifest?.version)
        assertEquals(1, closed)
        manager.close()
        assertNull(playback[id])
        assertEquals(setOf(id), repository.enabledSources())
        val restored = PluginManager(repository, ui, factory)
        restored.restore()
        assertNotNull(playback[id])
        restored.disable(id)
        assertNull(playback[id])
        assertTrue(repository.enabledSources().isEmpty())
        val savedTrack = MusicTrack(MusicResourceId(id, "track/1"), "Saved track", listOf(MusicArtistRef(name = "Artist")))
        val storedTrack = MeloXTrackJson.encode(savedTrack)
        restored.uninstall(id)
        assertNull(repository.read(id))
        val missingTrack = requireNotNull(MeloXTrackJson.decode(storedTrack))
        assertEquals(savedTrack.id, missingTrack.id)
        assertNull(playback[missingTrack.id.sourceId])
        assertSame(builtin, playback[MusicSource.Netease])

        restored.install(archive("1.1.0"))
        assertNull(playback[missingTrack.id.sourceId])
        restored.enable(id)
        assertEquals(id, playback[missingTrack.id.sourceId]?.sourceId)
        assertSame(ui[id], playback[id])
        restored.close()
    }

    @Test fun jellyfinLegacyRecordsKeepTheirSourceThroughPluginLifecycle() {
        val nativeId = MusicResourceId(MusicSource.Jellyfin, "audio-fixture")
        val source = requireNotNull(SourceId.parse("plugin:org.melox.jellyfin"))
        val pluginId = MusicResourceId(source, nativeId.value)
        val native = object : MusicProvider {
            override val sourceId = nativeId.sourceId
            override val displayName = "Legacy fixture"
            override val capabilities = emptySet<MusicCapability>()
        }
        val registry = MusicProviderRegistry(listOf(native))
        val manager = PluginManager(MemoryRepository(), registry, PluginManager.ProviderFactory {
            val candidate = object : MusicProvider {
                override val sourceId = it.manifest.sourceId
                override val displayName = "Plugin fixture"
                override val capabilities = emptySet<MusicCapability>()
            }
            PluginManager.LoadedProvider(candidate, Closeable {})
        })
        val favorite = MeloXTrackJson.encode(MusicTrack(nativeId, "Favorite", emptyList())).toString()
        val mediaId = "melox:jellyfin:audio-fixture"
        val queue = listOf(SavedQueueEntry(0, mediaId, "first"), SavedQueueEntry(2, mediaId, "second"))
        fun record(id: MusicResourceId) = JSONObject().put("source", id.sourceId.value).put("id", id.value)
        val downloadIndex = JSONArray().put(record(nativeId)).put(record(pluginId))
        fun checkLegacyRecords() {
            assertEquals(nativeId, MeloXTrackJson.decode(JSONObject(favorite))?.id)
            assertEquals(nativeId, PlaybackTrackIdentity.decodeWithExtras(mediaId, null, null))
            assertEquals(1 to 1200L, selectSavedQueueEntry(queue, 0, mediaId, "second", 1200L))
            assertEquals("download/v2/8:jellyfinaudio-fixture", ProviderDownloadIndexCodec.identity(downloadIndex.getJSONObject(0)))
            assertEquals("download/v2/${source.value.length}:${source.value}audio-fixture", ProviderDownloadIndexCodec.identity(downloadIndex.getJSONObject(1)))
            assertSame(native, registry[nativeId.sourceId])
        }
        try {
            manager.install(archive("1.0.0", packageId = "org.melox.jellyfin"))
            manager.enable(source)
            val enabled = registry[source]
            assertNotNull(enabled)
            checkLegacyRecords()
            manager.disable(source)
            assertNull(registry[source])
            checkLegacyRecords()
            manager.uninstall(source)
            assertNull(registry[source])
            checkLegacyRecords()
            manager.install(archive("1.0.1", packageId = "org.melox.jellyfin"))
            assertNull(registry[source])
            manager.enable(source)
            assertNotNull(registry[source])
            assertNotSame(enabled, registry[source])
            checkLegacyRecords()
        } finally {
            manager.close()
        }
    }

    @Test fun failedPreparationLeavesPreviousPackageAndRunningProviderIntact() {
        val repository = MemoryRepository()
        val registry = registry(DynamicMusicProviders())
        val factory = PluginManager.ProviderFactory { plugin ->
            check(plugin.manifest.version != "2.0.0") { "invalid entry" }
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = id
                override val displayName = "Test"
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable {})
        }
        val manager = PluginManager(repository, registry, factory)
        manager.install(archive("1.0.0")); manager.enable(id)
        val previous = registry[id]
        assertThrows(IllegalStateException::class.java) { manager.update(id, archive("2.0.0")) }
        assertSame(previous, registry[id])
        assertEquals("1.0.0", repository.read(id)?.manifest?.version)
        assertThrows(IllegalArgumentException::class.java) { manager.update(id, archive("1.0.0")) }
        assertThrows(IllegalArgumentException::class.java) { manager.install(archive("1.0.0")) }
        manager.close()
    }

    @Test fun permissionExpansionNeedsApprovalBeforeCandidateExecutesAndCanBeCancelledWithoutMutation() {
        val repository = MemoryRepository()
        val registry = registry(DynamicMusicProviders())
        var preparations = 0
        val manager = PluginManager(repository, registry, PluginManager.ProviderFactory { plugin ->
            preparations++
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = id
                override val displayName = "Test"
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable {})
        })
        manager.install(archive("1.0.0")); manager.enable(id)
        val running = registry[id]
        val next = archive("2.0.0", setOf("api.example.com"))
        assertThrows(IllegalArgumentException::class.java) { manager.update(id, next) }
        assertEquals(1, preparations)
        assertSame(running, registry[id])
        assertEquals("1.0.0", repository.read(id)?.manifest?.version)
        manager.update(id, next, PluginArchiveReader.read(next).manifest)
        assertEquals(2, preparations)
        assertEquals("2.0.0", repository.read(id)?.manifest?.version)
        manager.close()
    }

    @Test fun oldAccountControlsCannotLaunchOrMutateAfterSameArchiveReinstall() {
        val manager = PluginManager(MemoryRepository(), registry(DynamicMusicProviders()), PluginManager.ProviderFactory {
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = id
                override val displayName = "Fixture"
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable {})
        })
        val bytes = archive("1.0.0")
        manager.install(bytes); manager.enable(id)
        val before = manager.plugins.value.getValue(id)
        manager.uninstall(id); manager.install(bytes); manager.enable(id)
        val after = manager.plugins.value.getValue(id)
        assertEquals(before.archiveSha256, after.archiveSha256)
        var effects = 0
        assertThrows(IllegalStateException::class.java) { manager.withEnabledInstallation(before) { effects++ } }
        assertThrows(IllegalStateException::class.java) { manager.commitAccount(before) { effects++ } }
        assertThrows(IllegalStateException::class.java) { manager.changeAccount(before) { effects++ } }
        manager.withEnabledInstallation(after) { effects++ }
        assertEquals(1, effects)
        manager.close()
    }

    @Test fun accountCommitWithdrawsAndClosesPreviousProviderBeforeCredentialMutation() {
        val repository = MemoryRepository()
        val registry = registry(DynamicMusicProviders())
        var closed = 0
        var account = "first"
        val manager = PluginManager(repository, registry, PluginManager.ProviderFactory {
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = id
                override val displayName = account
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable { closed++ })
        })
        val manifest = manager.install(archive("1.0.0"))
        manager.enable(id)
        val previous = registry[id]
        manager.commitAccount(id, manifest) {
            assertNull(registry[id])
            assertEquals(1, closed)
            account = "second"
        }
        assertNotSame(previous, registry[id])
        assertEquals("second", registry[id]?.displayName)
        assertEquals(setOf(id), repository.enabledSources())
        manager.close()
    }

    @Test fun partiallyFailedAccountMutationNeverRepublishesPreviousProviderAndPreservesPrimaryFailure() {
        val repository = MemoryRepository()
        val registry = registry(DynamicMusicProviders())
        var failPrepare = false
        val manager = PluginManager(repository, registry, PluginManager.ProviderFactory {
            check(!failPrepare) { "restore failed" }
            PluginManager.LoadedProvider(object : MusicProvider {
                override val sourceId = id
                override val displayName = "Test"
                override val capabilities = emptySet<MusicCapability>()
            }, Closeable {})
        })
        val manifest = manager.install(archive("1.0.0"))
        manager.enable(id)
        val primary = IllegalStateException("selection write failed")
        val failure = assertThrows(IllegalStateException::class.java) {
            manager.changeAccount(id, manifest) {
                assertNull(registry[id])
                failPrepare = true
                throw primary
            }
        }
        assertSame(primary, failure)
        assertEquals("restore failed", failure.suppressed.single().message)
        assertNull(registry[id])
        assertEquals(PluginManager.Status.Failed, manager.plugins.value[id]?.status)
        assertEquals(setOf(id), repository.enabledSources())
        manager.close()
    }

    @Test fun disabledAccountMutationStaysDisabledAndStaleManifestDoesNotRunAction() {
        val repository = MemoryRepository()
        val registry = registry(DynamicMusicProviders())
        val manager = PluginManager(repository, registry, PluginManager.ProviderFactory { error("must not prepare") })
        val manifest = manager.install(archive("1.0.0"))
        var mutations = 0
        manager.changeAccount(id, manifest) { mutations++ }
        assertEquals(1, mutations)
        assertNull(registry[id])
        assertTrue(repository.enabledSources().isEmpty())
        assertThrows(IllegalStateException::class.java) {
            manager.commitAccount(id, manifest) { mutations++ }
        }
        val stale = PluginArchiveReader.read(archive("2.0.0")).manifest
        assertThrows(IllegalStateException::class.java) {
            manager.changeAccount(id, stale) { mutations++ }
        }
        assertEquals(1, mutations)
        manager.close()
    }

    /** Supply the two directories of independently built release archives for a cross-repo run. */
    @Test fun migrationArchivesPreserveLegacyRowsAndStayIndependentOfNativeFactories() {
        val root = System.getenv("MELOX_MIGRATION_FIXTURES")?.let { java.io.File(it) }
        org.junit.Assume.assumeNotNull(root)
        requireNotNull(root)
        val sources = listOf("bilibili", "jellyfin", "kugou", "kugou-lite", "kuwo", "local",
            "netease", "qishui", "qqmusic", "spotify", "youtube-music")
        val failures = mutableListOf<String>()
        for (slug in sources) runCatching {
            fun bytes(dir: String) = root.resolve(dir).listFiles()!!
                .single { it.name.matches(Regex("melox-$slug-[0-9.]+\\.melox-plugin")) }.readBytes()
            val old = bytes("older")
            val next = bytes("bundles")
            val candidate = PluginArchiveReader.read(next)
            val source = requireNotNull(SourceId.parse("plugin:org.melox.$slug"))
            val legacy = MusicSource.values().single {
                it.storageValue.replace("_", "") == slug.replace("-", "")
            }
            val catalog = when (slug) {
                "bilibili" -> com.lladlam.melox.core.provider.bilibili.LegacyBilibiliSearch.binding
                "qqmusic" -> com.lladlam.melox.core.provider.qqmusic.LegacyQQMusicCatalog.binding
                "netease" -> com.lladlam.melox.core.provider.netease.LegacyNeteaseSearch.binding
                "kugou" -> com.lladlam.melox.core.provider.kugou.LegacyKugouSearch.standard
                "kugou-lite" -> com.lladlam.melox.core.provider.kugou.LegacyKugouSearch.lite
                "kuwo" -> com.lladlam.melox.core.provider.kuwo.KuwoProvider.legacySearch
                "qishui" -> com.lladlam.melox.core.provider.qishui.LegacyQishuiSearch.binding
                "jellyfin" -> com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.binding
                "local" -> com.lladlam.melox.core.provider.local.LegacyLocalPlugin.search
                "youtube-music" -> com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeSearch.binding
                "spotify" -> com.lladlam.melox.core.provider.spotify.LegacySpotifySearch.binding
                else -> error(slug)
            }
            assertEquals(source, catalog.source)
            assertEquals(legacy, catalog.legacy)
            assertTrue(catalog.isTrusted(candidate.archiveSha256))
            assertFalse(catalog.isTrusted("0".repeat(64)))
            assertFalse(MusicSource.values().any { it != legacy &&
                candidate.archiveSha256 in ReviewedMigrationPackages.catalogReads(it) })
            val auth = candidate.manifest.authentication
            if (legacy !in setOf(MusicSource.Local, MusicSource.Jellyfin, MusicSource.YouTubeMusic)) {
                requireNotNull(auth)
                val digest = candidate.archiveSha256
                assertEquals(legacy, LegacyAccountLink.linkTarget(source, digest, auth))
                assertNull(LegacyAccountLink.linkTarget(source, PluginArchiveReader.read(old).archiveSha256, auth))
                assertNull(LegacyAccountLink.linkTarget(source, digest, auth.copy(domains = setOf("example.org"))))
                assertNull(LegacyAccountLink.approved(source, digest, auth))
            } else {
                assertNull(LegacyAccountLink.policy(source))
            }
            val ids = listOf(MusicResourceId(legacy, "123"), MusicResourceId(source, "123"))
            val favorites = ids.map { MeloXTrackJson.encode(MusicTrack(it, "Favorite", emptyList())).toString() }
            val queue = listOf("melox:${legacy.storageValue}:123", PlaybackTrackIdentity.encode(ids.last()))
            val downloads = ids.map { JSONObject().put("source", it.sourceId.value).put("id", it.value) }
            fun verifyRows() {
                assertEquals(ids, favorites.map { MeloXTrackJson.decode(JSONObject(it))?.id })
                assertEquals(ids, queue.map { PlaybackTrackIdentity.decode(it) })
                assertEquals(2, downloads.map { requireNotNull(ProviderDownloadIndexCodec.identity(it)) }.distinct().size)
            }
            assertEquals(source, candidate.manifest.sourceId)
            val repository = MemoryRepository()
            val shared = DynamicMusicProviders()
            val ui = MusicProviderRegistry(emptyList(), shared)
            val playback = MusicProviderRegistry(emptyList(), shared)
            fun owner() = PluginManager(repository, ui, PluginManager.ProviderFactory { pkg ->
                val provider = PluginMusicProvider(pkg.manifest, PluginInvoker { _, _ -> error("unexpected request") }, pkg.archiveSha256)
                PluginManager.LoadedProvider(provider, Closeable {})
            })
            fun verify() {
                verifyRows()
                assertNull(ui[legacy])
                assertSame(ui[source], playback[source])
                assertEquals(candidate.archiveSha256, (ui[source] as PluginMusicProvider).archiveDigest)
            }
            owner().use { manager ->
                manager.install(old)
                assertNull(playback[source])
                manager.enable(source)
                assertNotNull(playback[source])
                manager.update(source, next, approvedManifest = candidate.manifest)
                verify()
            }
            owner().use { manager ->
                manager.restore()
                verify()
                manager.disable(source)
                assertNull(playback[source])
                manager.uninstall(source)
                assertNull(repository.read(source))
                verifyRows()
                manager.install(next)
                assertNull(playback[source])
                manager.enable(source)
                verify()
            }
        }.onFailure { failures += "$slug: $it" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
    private fun archive(version: String, domains: Set<String> = emptySet(), packageId: String = "org.example.test", music: Boolean = false): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            val manifest = """{"id":"$packageId","name":"Test","version":"$version","apiVersion":1,"entry":"index.js","capabilities":${org.json.JSONArray(if (music) listOf("search") else emptyList<String>())},"networkDomains":${org.json.JSONArray(domains.toList())}}"""
            listOf("manifest.json" to manifest, "index.js" to "globalThis.meloxPlugin = {}").forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray()); zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private class MemoryRepository : PluginRepository {
        private val packages = mutableMapOf<SourceId, PluginArchiveReader.Package>()
        private var enabled = emptySet<SourceId>()
        override fun install(archive: ByteArray): PluginManifest {
            val plugin = PluginArchiveReader.read(archive)
            require(plugin.manifest.sourceId !in packages)
            packages[plugin.manifest.sourceId] = plugin
            return plugin.manifest
        }
        override fun read(sourceId: SourceId) = packages[sourceId]
        override fun update(sourceId: SourceId, archive: ByteArray, prepare: (PluginArchiveReader.Package) -> Unit): PluginManifest {
            val old = packages[sourceId] ?: error("missing package")
            val plugin = PluginArchiveReader.read(archive)
            require(plugin.manifest.sourceId == sourceId && PluginVersion.compare(plugin.manifest.version, old.manifest.version) > 0)
            prepare(plugin)
            packages[sourceId] = plugin
            return plugin.manifest
        }
        override fun installed() = packages.values.map { PluginPackageStore.Installed(it.manifest.sourceId, it.manifest, null) }
        override fun enabledSources() = enabled
        override fun setEnabledSources(sources: Set<SourceId>) { enabled = sources }
        override fun uninstall(sourceId: SourceId) { packages.remove(sourceId) }
    }
}
