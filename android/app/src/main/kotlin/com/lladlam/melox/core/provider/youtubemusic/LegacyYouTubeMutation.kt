package com.lladlam.melox.core.provider.youtubemusic

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.PluginJson
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import org.json.JSONObject

/** Authenticated InnerTube remains a fixed native transport. The worker sees no channel tokens. */
internal object LegacyYouTubeMutation {
    val route = Binding(MusicSource.YouTubeMusic, "org.melox.youtube-music", Regex("[A-Za-z0-9_-]{1,256}"),
        ReviewedMigrationPackages.approved(MusicSource.YouTubeMusic), "legacy_library_mutation")

    internal fun validate(expected: JSONObject, plan: JSONObject): JSONObject {
        require(plan.length() == 2 && plan.get("operation") == expected.get("action"))
        val text = plan.get("payload") as String
        PluginJson.check(text, 4096)
        val payload = JSONObject(text)
        require(payload.length() == expected.length() - 1)
        expected.keys().forEach { key -> if (key != "action") require(expected.get(key) == payload.get(key)) }
        return payload
    }
    /** Members and anchors remain native. The adapter must echo fixed intent slots exactly. */
    internal fun projectedIntent(input: JSONObject): JSONObject = JSONObject(input.toString()).apply {
        if (has("member")) put("member", "selected-member")
        if (has("successor")) put("successor", "selected-successor")
    }

    internal fun validatedIntent(input: JSONObject, plan: JSONObject): JSONObject {
        val verified = validate(projectedIntent(input), plan)
        for (field in listOf("member", "successor")) {
            if (input.has(field)) verified.put(field, input.getString(field))
        }
        return verified
    }

    suspend fun <T> dispatch(app: Context, before: YouTubeSession, input: JSONObject,
        send: suspend (JSONObject) -> T): T = YouTubeSessionStore.mutate(app, before) {
        route.initialize(app)
        val registry = if (route.enabled.value) MeloXMusicProviders.pluginsOnly else null
        val plugin = (registry?.get(route.source) as? PluginMusicProvider)?.takeIf { route.approved(it.archiveDigest) }
        fun current() = YouTubeSessionStore.read(app) == before && (plugin == null ||
            registry?.get(route.source) === plugin && route.approved(plugin.archiveDigest))
        val payload = if (plugin == null) input else validatedIntent(input, plugin.libraryMutation(projectedIntent(input), ::current))
        check(current()) { "账号、频道或音源已切换" }
        send(payload).also { check(current()) { "账号、频道或音源已切换，请刷新歌单" } }
    }
}
