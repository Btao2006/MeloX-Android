package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId

/**
 * 账号卡资料缓存（昵称 / 头像 / 账号 ID）。
 *
 * 为什么需要它：各 provider 的 `accountSummary()` / `accountProfile()` 是**网络**调用，
 * 而设置页账号卡是同步渲染的。拉到资料后先落本地，下次进页面直接读，避免每次
 * 打开设置都等一次网络；离线时也能显示上次拿到的昵称和头像。
 *
 * ⚠ 只缓存展示用资料，**不缓存任何凭据**；退出登录时由调用方按源清掉。
 */
object ProviderProfileCache {
    private const val PreferencesName = "melox_provider_profiles"

    data class Entry(
        val accountId: String,
        val nickname: String,
        val avatarUrl: String?,
    )

    fun read(context: Context, source: SourceId): Entry? {
        val preferences = context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        val prefix = keyPrefix(source)
        val nickname = preferences.getString("$prefix.nickname", "").orEmpty()
        if (nickname.isBlank()) return null
        return Entry(
            accountId = preferences.getString("$prefix.account_id", "").orEmpty(),
            nickname = nickname,
            avatarUrl = preferences.getString("$prefix.avatar", "").orEmpty().takeIf(String::isNotBlank),
        )
    }

    fun read(context: Context, source: MusicSource): Entry? = read(context, SourceId.fromBuiltIn(source))

    fun write(
        context: Context,
        source: SourceId,
        accountId: String,
        nickname: String,
        avatarUrl: String?,
    ) {
        if (nickname.isBlank()) return
        context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString("${keyPrefix(source)}.account_id", accountId)
            .putString("${keyPrefix(source)}.nickname", nickname)
            .putString("${keyPrefix(source)}.avatar", avatarUrl.orEmpty())
            .apply()
    }

    fun write(
        context: Context,
        source: MusicSource,
        accountId: String,
        nickname: String,
        avatarUrl: String?,
    ) = write(context, SourceId.fromBuiltIn(source), accountId, nickname, avatarUrl)

    fun clear(context: Context, source: SourceId) {
        val preferences = context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        val prefix = keyPrefix(source)
        preferences.edit()
            .remove("$prefix.account_id")
            .remove("$prefix.nickname")
            .remove("$prefix.avatar")
            .apply()
    }

    fun clear(context: Context, source: MusicSource) = clear(context, SourceId.fromBuiltIn(source))

    private fun keyPrefix(source: SourceId): String = "profile.${source.value}"
}
