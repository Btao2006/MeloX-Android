package com.lladlam.melox.core.provider.qqmusic

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.plugin.*
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import org.json.JSONObject

internal object LegacyQQFavorite {
    val binding = Binding(MusicSource.QQMusic, "org.melox.qqmusic", Regex("[A-Za-z0-9]{1,40}"),
        ReviewedMigrationPackages.approved(MusicSource.QQMusic), "legacy_favorite_write")
    class Plan(val method: String, val params: JSONObject, val current: () -> Boolean)

    internal fun validate(result: JSONObject, song: QQMusicFavoriteClient.SongWriteRef, favorite: Boolean): JSONObject {
        require(result.length() == 2 && result.get("operation") == qqFavoriteWriteMethod(favorite))
        val raw = result.get("payload") as String
        PluginJson.check(raw, 4096)
        val param = JSONObject(raw)
        require(param.length() == 4 && param.get("dirId") == QQ_LIKED_DIRECTORY_ID && param.get("tid") == 0 &&
            param.get("bFmtUtf8") == true)
        val rows = param.getJSONArray("v_songInfo")
        require(rows.length() == 1)
        val row = rows.getJSONObject(0)
        require(row.length() == 2 && row.get("songId") == song.songId.toString() && row.get("songType") == song.songType)
        row.put("songId", song.songId)
        return param
    }
    suspend fun plan(context: Context?, session: () -> QQMusicSession, before: QQMusicSession,
        mid: String, song: QQMusicFavoriteClient.SongWriteRef, favorite: Boolean): Plan? {
        val app = context ?: return null
        binding.initialize(app)
        if (!binding.enabled.value) return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[binding.source] as? PluginMusicProvider ?: return null
        if (!binding.approved(plugin.archiveDigest)) return null
        require(binding.accepts(mid) && song.songId > 0 && song.songType >= 0)
        val vault = PluginAccountVault(app, binding.source)
        val lease = checkNotNull(vault.lease(plugin.archiveDigest)) { "请重新关联 QQ 音乐账号" }
        check(lease.linkedFingerprint != null && lease.policy == plugin.manifest.authentication &&
            lease.fields["uin"] == before.uin && lease.fields["qm_keyst"] == before.musicKey)
        fun current() = binding.approved(plugin.archiveDigest) && registry[binding.source] === plugin &&
            vault.sessionStamp() == lease.selectionStamp && lease.current() && session() == before
        check(current())
        val input = JSONObject().put("action", "favorite").put("song", song.songId.toString())
            .put("songType", song.songType).put("value", favorite)
        val result = plugin.libraryMutation(input, ::current)
        check(current())
        return Plan(result.getString("operation"), validate(result, song, favorite), ::current)
    }
}
