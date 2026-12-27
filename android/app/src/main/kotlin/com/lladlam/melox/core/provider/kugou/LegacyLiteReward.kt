package com.lladlam.melox.core.provider.kugou

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.ReviewedMigrationPackages
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object LegacyLiteReward {
    val route = Binding(MusicSource.KugouLite, "org.melox.kugou-lite", Regex("[0-9]+"),
        ReviewedMigrationPackages.approved(MusicSource.KugouLite), "legacy_rewards")

    private suspend fun <T> scoped(context: Context?, session: () -> KugouSession,
        action: suspend PluginMusicProvider.(() -> Boolean) -> T): T? {
        val app = context ?: return null
        route.initialize(app)
        if (!route.enabled.value) return null
        return withContext(Dispatchers.IO) {
            val before = session()
            check(before.isLoggedIn && before.platform.isLite) { "请先登录酷狗概念版" }
            val registry = MeloXMusicProviders.pluginsOnly
            val plugin = registry[route.source] as? PluginMusicProvider ?: return@withContext null
            if (!route.approved(plugin.archiveDigest)) return@withContext null
            val vault = PluginAccountVault(app, route.source)
            val lease = vault.lease(plugin.archiveDigest) ?: return@withContext null
            if (lease.linkedFingerprint == null || lease.account.accountId != before.userId.toString() ||
                lease.fields["token"] != before.token || lease.policy != plugin.manifest.authentication) return@withContext null
            fun current() = session() == before && lease.current() && lease.selectionStamp == vault.sessionStamp() &&
                registry[route.source] === plugin && route.approved(plugin.archiveDigest)
            check(current())
            plugin.action(::current).also { check(current()) { "账号已切换，请确认操作结果" } }
        }
    }

    suspend fun membership(context: Context?, session: () -> KugouSession): KugouLiteVip? =
        scoped(context, session) { guard ->
            val value = subscriptionStatus(guard)
            KugouLiteVip(value.active, value.premium, value.tier, value.expiresAtSeconds, value.freeListen)
        }

    suspend fun submit(context: Context?, session: () -> KugouSession, upgrade: Boolean, date: LocalDate): JSONObject? {
        return scoped(context, session) { guard ->
            val result = reviewedAction("daily", if (upgrade) "upgrade" else "claim", date.toString(), guard)
            when (result.optString("outcome")) {
                "confirmed", "already" -> JSONObject().put("status", 1).put("outcome", result.getString("outcome"))
                "restricted" -> throw IOException("当前账号暂时无法领取")
                else -> throw IOException("未确认签到结果，请先查看领取记录")
            }
        }
    }
}
