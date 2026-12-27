package com.lladlam.melox.core.download

import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MeloXTrackJson
import com.lladlam.melox.core.plugin.PluginJson
import org.json.JSONArray
import java.security.MessageDigest

/** Planning observation on supplied copies only. Two fingerprints do not prove an atomic snapshot. */
internal object StagedDownloadSnapshot {
    data class Observation(
        val originalIndex: String, val originalTasks: String,
        val indexFingerprint: String, val taskFingerprint: String,
        val unknownTaskOrdinals: List<Int>,
        val findingWithinCopies: StagedDownloadIdentity.Finding,
    )
    private fun fingerprint(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Never takes a Context, opens an AtomicFile, resumes a task, or returns an executable file operation. */
    fun observe(key: StagedDownloadIdentity.Key, index: String, tasks: String): Observation? {
        if (index.length > 16 * 1024 * 1024 || tasks.length > 1024 * 1024) return null
        val indexBytes = index.toByteArray(Charsets.UTF_8)
        val taskBytes = tasks.toByteArray(Charsets.UTF_8)
        if (indexBytes.size > 16 * 1024 * 1024 || taskBytes.size > 1024 * 1024) return null
        // A bounded, conservative subset of the index format; no recursive parse of arbitrary nested exports.
        val rows = runCatching { PluginJson.check(index, 16 * 1024 * 1024); JSONArray(index) }.getOrNull() ?: return null
        val queue = runCatching { PluginJson.check(tasks, 1024 * 1024); JSONArray(tasks) }.getOrNull() ?: return null
        if (queue.length() > 100) return null
        val unknown = (0 until queue.length()).filterNot { i ->
            runCatching {
                val row = queue.getJSONObject(i)
                val track = requireNotNull(MeloXTrackJson.decode(row.getJSONObject("track")))
                require(row.opt("source") == track.id.sourceId.value && row.opt("id") == track.id.value)
                require(AudioQualityTier.entries.any { it.name == row.opt("quality") })
                require(row.getString("revision").matches(Regex("[a-f0-9-]{36}")))
                require(row.opt("state") in setOf("pending", "failed"))
                require(row.isNull("accountScope") || row.getString("accountScope").matches(Regex("[a-f0-9]{64}")))
            }.isSuccess
        }
        val finding = if (unknown.isEmpty()) StagedDownloadIdentity.inspect(key, rows, queue, complete = true)
            else StagedDownloadIdentity.Finding.Unverified
        return Observation(index, tasks, fingerprint(indexBytes), fingerprint(taskBytes), unknown, finding)
    }
}
