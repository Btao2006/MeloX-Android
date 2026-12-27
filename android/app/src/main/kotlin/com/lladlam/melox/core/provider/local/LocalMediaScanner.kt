package com.lladlam.melox.core.provider.local

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.lladlam.melox.core.lyrics.LyricFileParser
import com.lladlam.melox.core.network.readBoundedBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.io.File

class LocalMediaScanner(
    private val context: Context,
    private val repository: LocalMusicRepository = LocalMusicRepository(context),
) {
    private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun scanAll(): List<LocalTrackRecord> = scanReport().records

    internal suspend fun scanReport(current: () -> Boolean = { true }): LocalScanReport = withContext(Dispatchers.IO) {
        scanLock.withLock {
            val caller = currentCoroutineContext()
            fun checkCurrent() {
                caller.ensureActive()
                if (!current()) throw CancellationException("本地扫描已取消")
            }
            checkCurrent()
            val snapshot = repository.scanSnapshot()
            val storeAllowed = hasMediaStorePermission(context)
            val grants = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
            val batches = mutableListOf<LocalScanBatch>()
            batches += if (!storeAllowed) LocalScanBatch(null, emptyList(), false) else try {
                LocalScanBatch(null, scanMediaStore(::checkCurrent), true)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { LocalScanBatch(null, emptyList(), false) }
            val metadataSlots = Semaphore(4)
            for (root in snapshot.roots) {
                checkCurrent()
                val tree = Uri.parse(root.uri)
                if (root.uri !in grants || tree.scheme != "content") {
                    batches += LocalScanBatch(root.uri, emptyList(), false)
                    continue
                }
                val records = mutableListOf<LocalTrackRecord>()
                val complete = try {
                    scanTree(tree, tree, metadataSlots, records, HashSet(), ::checkCurrent)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
                batches += LocalScanBatch(root.uri, records, complete)
            }
            checkCurrent()
            val currentGrants = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
            check(storeAllowed == hasMediaStorePermission(context) && snapshot.roots.all { (it.uri in grants) == (it.uri in currentGrants) }) {
                "本地扫描授权已变化，请重新扫描"
            }
            val report = repository.applyScan(snapshot, batches) { caller.isActive && current() }
            val scanned = batches.flatMap { it.records }.map { it.fileKey }.toSet()
            artworkScope.launch { extractMissingArtwork(report.records.filter { it.fileKey in scanned }) }
            report
        }
    }

    private fun scanMediaStore(current: () -> Unit): List<LocalTrackRecord> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        return queryRecords(uri, projection, selection, null, null, null, current)
    }

    private suspend fun scanTree(treeUri: Uri, documentUri: Uri, fileSlots: Semaphore, output: MutableList<LocalTrackRecord>,
        visited: MutableSet<String>, current: () -> Unit, depth: Int = 0): Boolean = coroutineScope {
        current()
        if (depth > 8) return@coroutineScope false
        val documentId = if (depth == 0) {
            DocumentsContract.getTreeDocumentId(treeUri)
        } else {
            DocumentsContract.getDocumentId(documentUri)
        }
        if (!visited.add(documentId)) return@coroutineScope false
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val directories = mutableListOf<Uri>()
        val files = mutableListOf<DocumentAudio>()
        val lyricFiles = mutableListOf<Pair<Uri, String>>()
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("本地文件夹暂时无法读取")
        cursor.use {
            while (cursor.moveToNext()) {
                current()
                val childId = cursor.string(projection, DocumentsContract.Document.COLUMN_DOCUMENT_ID) ?: continue
                val name = cursor.string(projection, DocumentsContract.Document.COLUMN_DISPLAY_NAME).orEmpty()
                val mime = cursor.string(projection, DocumentsContract.Document.COLUMN_MIME_TYPE).orEmpty()
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    directories += childUri
                } else if (isAudio(name, mime)) {
                    files += DocumentAudio(
                        childUri, name, mime,
                        cursor.long(projection, DocumentsContract.Document.COLUMN_SIZE),
                        cursor.long(projection, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    )
                } else if (name.substringAfterLast('.', "").lowercase() in setOf("lrc", "krc", "qrc", "ttml", "lys", "lyl", "txt")) {
                    lyricFiles += childUri to name
                }
            }
        }
        val lyricsByName = lyricFiles.groupBy { (_, name) -> name.substringBeforeLast('.').lowercase(java.util.Locale.ROOT) }
        var complete = true
        for (chunk in files.chunked(32)) {
            current()
            val results = chunk.map { (uri, name, mime, size, modified) -> async(Dispatchers.IO) {
                fileSlots.withPermit {
                    current()
                    val record = readMetadata(uri, name, mime, treeUri.toString(), size, modified) ?: return@withPermit null
                    val documents = lyricsByName[name.substringBeforeLast('.').lowercase(java.util.Locale.ROOT)].orEmpty()
                        .mapNotNull { (lyricUri, _) ->
                            current()
                            runCatching {
                                context.contentResolver.openInputStream(lyricUri)?.use {
                                    LyricFileParser.parse(it.readBoundedBytes(2 * 1024 * 1024))
                                }
                            }.getOrElse { if (it is CancellationException) throw it else null }?.takeIf { it.lines.isNotEmpty() }
                        }
                    val lyrics = documents.maxByOrNull { document ->
                        document.lines.count { it.syllables.isNotEmpty() } * 100 + document.lines.size
                    }
                    record.copy(cachedLyrics = lyrics)
                }
            } }.awaitAll()
            if (results.any { it == null }) complete = false
            output.addAll(results.filterNotNull())
        }
        for (child in directories) {
            val finished = try { scanTree(treeUri, child, fileSlots, output, visited, current, depth + 1) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { false }
            if (!finished) complete = false
        }
        complete
    }

    private fun queryRecords(
        uri: Uri,
        projection: Array<String>,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
        rootUri: String?,
        current: () -> Unit,
    ): List<LocalTrackRecord> {
        val result = mutableListOf<LocalTrackRecord>()
        val rows = context.contentResolver.query(uri, projection, selection, selectionArgs, sortOrder)
            ?: throw IOException("系统音频索引暂时不可用")
        rows.use { cursor ->
            while (cursor.moveToNext()) {
                current()
                val id = cursor.string(projection, MediaStore.Audio.Media._ID) ?: continue
                val contentUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath(id).build()
                val name = cursor.string(projection, MediaStore.Audio.Media.DISPLAY_NAME).orEmpty()
                result += LocalTrackRecord(
                    fileKey = stableKey(contentUri.toString()),
                    contentUri = contentUri.toString(),
                    displayName = name,
                    title = cursor.string(projection, MediaStore.Audio.Media.TITLE).orEmpty().ifBlank { name.substringBeforeLast('.') },
                    artist = cursor.string(projection, MediaStore.Audio.Media.ARTIST).orEmpty().ifBlank { "未知歌手" },
                    album = cursor.string(projection, MediaStore.Audio.Media.ALBUM).orEmpty(),
                    durationMs = cursor.long(projection, MediaStore.Audio.Media.DURATION),
                    mimeType = cursor.string(projection, MediaStore.Audio.Media.MIME_TYPE),
                    sizeBytes = cursor.long(projection, MediaStore.Audio.Media.SIZE),
                    lastModifiedMs = cursor.long(projection, MediaStore.Audio.Media.DATE_MODIFIED) * 1_000L,
                    sourceRootUri = rootUri,
                    artworkUri = null,
                )
            }
        }
        return result
    }

    private data class DocumentAudio(val uri: Uri, val name: String, val mime: String, val size: Long, val modified: Long)

    private fun readMetadata(uri: Uri, displayName: String, mimeType: String, rootUri: String,
        sizeBytes: Long, lastModifiedMs: Long): LocalTrackRecord? {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(context, uri)
            LocalTrackRecord(
                fileKey = stableKey(uri.toString()),
                contentUri = uri.toString(),
                displayName = displayName,
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf(String::isNotBlank) ?: displayName.substringBeforeLast('.'),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf(String::isNotBlank) ?: "未知歌手",
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModifiedMs,
                sourceRootUri = rootUri,
                artworkUri = null,
            )
        }.getOrNull().also { runCatching { retriever.release() } }
    }

    private fun isAudio(name: String, mimeType: String): Boolean =
        mimeType.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in setOf("mp3", "m4a", "flac", "ogg", "opus", "wav", "aac", "ape", "amr")

    private suspend fun extractMissingArtwork(records: List<LocalTrackRecord>) {
        val missing = records.filter { it.artworkUri.isNullOrBlank() }
        if (missing.isEmpty()) return
        val slots = Semaphore(3)
        val extracted = coroutineScope {
            missing.map { record ->
                async(Dispatchers.IO) {
                    slots.withPermit {
                        val uri = runCatching { Uri.parse(record.contentUri) }.getOrNull() ?: return@withPermit null
                        readEmbeddedArtwork(uri)?.let { record to it }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (extracted.isNotEmpty()) repository.updateArtwork(extracted)
    }

    private fun readEmbeddedArtwork(uri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture?.takeIf { it.size in 1..8 * 1024 * 1024 } ?: return@runCatching null
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val file = File(context.filesDir, "local-artwork-$digest.jpg")
            if (!file.isFile) {
                val temp = File.createTempFile("local-artwork-", ".tmp", context.filesDir)
                try {
                    temp.writeBytes(bytes)
                    check(temp.renameTo(file) || file.isFile)
                } finally {
                    temp.delete()
                }
            }
            Uri.fromFile(file).toString()
        }.getOrNull().also { runCatching { retriever.release() } }
    }

    private fun stableKey(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private val scanLock = Mutex()
        internal fun hasMediaStorePermission(context: Context) = context.checkSelfPermission(
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun Cursor.string(projection: Array<String>, column: String): String? =
        getColumnIndex(column).takeIf { it >= 0 }?.let(::getString)

    private fun Cursor.long(projection: Array<String>, column: String): Long =
        getColumnIndex(column).takeIf { it >= 0 }?.let(::getLong) ?: 0L
}
