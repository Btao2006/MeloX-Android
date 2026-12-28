package com.lladlam.melox.core.plugin

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.provider.bilibili.BilibiliSessionStore
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import com.lladlam.melox.core.provider.spotify.SpotifySessionStore
import com.lladlam.melox.core.provider.qqmusic.QQMusicSessionStore
import com.lladlam.melox.core.provider.kuwo.KuwoSessionStore
import com.lladlam.melox.core.provider.kugou.KugouSessionStore

/** Explicit host-side link, not a copy of a login. Never exposes cookie jars or refresh tokens to JS. */
internal object LegacyAccountLink {
    internal class Grant(val token: String, identity: String, val expiresAt: Long? = null,
        val fields: Map<String, String> = emptyMap(), val accountId: String? = null) {
        val fingerprint = PluginPackageTrust.sha256(identity.toByteArray(Charsets.UTF_8))
    }
    private val kugou = PluginAuthentication("session", "Cookie", "", setOf("gateway.kugou.com"),
        fields = listOf("userid", "token", "mid", "dfid"), cookieHeader = "userid={{userid}}; token={{token}}; mid={{mid}}; dfid={{dfid}}")
    internal fun policy(source: SourceId): Pair<MusicSource, PluginAuthentication>? = when (source.value) {
        "plugin:org.melox.kugou" -> MusicSource.Kugou to kugou
        "plugin:org.melox.kugou-lite" -> MusicSource.KugouLite to kugou.copy(domains = setOf("gateway.kugou.com", "kugouvip.kugou.com"))
        "plugin:org.melox.qqmusic" -> MusicSource.QQMusic to PluginAuthentication("session", "Cookie", "",
            setOf("u.y.qq.com", "c6.y.qq.com"), fields = listOf("uin", "qm_keyst"),
            cookieHeader = "uin={{uin}}; qqmusic_uin={{uin}}; qm_keyst={{qm_keyst}}")
        "plugin:org.melox.kuwo" -> MusicSource.Kuwo to PluginAuthentication("session", "Cookie", "",
            setOf("nplserver.kuwo.cn", "mobilist.kuwo.cn"), fields = listOf("uid", "loginSid"), cookieHeader = "uid={{uid}}")
        "plugin:org.melox.netease" -> MusicSource.Netease to PluginAuthentication("apiToken", "Cookie", "MUSIC_U=", setOf("music.163.com"))
        "plugin:org.melox.bilibili" -> MusicSource.Bilibili to PluginAuthentication("apiToken", "Cookie", "SESSDATA=", setOf("api.bilibili.com"))
        "plugin:org.melox.qishui" -> MusicSource.Qishui to PluginAuthentication("apiToken", "Cookie", "sessionid=", setOf("api.qishui.com"))
        "plugin:org.melox.spotify" -> MusicSource.Spotify to PluginAuthentication("apiToken", "Authorization", "Bearer ", setOf("api.spotify.com"))
        else -> null
    }
    // IDs are interpolated as numeric literals. Reject ambiguous or malformed imports too.
    fun validFields(source: SourceId, fields: Map<String, String>): Boolean {
        val key = when (source.value) {
            "plugin:org.melox.kugou", "plugin:org.melox.kugou-lite" -> "userid"
            "plugin:org.melox.qqmusic" -> "uin"
            "plugin:org.melox.kuwo" -> "uid"
            else -> return true
        }
        return fields[key]?.matches(Regex("[1-9][0-9]{0,18}")) == true && fields.values.all { field ->
            field.isNotEmpty() && field.all { it.code in 33..126 && it !in ";,\\\"{}" }
        }
    }
    fun approved(source: SourceId, archive: String, auth: PluginAuthentication): MusicSource? {
        val (legacy, exact) = policy(source) ?: return null
        return legacy.takeIf { auth == exact && archive in ReviewedMigrationPackages.approved(legacy) }
    }
    // Explicit account links only. Media, native login and host writes use their own review gates.
    private val linkArchives = mapOf(
        MusicSource.Netease to setOf("847ec40f719abcd0f81d8221445e926a200196020a41eab2e7a5301bfdf3794b", "35377be08a2f6133c96e4b3097b5ae0cced89c585f888f2e3941c9906a093a5d"),
        MusicSource.Bilibili to setOf("112ea8c78f451a7cbea231c0acde4d7c1a395167891a4c7765bcb49aa2369d04", "3c7313099b6b984e98488bed3a362975d8b31983d4952ad6d3c50d44feb060ff"),
        MusicSource.Qishui to setOf("886571c3e4c58e0a90865afa65a8c4f31b833c437e69df5eedbcf797c59dd7f9", "850e65e20bfde1267bbf71114e7aea816ac1c124469aeda0dcd68ec46d3397b7"),
        MusicSource.Spotify to setOf("49081a4f8b95350ab78d006d1c39a2a8dc83ff710ec46d317f7da8f6f2ceec5e"),
        MusicSource.QQMusic to setOf("104ab83d46397028a228e525219e343c7c786fbd37a7bb3af9e96e6d0af796ce"),
        MusicSource.Kuwo to setOf("1fba793b02b57d61f1e2b6860825faf6b0c13c9e3cb484191e5ec6a4df3b4f15"),
        MusicSource.Kugou to setOf("ec0800e293abfe26e8655e34460bdbef170751f48127f750e5a69b4cbefe8be6", "1b7c16f4e8161b6beaa1f5c29e10ca45df8dde8c46f1815da7bac26e1c1326c6"),
        MusicSource.KugouLite to setOf("c0402d412b7e996bfae9d53ef1557f7f303b6d9cdc927779086fee09f52cc2db"),
    )

