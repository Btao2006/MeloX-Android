package com.lladlam.melox.core.network

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer

/** 流量分类：与「网络用量」页逐行对应。 */
enum class MeloXNetworkCategory(val prefKey: String) {
    Playback("playback"),
    Prefetch("prefetch"),
    Download("download"),
    Lyrics("lyrics"),
    Artwork("artwork"),
    Other("other"),
    ;

    companion object {
        fun fromPrefKey(value: String?): MeloXNetworkCategory? =
            entries.firstOrNull { it.prefKey == value }
    }
}

/**
 * 应用级网络用量统计（按天 + 累计，按分类）。
 *
 * 记录点：
 *  · 播放 / 预下载 —— `MeloXCountedDataSourceFactory` 包住 media3 的 DataSource；
 *  · 本地下载 —— 下载请求带 `X-MeloX-Usage: download`，由 [MeloXUsageInterceptor] 计入；
 *  · 歌词 / 封面 —— 同一个拦截器按 URL 归类，或由调用方显式打头；
 *  · 其余 API 小流量归到 Other。
 *
 * 写入是批量缓冲的：每 32 KB 或 2 秒落一次 SharedPreferences，避免逐字节写盘。
 */
object MeloXNetworkUsage {
    private const val PrefsName = "melox_network_usage"
    private const val TodayPrefix = "today:"
    private const val TotalPrefix = "total:"
    private const val FlushThresholdBytes = 32L * 1024L
    private const val FlushIntervalMs = 2_000L
    private const val KeepDays = 7

    private val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
    private val pending = ConcurrentHashMap<MeloXNetworkCategory, AtomicLong>()
    private val lastFlush = AtomicLong(0L)
    private val pendingTotal = AtomicLong(0L)
    private val scope = ThreadLocal<MeloXNetworkCategory?>()

    @Volatile
    private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    /** 记录一次真实网络字节（缓存命中不该调用这里）。 */
    fun record(category: MeloXNetworkCategory, bytes: Long) {
        if (bytes <= 0L) return
        pending.getOrPut(category) { AtomicLong() }.addAndGet(bytes)
        if (pendingTotal.addAndGet(bytes) >= FlushThresholdBytes ||
            System.currentTimeMillis() - lastFlush.get() >= FlushIntervalMs
        ) {
            flush()
        }
    }

    /** 把缓冲写盘。退出/进设置页前调用一次，保证数字不丢。 */
    fun flush() {
        val context = appContext ?: return
        synchronized(this) {
            pendingTotal.set(0L)
            lastFlush.set(System.currentTimeMillis())
            if (pending.isEmpty()) return
            val day = dayFormat.format(Date())
            val preferences = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            val editor = preferences.edit()
            for ((category, counter) in pending) {
                val bytes = counter.getAndSet(0L)
                if (bytes <= 0L) continue
                val todayKey = "$TodayPrefix${category.prefKey}:$day"
                editor.putLong(todayKey, preferences.getLong(todayKey, 0L) + bytes)
                val totalKey = "$TotalPrefix${category.prefKey}"
                editor.putLong(totalKey, preferences.getLong(totalKey, 0L) + bytes)
            }
            editor.apply()
            prune(preferences, day)
        }
    }

    /** 今日各分类用量。 */
    fun today(context: Context): Map<MeloXNetworkCategory, Long> {
        flush()
        val preferences = context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        val day = dayFormat.format(Date())
        return MeloXNetworkCategory.entries.associateWith { category ->
            preferences.getLong("$TodayPrefix${category.prefKey}:$day", 0L)
        }
    }

    /** 累计各分类用量。 */
    fun total(context: Context): Map<MeloXNetworkCategory, Long> {
        flush()
        val preferences = context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        return MeloXNetworkCategory.entries.associateWith { category ->
            preferences.getLong("$TotalPrefix${category.prefKey}", 0L)
        }
    }

    /** 清空统计（今日 + 累计）。 */
    fun reset(context: Context) {
        synchronized(this) {
            pending.values.forEach { it.set(0L) }
            pendingTotal.set(0L)
        }
        context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    fun <T> withScope(category: MeloXNetworkCategory, block: () -> T): T {
        val previous = scope.get()
        scope.set(category)
        return try {
            block()
        } finally {
            scope.set(previous)
        }
    }

    fun currentScope(): MeloXNetworkCategory? = scope.get()

    private fun prune(preferences: android.content.SharedPreferences, currentDay: String) {
        val current = currentDay.toLongOrNull() ?: return
        val stale = preferences.all.keys.filter { key ->
            if (!key.startsWith(TodayPrefix)) return@filter false
            val day = key.substringAfterLast(':').toLongOrNull() ?: return@filter false
            current - day > KeepDays
        }
        if (stale.isEmpty()) return
        val editor = preferences.edit()
        stale.forEach(editor::remove)
        editor.apply()
    }
}

/**
 * 给 OkHttp 请求计流量。
 *
 * 分类优先看请求头 `X-MeloX-Usage`（下载等调用点显式标注），否则按 URL 猜：
 * 歌词接口 → Lyrics，图片 → Artwork，其余 → [defaultCategory]。
 * 只有真正走了网络（`networkResponse != null`）才计数，缓存命中不计。
 */
class MeloXUsageInterceptor(
    private val defaultCategory: MeloXNetworkCategory = MeloXNetworkCategory.Other,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.networkResponse == null) return response
        val declared = MeloXNetworkCategory.fromPrefKey(request.header(UsageHeader))
        val category = declared ?: classify(request.url.toString(), defaultCategory)
        val body = response.body ?: return response
        return response.newBuilder().body(CountingBody(body, category)).build()
    }

    private class CountingBody(
        private val delegate: ResponseBody,
        private val category: MeloXNetworkCategory,
    ) : ResponseBody() {
        override fun contentType() = delegate.contentType()
        override fun contentLength() = delegate.contentLength()
        override fun source() = object : ForwardingSource(delegate.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = super.read(sink, byteCount)
                if (read > 0L) MeloXNetworkUsage.record(category, read)
                return read
            }
        }.buffer()
    }

    companion object {
        const val UsageHeader = "X-MeloX-Usage"

        private val lyricsMarkers = listOf("/lyric", "lyrics", ".lrc", ".krc", ".qrc", ".yrc", ".ttml", "amll")
        private val artworkMarkers = listOf(".jpg", ".jpeg", ".png", ".webp", ".heic", ".avif", "image")

        fun classify(url: String, fallback: MeloXNetworkCategory): MeloXNetworkCategory {
            val lower = url.lowercase()
            if (lyricsMarkers.any { lower.contains(it) }) return MeloXNetworkCategory.Lyrics
            if (artworkMarkers.any { lower.contains(it) }) return MeloXNetworkCategory.Artwork
            return fallback
        }
    }
}
