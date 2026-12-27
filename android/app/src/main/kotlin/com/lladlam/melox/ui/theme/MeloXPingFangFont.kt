package com.lladlam.melox.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** PingFangSC TTFs provided by refinec/PingFangSC, pinned to one source commit. */
internal object MeloXPingFangFont {
    private const val SourceCommit = "ec0d24064c7573bea6416b00d719d4ba5342a452"
    private const val Repository = "refinec/PingFangSC"
    private const val RawRoot = "https://raw.githubusercontent.com/$Repository/$SourceCommit/ttf/"
    /** 自有 Cloudflare R2 镜像（mdl.lladlam.top），首选；字节与上游完全一致（已核对长度 + SHA-256）。 */
    private const val OwnRoot = "https://mdl.lladlam.top/font/"
    private const val FontDirectory = "PingFangSC"
    private const val MarkerName = ".installed"
    private const val RegularName = "PingFangSC-Regular.ttf"
    private const val MediumName = "PingFangSC-Medium.ttf"
    private const val SemiboldName = "PingFangSC-Semibold.ttf"
    private const val MaxFontBytes = 12L * 1024 * 1024

    /**
     * 31 MB 的字体在部分网络下从 GitHub 直连拿不到（DNS 污染、TLS 重置、CDN 断流都见过），
     * 所以按顺序尝试多个镜像；每个镜像都要通过长度 + SHA-256 校验才算成功。
     */
    private val Sources: List<FontSource> = listOf(
        FontSource("MeloX R2", OwnRoot),
        FontSource("jsDelivr", "https://cdn.jsdelivr.net/gh/$Repository@$SourceCommit/ttf/"),
        FontSource("jsDelivr-Gcore", "https://gcore.jsdelivr.net/gh/$Repository@$SourceCommit/ttf/"),
        FontSource("jsDelivr-Fastly", "https://fastly.jsdelivr.net/gh/$Repository@$SourceCommit/ttf/"),
        FontSource("ghfast", "https://ghfast.top/$RawRoot"),
        FontSource("gh-proxy", "https://gh-proxy.com/$RawRoot"),
        FontSource("ghproxy", "https://ghproxy.net/$RawRoot"),
        FontSource("GitHub", RawRoot),
    )

    val SourceUrl: String get() = Sources.first().url
    internal val UpstreamSourceUrl: String get() = Sources.last().url

    private val fonts = listOf(
        FontSpec(RegularName, 10_968_108L, "b869cf204e9ac1cfa405505a2bf33f85e474cd0ba954dc9c09ad2cb6e62bd82b"),
        FontSpec(MediumName, 10_922_964L, "1028e6f1eea66710015fbef51f98db2480c414fbcf87528a85fef9ef6c69a994"),
        FontSpec(SemiboldName, 10_898_260L, "5c0378b28840c91a5d9c9f6257a60abdff87e4db49fa793f8b2dfd3eae4686ed"),
    )
    private val downloadBytes = fonts.sumOf(FontSpec::expectedBytes)
    val DownloadBytes: Long get() = downloadBytes
    private val markerContents = buildString {
        appendLine(SourceCommit)
        fonts.forEach { appendLine("${it.fileName}:${it.expectedBytes}:${it.sha256}") }
    }

    /**
     * 字体是单个 11 MB 的长下载，绝不能走 [com.lladlam.melox.core.network.MeloXHttpClient.shared]
     * —— 那个 client 有 20 秒 callTimeout，弱网下必然在读到一半时被判超时。
     */
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var familyCache: FontFamily? = null
    @Volatile private var typefaceCache: Map<Int, Typeface>? = null
    private val downloadMutex = Mutex()
    private val verifiedBytes = AtomicLong(0L)

    /** 上次成功的镜像，下次优先用它，避免每首歌/每次重试都先撞一遍不通的域名。 */
    @Volatile private var preferredSource: FontSource? = null

    /** 下载跑在进程级 scope 里，用户离开设置页也不会被取消。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var job: Job? = null

    /** Invalidates Compose typography and Canvas lyric typefaces after install/removal. */
    var revision by mutableIntStateOf(0)
        private set

    /** 供设置页观察的下载状态，跨越页面进出保留。 */
    var running by mutableStateOf(false)
        private set
    var progressBytes by mutableLongStateOf(0L)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var lastSource by mutableStateOf<String?>(null)
        private set

