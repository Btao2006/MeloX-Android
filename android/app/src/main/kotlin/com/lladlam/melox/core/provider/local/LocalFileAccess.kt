package com.lladlam.melox.core.provider.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** Indexed identity is not an Android permission grant. Restore URLs only from the host index. */
internal object LocalFileAccess {
    fun resolve(context: Context, repository: LocalMusicRepository, record: LocalTrackRecord): Uri? {
        val uri = Uri.parse(record.contentUri)
        if (uri.scheme != "content") return null
        return uri.takeIf { permitted(context, repository, record) }
    }

    fun permitted(context: Context, repository: LocalMusicRepository, record: LocalTrackRecord): Boolean {
        val root = record.sourceRootUri ?: return LocalMediaScanner.hasMediaStorePermission(context)
        if (repository.scanRoots().none { it.uri == root }) return false
        return runCatching {
            val document = Uri.parse(record.contentUri)
            val tree = Uri.parse(root)
            document.authority == tree.authority && DocumentsContract.getTreeDocumentId(document) == DocumentsContract.getTreeDocumentId(tree) &&
                context.contentResolver.persistedUriPermissions.any { it.isReadPermission && it.uri == tree }
        }.getOrDefault(false)
    }
}
