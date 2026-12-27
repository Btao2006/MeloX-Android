package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import com.lladlam.melox.core.provider.local.LocalPlaylistMutation

/** Backend only. No live JS binding. A future controller must seal the user-confirmed outer
 * invocation (including package digest, grant, account/lifecycle and entry arguments). Never
 * derive this grant or the original arguments from the worker's prepare/commit request. */
internal fun bindLocalIndexMutation(context: Context, archive: PluginArchiveReader.Package, dispatch: PluginDispatch,
    scope: CatalogScope, approved: CatalogApproval, requested: CatalogApproval,
    userConfirmedInvocationCurrent: () -> Boolean): LocalPlaylistMutation {
    val manifest = archive.manifest
    require(archive.integrityChecked && archive.archiveSha256 == scope.digest && dispatch.archiveDigest == scope.digest &&
        dispatch.method == scope.entry && dispatch.capability?.wireName == scope.capability &&
        scope in approved.grants && scope in requested.grants && approved.covers(requested)) { "PERMISSION_DENIED" }
    fun reviewedInvocationCurrent() = dispatch.isCurrent() && userConfirmedInvocationCurrent()
    require(scope.source == "plugin:org.melox.local" && scope.source == manifest.sourceId.value &&
        scope.operation == "local.index.mutation.v1" && scope.revision == 1 && scope.identityPolicy == "localIndexWrite")
    require(manifest.apiVersion == 2 && PluginCapability.LocalMedia in manifest.capabilities &&
        !manifest.usesLan && manifest.networkDomains.isEmpty() && manifest.authentication == null)
    val cap = when(scope.entry) {
        "createPlaylist" -> PluginCapability.PlaylistCreate
        "renamePlaylist" -> PluginCapability.PlaylistRename
        "deletePlaylist" -> PluginCapability.PlaylistDelete
        "addTrackToPlaylist" -> PluginCapability.PlaylistWrite
        "removePlaylistMember" -> PluginCapability.PlaylistRemoveMember
        "movePlaylistMember" -> PluginCapability.PlaylistReorder
        else -> error("UNSUPPORTED_OPERATION")
    }
    require(cap in manifest.capabilities && scope.capability == cap.wireName && reviewedInvocationCurrent()) { "PERMISSION_DENIED" }
    val app = context.applicationContext
    val repository = LocalMusicRepository(app)
    return repository.transaction {
        val access = indexAccess(app,repository)
        require(access.mediaStore || access.roots.isNotEmpty()) { "PERMISSION_DENIED" }
        val rev = repository.indexRevision()
        LocalPlaylistMutation(repository,scope.entry,dispatch.arguments(),
            active = { reviewedInvocationCurrent() && indexAccess(app,repository) == access },
            visible = access::permits).also { check(repository.indexRevision() == rev && reviewedInvocationCurrent()) }
    }
}