    private data class FontSpec(val fileName: String, val expectedBytes: Long, val sha256: String)

    private data class FontSource(val label: String, val url: String)

    data class InstalledFonts internal constructor(
        val regular: File,
        val medium: File,
        val semibold: File,
    )

    /** Compatibility helper for the settings screen: all weights must be provisioned. */
    fun fontFile(context: Context): File? = fontFiles(context)?.regular

    /** Returns installed files only after their pinned manifest and lengths match. */
    fun fontFiles(context: Context): InstalledFonts? {
        val directory = fontDirectory(context)
        val marker = File(directory, MarkerName)
        if (!marker.isFile || runCatching { marker.readText() != markerContents }.getOrDefault(true)) return null
        val files = fonts.associateWith { File(directory, it.fileName) }
        if (fonts.any { spec -> files.getValue(spec).let { !it.isFile || it.length() != spec.expectedBytes } }) return null
        return InstalledFonts(
            regular = files.getValue(fonts[0]),
            medium = files.getValue(fonts[1]),
            semibold = files.getValue(fonts[2]),
        )
    }

    fun fontFamily(context: Context): FontFamily? {
        familyCache?.let { return it }
        val installed = fontFiles(context) ?: return null
        return runCatching {
            FontFamily(
                Font(installed.regular, FontWeight.Normal),
                Font(installed.medium, FontWeight.Medium),
                Font(installed.semibold, FontWeight.SemiBold),
                Font(installed.semibold, FontWeight.Bold),
            )
        }.getOrNull()?.also { familyCache = it }
    }

    /** Base CJK typeface for Android Canvas lyric rendering at the nearest available weight. */
    fun typeface(context: Context, weight: FontWeight = FontWeight.Normal): Typeface? {
        val installed = fontFiles(context) ?: return null
        val weightKey = when {
            weight.weight >= FontWeight.SemiBold.weight -> FontWeight.SemiBold.weight
            weight.weight >= FontWeight.Medium.weight -> FontWeight.Medium.weight
            else -> FontWeight.Normal.weight
        }
        typefaceCache?.get(weightKey)?.let { return it }
        val source = when (weightKey) {
            FontWeight.SemiBold.weight -> installed.semibold
            FontWeight.Medium.weight -> installed.medium
            else -> installed.regular
        }
        val typeface = runCatching { Typeface.createFromFile(source) }.getOrNull() ?: return null
        val cache = typefaceCache.orEmpty() + (weightKey to typeface)
        typefaceCache = cache
        return typeface
    }

