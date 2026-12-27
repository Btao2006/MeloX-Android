package com.lladlam.melox.playback

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

object MeloXAudioAnalysisPreferences {
    private const val NAME = "melox_audio_analysis"
    private const val PERSISTENT = "persistent_cache"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun persistentEnabled(context: Context): Boolean = prefs(context).getBoolean(PERSISTENT, true)
    fun setPersistentEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(PERSISTENT, value).apply()
    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
        File(context.applicationContext.filesDir, "automix_analysis_index.json").delete()
        File(context.applicationContext.filesDir, "automix_analysis").deleteRecursively()
        File(context.applicationContext.cacheDir, "automix_analysis").deleteRecursively()
    }
}

/** Durable index for completed AutoMix analysis; audio files are never retained here. */
class MeloXAudioAnalysisStore(context: Context) {
    private val legacyFile = File(context.applicationContext.filesDir, "automix_analysis_index.json")
    private val directory = File(context.applicationContext.filesDir, "automix_analysis").apply { mkdirs() }
    private val lock = Any()

    fun get(key: String): MeloXAutoMixTrackAnalysis? = synchronized(lock) {
        val id = digest(key)
        val entry = File(directory, "$id.json")
        runCatching { if (entry.isFile) JSONObject(entry.readText()).toAnalysis() else null }.getOrNull()
    }

    fun put(key: String, analysis: MeloXAutoMixTrackAnalysis) = synchronized(lock) {
        directory.mkdirs()
        val entry = File(directory, "${digest(key)}.json")
        val temporary = File(directory, "${entry.name}.part")
        temporary.writeText(analysis.toJson().toString())
        if (!temporary.renameTo(entry)) {
            entry.delete()
            check(temporary.renameTo(entry)) { "Unable to publish audio analysis entry" }
        }
    }

    fun clear() = synchronized(lock) {
        legacyFile.delete()
        directory.deleteRecursively()
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}

private fun MeloXAutoMixTrackAnalysis.toJson(): JSONObject = JSONObject().apply {
    put("durationMs", durationMs)
    // Optional extension: keep v3 keys so upgrades never force another full stream fetch.
    put("silentLeadMs", silentLeadMs)
    if (blockPowers.isNotEmpty()) put("kPower100ms", JSONArray(blockPowers.toList()))
    put("bpm", bpm)
    put("confidence", confidence)
    put("firstAudibleMs", firstAudibleMs)
    put("lastAudibleMs", lastAudibleMs)
    put("beatTimesMs", JSONArray(beatTimesMs.toList()))
    put("downbeatTimesMs", JSONArray(downbeatTimesMs.toList()))
    put("phraseBoundariesMs", JSONArray(phraseBoundariesMs.toList()))
    put("frames", JSONArray(frames.map { frame ->
        JSONObject().apply {
            put("timeMs", frame.timeMs)
            put("energy", frame.energy)
            put("lowRatio", frame.lowRatio)
            put("midRatio", frame.midRatio)
            put("highRatio", frame.highRatio)
            put("novelty", frame.novelty)
            put("onset", frame.onset)
            put("loudnessDb", frame.loudnessDb)
        }
    }))
}

private fun JSONObject.toAnalysis(): MeloXAutoMixTrackAnalysis {
    fun longArray(key: String) = LongArray(optJSONArray(key)?.length() ?: 0) { index ->
        optJSONArray(key)?.optLong(index) ?: 0L
    }
    val frameArray = optJSONArray("frames")
    val frames = List(frameArray?.length() ?: 0) { index ->
        val item = frameArray?.optJSONObject(index) ?: JSONObject()
        MeloXAutoMixFrame(
            timeMs = item.optLong("timeMs"),
            energy = item.optDouble("energy").toFloat(),
            lowRatio = item.optDouble("lowRatio").toFloat(),
            midRatio = item.optDouble("midRatio").toFloat(),
            highRatio = item.optDouble("highRatio").toFloat(),
            novelty = item.optDouble("novelty").toFloat(),
            onset = item.optDouble("onset").toFloat(),
            loudnessDb = item.optDouble("loudnessDb", -120.0).toFloat(),
        )
    }
    val powers = optJSONArray("kPower100ms")
    return MeloXAutoMixTrackAnalysis(
        silentLeadMs = optLong("silentLeadMs", 0L).coerceIn(0L, 2_000L),
        blockPowers = FloatArray(powers?.length() ?: 0) { i -> powers?.optDouble(i, 0.0)?.toFloat() ?: 0f },
        bpm = optDouble("bpm"),
        confidence = optDouble("confidence"),
        firstAudibleMs = optLong("firstAudibleMs"),
        lastAudibleMs = optLong("lastAudibleMs"),
        beatTimesMs = longArray("beatTimesMs"),
        downbeatTimesMs = longArray("downbeatTimesMs"),
        phraseBoundariesMs = longArray("phraseBoundariesMs"),
        frames = frames,
        durationMs = optLong("durationMs", optLong("lastAudibleMs")),
    )
}
