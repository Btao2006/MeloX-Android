package com.lladlam.melox.core.plugin

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.lladlam.melox.core.provider.local.LocalIndexWindow
import com.lladlam.melox.core.provider.local.LocalMediaScanner
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalTrackRecord
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Host implementation, not admission. Call only with the independently reviewed scope for this
 * archive and original entry; PluginScopedCatalog also checks the manifest, digest and live grant. */
internal fun localIndexRowsAdapter(context: Context, manifest: PluginManifest, scope: CatalogScope): CatalogReadAdapter {
    require(scope.source == "plugin:org.melox.local" && scope.source == manifest.sourceId.value &&
        scope.operation == "local.index.rows.v1" && scope.revision == 1 && scope.identityPolicy == "localIndexRead")
    require(manifest.apiVersion == 2 && PluginCapability.LocalMedia in manifest.capabilities &&
        !manifest.usesLan && manifest.networkDomains.isEmpty() && manifest.authentication == null)
    val capability = when (scope.entry) {
        "playlists", "searchPlaylists", "playlistDetail" -> PluginCapability.Playlists
        "writablePlaylists" -> PluginCapability.PlaylistWrite
        "searchAlbums", "albumDetail" -> PluginCapability.Albums
        "searchArtists", "artistDetail" -> PluginCapability.Artists
        else -> error("UNSUPPORTED_OPERATION")
    }
    require(scope.capability == capability.wireName && capability in manifest.capabilities)
    val app = context.applicationContext
    val repository = LocalMusicRepository(app)
    return object : CatalogReadAdapter {
        override val scope = scope
        override val output = localIndexOutput(scope.entry)
        override val maxCalls = 4 // 1..100 per outer invocation, 32 per call
        override fun bind(entryArguments: JSONArray): CatalogBoundRead {
            val window = LocalIndexWindow(scope.entry, entryArguments)
            return repository.transaction {
                val epoch = repository.indexRevision()
                val access = indexAccess(app, repository)
                require(access.mediaStore || access.roots.isNotEmpty()) { "PERMISSION_DENIED" }
                fun current() = repository.indexRevision() == epoch && indexAccess(app, repository) == access
                val lists = if (window.kind == "playlist") repository.strictIndexPlaylists() else emptyList()
                val needed = if (window.kind == "playlist" && window.detail)
                    lists.singleOrNull { it.id == window.key }?.trackKeys?.toSet() ?: error("NOT_FOUND") else null
                val tracks = if (window.kind == "playlist" && !window.detail) emptyList()
                    else repository.strictIndexTracks().filter { (needed == null || it.fileKey in needed) && access.permits(it) }
                val slice = window.select(tracks, lists)
                check(current()) { "CANCELLED" }
                LocalIndexPort(window.start, window.size, slice, UUID.randomUUID().toString(), ::current)
            }
        }
    }
}

internal data class LocalIndexAccess(val mediaStore: Boolean, val roots: Map<String, Long>) {
    fun permits(record: LocalTrackRecord): Boolean {
        val uri = Uri.parse(record.contentUri)
        if (uri.scheme != "content") return false
        val root = record.sourceRootUri ?: return mediaStore && uri.authority == "media"
        if (root !in roots) return false
        val tree = Uri.parse(root)
        return runCatching {
            tree.scheme == "content" && uri.authority == tree.authority &&
                DocumentsContract.getTreeDocumentId(uri) == DocumentsContract.getTreeDocumentId(tree)
        }.getOrDefault(false)
    }
}

internal fun indexAccess(context: Context, repository: LocalMusicRepository): LocalIndexAccess {
    val configured = repository.strictIndexRoots().map { it.uri }.toSet()
    val roots = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && it.uri.toString() in configured }
        .associate { it.uri.toString() to it.persistedTime }
    return LocalIndexAccess(LocalMediaScanner.hasMediaStorePermission(context), roots)
}

private fun localIndexOutput(entry: String): CatalogShape.Record {
    val count = CatalogShape.Integer(0, Int.MAX_VALUE.toLong())
    val id = CatalogShape.Text(128)
    val kind = when (entry) {
        "albumDetail", "searchAlbums" -> "album"
        "artistDetail", "searchArtists" -> "artist"
        else -> "playlist"
    }
    val summary = CatalogShape.Record(
        mapOf("id" to id, "name" to CatalogShape.Text(if (kind == "artist") 512 else 4096), "count" to count) +
            (if (kind == "album") mapOf("artists" to CatalogShape.Items(CatalogShape.Text(512), 16)) else emptyMap()),
        if (kind == "artist") mapOf("albumCount" to count) else emptyMap())
    val detail = entry.endsWith("Detail")
    val row = if (!detail) summary else CatalogShape.Record(
        mapOf("fileKey" to CatalogShape.Text(64), "title" to CatalogShape.Text(512), "artist" to CatalogShape.Text(256)) +
            (if (kind == "playlist") mapOf("position" to count) else emptyMap()),
        mapOf("album" to CatalogShape.Text(256), "durationMs" to CatalogShape.Integer(1, 86_400_000)))
    return CatalogShape.Record(mapOf("generation" to CatalogShape.Text(128), "offset" to CatalogShape.Integer(0, 214748364700L),
        "total" to count, "rows" to CatalogShape.Items(row, 32)) +
        (if (detail) mapOf("summary" to summary) else emptyMap()) +
        (if (entry == "playlistDetail") mapOf("memberStamp" to CatalogShape.Text(64)) else emptyMap()))
}

/** Installer supplies its independently reviewed exact scope. Merely loading this factory neither
 * constructs a LocalMusicRepository nor grants a permission or selects a package. */
internal fun localIndexRowsRegistration(context: Context, reviewedScope: CatalogScope): CatalogAdapterRegistration {
    val app = context.applicationContext
    require(reviewedScope.source == "plugin:org.melox.local" && reviewedScope.operation == "local.index.rows.v1" &&
        reviewedScope.identityPolicy == "localIndexRead" && reviewedScope.revision == 1)
    return CatalogAdapterRegistration(reviewedScope) { manifest, scope -> localIndexRowsAdapter(app, manifest, scope) }
}