    /**
     * Starts (or joins) an app-lifetime download. The settings screen may come and go while the
     * 31 MB transfer is still running, so progress/result live here instead of in a composable.
     */
    fun startDownload(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            if (job?.isActive == true) return
            running = true
            failure = null
            progressBytes = 0L
            lastSource = null
            job = scope.launch {
                try {
                    val result = ensureDownloaded(appContext) { done, _ -> progressBytes = done }
                    result.exceptionOrNull()?.let { failure = it.message ?: it.toString() }
                } finally {
                    running = false
                }
            }
        }
    }

    fun clearFailure() {
        failure = null
    }

    suspend fun ensureDownloaded(
        context: Context,
        onProgress: ((downloaded: Long, total: Long) -> Unit)? = null,
    ): Result<InstalledFonts> {
        val result = downloadMutex.withLock { download(context.applicationContext, onProgress) }
        if (result.isSuccess) {
            familyCache = null
            typefaceCache = null
            revision++
        }
        return result
    }

    private suspend fun download(
        context: Context,
        onProgress: ((downloaded: Long, total: Long) -> Unit)?,
    ): Result<InstalledFonts> = withContext(Dispatchers.IO) {
        fontFiles(context)?.let { return@withContext Result.success(it) }
        val directory = fontDirectory(context)
        if (!directory.exists() && !directory.mkdirs()) {
            return@withContext Result.failure(IllegalStateException("无法创建 PingFangSC 字体目录"))
        }
        File(directory, MarkerName).delete()
        verifiedBytes.set(0L)
        progressBytes = 0L
        onProgress?.invoke(0L, downloadBytes)
        val result = runCatching {
            for (spec in fonts) {
                currentCoroutineContext().ensureActive()
                val target = File(directory, spec.fileName)
                if (isVerified(target, spec)) {
                    verifiedBytes.addAndGet(spec.expectedBytes)
                    onProgress?.invoke(verifiedBytes.get(), downloadBytes)
                    continue
                }
                val part = File(directory, "${spec.fileName}.part")
                part.delete()
                fetchFromAnySource(spec, part) { current ->
                    onProgress?.invoke(verifiedBytes.get() + current, downloadBytes)
                }
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                verifiedBytes.addAndGet(spec.expectedBytes)
                onProgress?.invoke(verifiedBytes.get(), downloadBytes)
            }
            writeInstallMarker(directory)
            checkNotNull(fontFiles(context)) { "PingFangSC 字体安装校验失败" }
        }
        if (result.isFailure) {
            File(directory, MarkerName).delete()
            directory.listFiles()?.filter { it.name.endsWith(".part") }?.forEach(File::delete)
            val error = result.exceptionOrNull()
            if (error is CancellationException) throw error
        }
        result
    }

    /** 依次尝试镜像；只有长度与 SHA-256 都对上才采纳，全部失败时把每个镜像的原因报给用户。 */
    private suspend fun fetchFromAnySource(spec: FontSpec, part: File, onProgress: (Long) -> Unit) {
        val errors = LinkedHashMap<String, String>()
        for (source in orderedSources()) {
            currentCoroutineContext().ensureActive()
            part.delete()
            try {
                downloadFont(spec, part, source, onProgress)
                preferredSource = source
                lastSource = source.label
                return
            } catch (cancel: CancellationException) {
                part.delete()
                throw cancel
            } catch (error: Throwable) {
                part.delete()
                errors[source.label] = describe(error)
            }
        }
        throw IllegalStateException(
            buildString {
                append("字体下载失败：${spec.fileName}\n")
                append(errors.entries.joinToString("\n") { "${it.key}：${it.value}" })
                append("\n请检查网络后重试。")
            },
        )
    }

    private fun orderedSources(): List<FontSource> {
        val preferred = preferredSource ?: return Sources
        return listOf(preferred) + Sources.filter { it != preferred }
    }

    private fun describe(error: Throwable): String = when (error) {
        is UnknownHostException -> "域名无法解析"
        is SocketTimeoutException -> "连接超时"
        is InterruptedIOException -> "读写超时"
        is SSLException -> "TLS 握手失败"
        else -> error.message?.takeIf { it.isNotBlank() }?.take(60) ?: error.javaClass.simpleName
    }

    private suspend fun downloadFont(
        spec: FontSpec,
        destination: File,
        source: FontSource,
        onProgress: (Long) -> Unit,
    ) {
        val coroutineContext = currentCoroutineContext()
        val request = Request.Builder()
            .url(source.url + spec.fileName)
            .header("Accept", "application/octet-stream")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = checkNotNull(response.body) { "响应为空" }
            check(body.contentLength() <= MaxFontBytes) { "文件过大" }
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            body.byteStream().use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        copied += read
                        check(copied <= MaxFontBytes) { "文件过大" }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        onProgress(copied)
                    }
                    output.fd.sync()
                }
            }
            check(copied == spec.expectedBytes) { "文件不完整（$copied/${spec.expectedBytes} 字节）" }
            check(digest.digest().toHex() == spec.sha256) { "SHA-256 校验不匹配" }
        }
    }

    private fun isVerified(file: File, spec: FontSpec): Boolean =
        file.isFile && file.length() == spec.expectedBytes && runCatching { sha256(file) == spec.sha256 }.getOrDefault(false)

    private fun writeInstallMarker(directory: File) {
        val marker = File(directory, MarkerName)
        val temporary = File(directory, "$MarkerName.part")
        temporary.writeText(markerContents)
        if (!temporary.renameTo(marker)) {
            temporary.copyTo(marker, overwrite = true)
            temporary.delete()
        }
    }

    fun delete(context: Context) {
        fontDirectory(context).listFiles()?.forEach { it.delete() }
        familyCache = null
        typefaceCache = null
        progressBytes = 0L
        failure = null
        revision++
    }

    private fun fontDirectory(context: Context): File =
        File(context.applicationContext.filesDir, "fonts/$FontDirectory")

    internal fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