    fun linkTarget(source: SourceId, archive: String, auth: PluginAuthentication): MusicSource? {
        val (legacy, expected) = policy(source) ?: return null
        return legacy.takeIf { auth == expected && (archive in linkArchives[legacy].orEmpty() ||
            legacy == MusicSource.Spotify && DevelopmentLoginPackages.matches(source, archive)) }
    }

    fun grant(app: Context, source: SourceId, archive: String, auth: PluginAuthentication): Grant? {
        val legacy = linkTarget(source, archive, auth) ?: return null
        val grant = when (legacy) {
            MusicSource.QQMusic -> QQMusicSessionStore.read(app).let {
                if (!it.isLoggedIn) return null
                Grant("session", it.uin + ":" + it.musicKey, fields = mapOf("uin" to it.uin, "qm_keyst" to it.musicKey), accountId = it.uin)
            }
            MusicSource.Kuwo -> KuwoSessionStore.read(app).let {
                if (!it.isLoggedIn) return null
                Grant("session", it.userId + ":" + it.token, fields = mapOf("uid" to it.userId, "loginSid" to it.token), accountId = it.userId)
            }
            MusicSource.Kugou, MusicSource.KugouLite -> {
                val login = if (legacy == MusicSource.Kugou) KugouSessionStore.read(app) else KugouSessionStore.readLite(app)
                if (!login.isLoggedIn || login.platform.isLite != (legacy == MusicSource.KugouLite)) return null
                val user = login.userId.toString()
                Grant("session", "$user:${login.token}", fields = mapOf("userid" to user, "token" to login.token,
                    "mid" to login.mid, "dfid" to login.dfid.ifBlank { "-" }), accountId = user)
            }
            MusicSource.Netease -> {
                val cookie = NeteaseSessionStore.parseCookie(NeteaseSessionStore.readCookie(app))
                val token = cookie["MUSIC_U"] ?: return null
                Grant(token, token)
            }
            MusicSource.Bilibili -> BilibiliSessionStore.read(app).let {
                if (!it.isLoggedIn) return null
                Grant(it.sessData, it.userId + ":" + it.sessData)
            }
            MusicSource.Qishui -> QishuiSessionStore.read(app).let {
                if (it.ticket.isNotBlank()) return null
                Grant(it.sessionId, it.userId + ":" + it.sessionId)
            }
            MusicSource.Spotify -> SpotifySessionStore.read(app).let {
                if (it.accountId.isBlank() || it.expiresAtEpochMs <= System.currentTimeMillis()) return null
                Grant(it.accessToken, it.accountId, it.expiresAtEpochMs)
            }
            else -> return null
        }
        if (!validFields(source, grant.fields) || grant.fields.keys != auth.fields.toSet() || grant.fields.values.any { field ->
                field.length !in 1..4096 || field.any { it.code !in 33..126 || it in ";,\\\"{}" }
            }) return null
        return grant.takeIf { it.token.length in 1..4096 && it.token.all { c -> c.code in 33..126 && c !in ";,\\\"" } }
    }
}
