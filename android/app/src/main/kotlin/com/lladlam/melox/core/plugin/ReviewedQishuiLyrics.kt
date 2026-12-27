package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.provider.qishui.LegacyCarAdapter
import com.lladlam.melox.core.provider.qishui.QishuiCarClient
import com.lladlam.melox.core.provider.qishui.QishuiSession
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import org.json.JSONArray

/** Anonymous transport only; JavaScript owns lyric conversion and gets neither credentials nor media metadata. */
internal class ReviewedQishuiLyrics(private val context: Context, private val manifest: PluginManifest, private val digest: String) {
    companion object {
        val binding = LegacyCarAdapter.lyrics
        fun trackId(args: JSONArray, source: String): String {
            require(args.length() == 1) { "INVALID_ARGUMENT" }
            val track = args.getJSONObject(0)
            val id = track.get("id") as? String ?: error("INVALID_ARGUMENT")
            require(track.opt("source") == source && binding.accepts(id)) { "INVALID_ARGUMENT" }
            return id
        }
    }

    fun approved(): Boolean {
        binding.initialize(context)
        return manifest.sourceId == binding.source && binding.approved(digest) && PluginCapability.Lyrics in manifest.capabilities
    }

    private val guest by lazy {
        QishuiSession(carDeviceId = QishuiSessionStore.carDeviceId(context))
    }
    private val client by lazy {
        val fixed = MeloXHttpClient.shared.newBuilder().followRedirects(false).followSslRedirects(false).build()
        QishuiCarClient({ guest }, { guest.carDeviceId }, fixed)
    }

    suspend fun raw(args: JSONArray, current: () -> Boolean): String? {
        check(current()) { "CANCELLED" }
        val raw = client.lyricText(trackId(args, manifest.sourceId.value), guest, current)
        check(current()) { "CANCELLED" }
        return raw?.takeIf { it.length <= 24_000 }
    }
}
