package com.lladlam.melox.core.remoteconfig

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.MonthDay
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.toByteString
import org.json.JSONArray

data class SeasonalCover(
    val start: String,
    val end: String,
    val file: String,
    val sha256: String,
) {
    fun matches(today: LocalDate): Boolean {
        if (start.length == 10) return today in LocalDate.parse(start)..LocalDate.parse(end)
        val day = MonthDay.from(today)
        val a = MonthDay.parse("--$start")
        val b = MonthDay.parse("--$end")
        return if (a <= b) day in a..b else day >= a || day <= b
    }

    companion object {
        internal fun parse(array: JSONArray?): List<SeasonalCover> {
            if (array == null) return emptyList()
            return (0 until minOf(array.length(), 8)).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                runCatching {
                    val start = row.getString("start")
                    val end = row.getString("end")
                    val file = row.getString("file")
                    val hash = row.getString("sha256")
                    require(file.matches(Regex("[a-zA-Z0-9_-]{1,80}\\.webp")))
                    require(hash.matches(Regex("[a-f0-9]{64}")))
                    require(start.length == end.length)
                    if (start.length == 5) {
                        MonthDay.parse("--$start")
                        MonthDay.parse("--$end")
                    } else {
                        require(start.length == 10 && LocalDate.parse(start) <= LocalDate.parse(end))
                    }
                    SeasonalCover(start, end, file, hash)
                }.getOrNull()
            }
        }
    }
}

internal object SeasonalCovers {
    val status = kotlinx.coroutines.flow.MutableStateFlow("等待云控刷新")
    private fun report(message: String) {
        status.value = message
        android.util.Log.i("MeloXCover", message)
    }
    private const val MaxBytes = 3 * 1024 * 1024
    private val writer = Mutex()
    private val http by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS).build()
    }

    private fun directory(context: Context) = File(context.cacheDir, "seasonal-covers")

    internal fun valid(bytes: ByteArray, hash: String) = bytes.size in 1..MaxBytes &&
        bytes.toByteString().sha256().hex() == hash

    private fun read(file: File, hash: String): ByteArray? = runCatching {
        if (file.length() !in 1L..MaxBytes.toLong()) return null
        file.readBytes().takeIf { valid(it, hash) }
    }.getOrNull()

    private fun suitable(bytes: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outMimeType == "image/webp" && bounds.outWidth in 1..2160 &&
            bounds.outHeight in 1..3840 && bounds.outWidth * bounds.outHeight <= 5_000_000
    }

    // Cold launch precedes the foreground refresh. Never wait for the network here.
    fun cached(context: Context, version: Int): Bitmap? = runCatching {
        if (!MeloXRemoteConfigConsent.enabled(context)) return null.also { report("云控未授权") }
        val stored = MeloXRemoteConfigStore(context).read()
        val config = MeloXRemoteConfigVerifier().verify(stored.envelope ?: return null.also { report("尚未缓存签名配置") }).config
        if (!config.appliesTo(version) || config.configVersion < stored.highestConfigVersion) return null.also { report("配置版本不匹配") }
        val today = LocalDate.now()
        val rule = config.seasonalCovers.firstOrNull { it.matches(today) } ?: return null.also { report("$today 无匹配开屏") }
        val bytes = read(File(directory(context), rule.sha256), rule.sha256) ?: return null.also { report("当日图片未缓存或校验失败") }
        check(suitable(bytes))
        checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)).also { report("已解码 ${rule.file}") }
    }.onFailure { report("开屏读取失败：${it.javaClass.simpleName}") }.getOrNull()

    private fun download(rule: SeasonalCover): ByteArray {
        val request = Request.Builder().url("https://mdl.lladlam.top/app/covers/${rule.file}").build()
        return http.newCall(request).execute().use { response ->
            require(response.code == 200 && response.body.contentLength() <= MaxBytes)
            val input = response.body.byteStream()
            val buffer = ByteArray(16384)
            val output = ByteArrayOutputStream()
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(output.size() + n <= MaxBytes)
                output.write(buffer, 0, n)
            }
            output.toByteArray().also { require(valid(it, rule.sha256) && suitable(it)) }
        }
    }

    // Only short disk operations hold the writer lock, never an HTTP call.
    suspend fun sync(context: Context, rules: List<SeasonalCover>) {
        val dir = directory(context)
        val today = LocalDate.now()
        val wanted = rules.filter { it.end.length == 5 || LocalDate.parse(it.end) >= today }
            .sortedByDescending { it.matches(today) }.distinctBy { it.sha256 }
        writer.withLock {
            currentCoroutineContext().ensureActive()
            dir.listFiles()?.filter { file -> wanted.none { it.sha256 == file.name } }?.forEach { it.delete() }
        }
        if (wanted.isEmpty()) report("没有可用的开屏规则")
        for (rule in wanted) {
            currentCoroutineContext().ensureActive()
            if (!MeloXRemoteConfigConsent.enabled(context)) return
            val target = File(dir, rule.sha256)
            val active = rule.matches(today)
            if (read(target, rule.sha256) != null) {
                if (active) report("${rule.file} 已缓存，下次冷启动显示")
                continue
            }
            if (active) report("正在下载 ${rule.file}")
            val bytes = runCatching { download(rule) }.onFailure {
                if (active && currentCoroutineContext().isActive) report("下载失败：${it.javaClass.simpleName}")
            }.getOrNull() ?: continue
            writer.withLock {
                currentCoroutineContext().ensureActive()
                if (!MeloXRemoteConfigConsent.enabled(context)) return
                runCatching {
                    dir.mkdirs()
                    val temp = File(dir, "pending")
                    temp.writeBytes(bytes)
                    check(temp.renameTo(target))
                    if (active) report("${rule.file} 已缓存，下次冷启动显示")
                }.onFailure { if (active) report("开屏写入失败") }
            }
        }
    }
}
