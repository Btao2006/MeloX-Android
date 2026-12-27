package com.lladlam.melox.core.plugin

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.indexedLocalTracks
import com.lladlam.melox.core.provider.local.LegacyLocalPlugin
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalPlaylist
import com.lladlam.melox.core.provider.local.LocalProvider
import com.lladlam.melox.core.provider.local.LocalTrackRecord
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking

internal object PluginRcLocalChecks {
    fun run(test: Instrumentation, evidence: MutableList<String>) = runBlocking {
        val target = test.targetContext
        val fixture = File(target.cacheDir, "plugin-rc-local.melox-plugin")
        require(fixture.length() in 1..4 * 1024 * 1024)
        val archive = fixture.readBytes()
        val parsed = PluginArchiveReader.read(archive)
        val source = LegacyLocalPlugin.search.source
        require(parsed.manifest.sourceId == source && LegacyLocalPlugin.search.isTrusted(parsed.archiveSha256))
        val name = "plugin-rc-local-${UUID.randomUUID()}"
        val root = File(target.cacheDir, name).apply { check(mkdirs()) }
        val sandbox = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = root
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("${root.name}-$name", mode)
        }
        val index = LocalMusicRepository(sandbox)
        val key = "a".repeat(64)
        val uri = "content://example.invalid/indexed"
        val artwork = "file:///indexed-artwork.jpg"
        val lyrics = LyricsDocument(listOf(LyricLine(timeMs = 150, text = "Fixture lyric")))
        val oldPlaylist = LocalPlaylist("old-list", "Old playlist", listOf(key))
        val legacy = LocalProvider(sandbox)
        val registry = MusicProviderRegistry(listOf(legacy))
        try {
            index.replaceTracks(listOf(LocalTrackRecord(key, uri, "Fixture", "Fixture", "Artist", "Album",
                1000, null, 1, 1, artworkUri = artwork, cachedLyrics = lyrics)))
            index.savePlaylist(oldPlaylist)
            PluginManager(PluginPackageStore(sandbox), registry, PluginManager.ProviderFactory { pkg ->
                val runtime = PluginRuntime(sandbox, pkg)
                try {
                    runBlocking { runtime.invoke("__validate") }
                    PluginManager.LoadedProvider(PluginMusicProvider(pkg.manifest, runtime, pkg.archiveSha256), runtime)
                } catch (failure: Throwable) {
                    runtime.close()
                    throw failure
                }
            }).use { manager ->
                manager.install(archive)
                check(registry[source] == null)
                manager.enable(source)
                val provider = registry[source] as PluginMusicProvider
                val track = provider.searchSongs("Fixture", 1, 10).items.single()
                check(indexedLocalTracks(registry, source, 1, 10)?.items?.single()?.id == track.id)
                check(track.id.sourceId == source && track.id.value == key && track.artworkUrl == null)
                check((provider.resolvePlayback(track, AudioQualityTier.Standard) as PlaybackResolution.Playable).url == uri)
                check(provider.lyrics(track).lines.single().text == "Fixture lyric")
                provider.setFavorite(track, true)
                check(provider.isFavorite(track))
                val playlist = provider.writablePlaylists(1, 10).items.single()
                check(provider.playlistDetail(playlist, 1, 10).tracks.single().id == track.id)
                provider.renamePlaylist(playlist, "Renamed")
                manager.disable(source)
                check(indexedLocalTracks(registry, source, 1, 10) == null)
                val legacyTrack = legacy.searchSongs("Fixture", 1, 10).items.single()
                check(legacyTrack.id.sourceId.builtIn == MusicSource.Local && legacyTrack.id.value == key && legacyTrack.artworkUrl == artwork)
                check(legacy.isFavorite(legacyTrack))
                check(legacy.writablePlaylists(1, 10).items.single().title == "Renamed")
                manager.uninstall(source)
                manager.install(archive)
                manager.enable(source)
                val reinstalled = registry[source] as PluginMusicProvider
                check(reinstalled.isFavorite(track))
                check(reinstalled.writablePlaylists(1, 10).items.single().id.value == oldPlaylist.id)
            }
            evidence += "PASS local release import, enable, shared search/playback resolution/lyrics/favorites/playlists, disable and reinstall"
            // Simulate a reordered device index while looking up a previously issued case-sensitive album ID.
            val original = requireNotNull(index.track(key))
            val lower = original.copy(fileKey = "b".repeat(64), contentUri = "content://example.invalid/second", album = "album")
            index.replaceTracks(listOf(lower, original))
            PluginLocalMedia(sandbox).use { broker ->
                for (spelling in listOf("album", "Album")) {
                    val id = PluginPackageTrust.sha256("album:$spelling".toByteArray(Charsets.UTF_8))
                    val detail = broker.albums("albumDetail", org.json.JSONArray().put(id).put(1).put(10))
                    check(detail.getJSONObject("summary").getString("id") == id)
                    val rows = detail.getJSONObject("tracks").getJSONArray("items")
                    check(rows.length() == 2 && rows.getJSONObject(0).getString("id") == lower.fileKey &&
                        rows.getJSONObject(1).getString("id") == key)
                }
            }
            evidence += "PASS local host album broker resolves both historical album IDs after reordered scan"
        } finally {
            target.deleteSharedPreferences("$name-melox_local_music")
            target.deleteSharedPreferences("$name-melox_source_migration")
            root.deleteRecursively()
        }
    }
}
