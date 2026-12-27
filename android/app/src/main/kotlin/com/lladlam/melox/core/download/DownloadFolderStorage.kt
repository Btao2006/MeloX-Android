package com.lladlam.melox.core.download

import android.content.Context
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException

internal object DownloadFolderStorage {
    const val preferenceKey = "manual_download_folder"

    fun selected(context: Context): Uri? = MeloXSettingsPreferences.string(context, preferenceKey)
        .takeIf(String::isNotBlank)?.let(Uri::parse)

    fun publish(context: Context, tree: Uri, source: File, name: String, active: () -> Unit): Uri {
        val resolver = context.contentResolver
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(source.extension) ?: "application/octet-stream"
        val safeName = name.substringBeforeLast('.').map { character ->
            if (character.isISOControl() || character in "\\/:*?\"<>|") '_' else character
        }.joinToString("").trim(' ', '.').take(55).ifBlank { "MeloX" }
        active()
        val uri = DocumentsContract.createDocument(resolver, folder, mime, "$safeName.${name.substringAfterLast('.')}")
            ?: throw IOException("无法在所选下载文件夹创建文件")
        try {
            val output = resolver.openOutputStream(uri, "w") ?: throw IOException("无法写入所选下载文件夹")
            output.buffered().use { out ->
                source.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        active()
                        val count = input.read(buffer)
                        active()
                        if (count < 0) break
                        out.write(buffer, 0, count)
                    }
                }
            }
            active()
            return uri
        } catch (error: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw error
        }
    }

    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    fun size(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { size -> size >= 0 } }
    }.getOrNull()

    fun deleteConfirmed(context: Context, uri: Uri): Boolean = uri.scheme == "content" &&
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)

    fun delete(context: Context, uri: Uri) { deleteConfirmed(context, uri) }
}
