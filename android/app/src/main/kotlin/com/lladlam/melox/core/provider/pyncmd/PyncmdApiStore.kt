package com.lladlam.melox.core.provider.pyncmd

import android.content.Context

/**
 * Local configuration for a user-supplied parsing API in the pyncmd / GD Studio shape:
 *
 * ```
 * {base}?types=search&source={source}&name={keyword}&count=20&pages=1
 * {base}?types=url&source={source}&id={trackId}&br={bitrate}
 * ```
 *
 * Nothing here is remote-controlled: the endpoint is whatever the user typed, which keeps a
 * self-hosted pyncmd instance usable without shipping any third-party default credentials.
 */
object PyncmdApiStore {
    private const val PreferencesName = "melox_pyncmd_api"
    private const val KeyBaseUrl = "base_url"
    private const val KeySource = "source"
    private const val KeyBitrate = "bitrate"

    // 2026-12-17：原来的独立「pyncmd 解析源」总开关已删除，pyncmd 现在并入
    // 「不可用资源从其他平台获取」（CrossProviderPlaybackPreferences）。因此这里不再
    // 保存 enabled 偏好、也不再持有 Compose State / 无 Context 缓存镜像 —— 那个开关的
    // 门控与缓存镜像都归 CrossProviderPlaybackPreferences 统一负责。本文件只剩解析接口
    // 的地址 / 音源 / 码率配置。

    /** Public instance of the pyncmd-compatible API used by the UnblockNeteaseMusic ecosystem. */
    const val DefaultBaseUrl = "https://music-api.gdstudio.xyz/api.php"
    const val DefaultSource = "netease"
    const val DefaultBitrate = 320

    /**
     * Sources documented by the API. `netease`, `kuwo` and `joox` are the ones its own docs mark
     * as stable; the rest are kept selectable because they cost nothing to try and the service
     * enables them dynamically.
     */
    val AvailableSources = listOf("netease", "kuwo", "joox", "migu", "kugou", "tencent", "bilibili")

    val AvailableBitrates = listOf(128, 192, 320, 740, 999)

    fun baseUrl(context: Context): String = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        .getString(KeyBaseUrl, DefaultBaseUrl).orEmpty().trim().ifEmpty { DefaultBaseUrl }

    fun source(context: Context): String = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        .getString(KeySource, DefaultSource).orEmpty().trim().ifEmpty { DefaultSource }

    fun bitrate(context: Context): Int = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        .getInt(KeyBitrate, DefaultBitrate).takeIf { it in AvailableBitrates } ?: DefaultBitrate

    fun write(context: Context, baseUrl: String, source: String, bitrate: Int) {
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString(KeyBaseUrl, baseUrl.trim().ifEmpty { DefaultBaseUrl })
            .putString(KeySource, source.trim().ifEmpty { DefaultSource })
            .putInt(KeyBitrate, bitrate.takeIf { it in AvailableBitrates } ?: DefaultBitrate)
            .apply()
    }
}
