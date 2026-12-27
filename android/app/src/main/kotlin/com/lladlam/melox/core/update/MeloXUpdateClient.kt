package com.lladlam.melox.core.update

import android.content.Context
import android.os.Build
import com.lladlam.melox.core.MeloXVersion
import com.lladlam.melox.core.network.MeloXGitHubRouting
import com.lladlam.melox.core.network.MeloXHttpClient
import com.lladlam.melox.core.network.RetryInterceptor
import com.lladlam.melox.core.network.readBoundedBytes
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class MeloXReleaseAsset(
    val abi: String,
    val name: String,
    val url: String,
    val sha256: String,
    val bytes: Long,
)

data class MeloXRelease(
    val version: String,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val publishedAt: String,
    /** Release tag explicitly marks a security fix (`*-security`). */
    val securityCritical: Boolean = false,
    /** Declared digest when the release source provides one. */
    val apkSha256: String? = null,
    val apkBytes: Long = 0L,
    /** Downloadable APK entries reported by the selected release source. */
    val assets: List<MeloXReleaseAsset> = emptyList(),
)

/** Latest commit on the default branch, for development-build update checks. */
data class MeloXDevCommit(
    val sha: String,
    val message: String,
    val author: String,
    val committedAt: String,
)

class MeloXUpdateClient(
    context: Context? = null,
    private val httpClient: OkHttpClient = MeloXHttpClient.shared,
    routing: MeloXGitHubRouting? = null,
) {
    private val routing = routing ?: context?.let { MeloXGitHubRouting(it, httpClient) }

    suspend fun latestStableRelease(forceSourceBenchmark: Boolean = false): MeloXRelease = withContext(Dispatchers.IO) {
        // Only the manifest goes through LightCDN; APK URLs remain independent.
        val cdn = tryMirrorManifest(CdnManifestUrl, forceSourceBenchmark)
        if (!forceSourceBenchmark && cdn != null && isNewerThanInstalled(cdn.version)) {
            return@withContext cdn
        }
        // A valid but old CDN cache entry must not hide a newer mirror revision.
        // Manual checks compare both mirrors even if the CDN already offers an update.
        val mirror = tryMirrorManifest(MirrorManifestUrl, forceSourceBenchmark)
        if (mirror != null && (cdn == null || !isNewer(cdn.version, mirror.version))) return@withContext mirror
        if (cdn != null) return@withContext cdn

        val router = requireNotNull(routing) { "Context is required for update requests" }
        var lastError: Throwable? = null
        val sources = router.candidates(forceSourceBenchmark)
        for (source in sources) {
            val request = Request.Builder()
                .url(router.routedUrl(source, GitHubReleasesUrl))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MeloX-Android")
                .build()
            val result = runCatching {
                router.client(source).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("${source.label} HTTP ${response.code}")
                    parseReleases(response.body.string())
                        ?: throw IOException("${source.label} 没有可用的 Android Release")
                }
            }
            result.getOrNull()?.let { return@withContext it }
            lastError = result.exceptionOrNull()
        }
        for (source in sources) {
            val request = Request.Builder()
                .url(router.routedUrl(source, MeloXGitHubRouting.UpdateManifestUrl))
                .header("Accept", "application/json")
                .header("User-Agent", "MeloX-Android")
                .build()
            val result = runCatching {
                router.client(source).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("${source.label} HTTP ${response.code}")
                    parseManifest(response.body.string())
                }
            }
            result.getOrNull()?.let { return@withContext it }
            lastError = result.exceptionOrNull()
        }
        throw IOException("更新检查失败：${lastError?.message ?: "所有 GitHub 源均不可用"}")
    }

    /**
     * Downloads an incremental-update patch, verifying its declared size and
     * SHA-256 before returning it. Mirrors the full-APK download routing, and
     * gives up (returns `null`) so the caller can fall back to the full APK.
     */
    suspend fun downloadPatch(
        context: Context,
        patch: com.lladlam.melox.core.remoteconfig.MeloXRemoteUpdatePatch,
    ): java.io.File? = withContext(Dispatchers.IO) {
        val router = requireNotNull(routing) { "Context is required for patch downloads" }
        val target = java.io.File(context.cacheDir, "melox_patch_${patch.toVersion}.bin")
        var lastError: Throwable? = null
        for (source in router.candidates()) {
            val result = runCatching {
                target.delete()
                val request = Request.Builder().url(router.routedUrl(source, patch.patchUrl)).build()
                router.client(source).newBuilder()
                    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(180, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                    .newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "HTTP ${response.code}" }
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        var written = 0L
                        response.body.byteStream().use { input ->
                            target.outputStream().buffered(1 shl 16).use { output ->
                                val buffer = ByteArray(1 shl 16)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    written += read
                                    check(written <= patch.patchBytes) { "patch larger than declared" }
                                    digest.update(buffer, 0, read)
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        check(written == patch.patchBytes) { "patch size mismatch: $written" }
                        val actual = digest.digest().joinToString("") { "%02x".format(it) }
                        check(actual.equals(patch.patchSha256, ignoreCase = true)) { "patch sha256 mismatch" }
                    }
            }
            result.onSuccess { return@withContext target }
            lastError = result.exceptionOrNull()
        }
        android.util.Log.w("MeloXUpdate", "patch download failed", lastError)
        target.delete()
        null
    }

    suspend fun downloadUrl(release: MeloXRelease): String? = withContext(Dispatchers.IO) {
        val original = release.apkUrl ?: return@withContext null
        // 自家桶的地址不需要（也不能）套 ghfast 之类的 GitHub 路由。
        if (!original.startsWith(ReleaseDownloadPrefix)) return@withContext original
        val router = requireNotNull(routing) { "Context is required for update requests" }
        val source = router.candidates().firstOrNull() ?: return@withContext original
        router.routedUrl(source, original)
    }

    /**
     * Rolling development-build APK, routed through the same mirror selection as
     * release downloads so the file can be fetched without reaching github.com
     * directly and without a GitHub login.
     */
    suspend fun devBuildUrl(): String = withContext(Dispatchers.IO) {
        val router = requireNotNull(routing) { "Context is required for update requests" }
        val source = router.candidates().firstOrNull() ?: return@withContext DevBuildPageUrl
        router.routedUrl(source, DevBuildPageUrl)
    }

    private fun tryMirrorManifest(url: String, revalidate: Boolean): MeloXRelease? =
        try {
            fetchMirrorManifest(url, revalidate)
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Small manifest fetch; only the CDN uses the compressed-cache-isolated variant. */
    private fun fetchMirrorManifest(url: String, revalidate: Boolean): MeloXRelease {
        val isCdn = url == CdnManifestUrl
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "MeloX-Android")
            .header(RetryInterceptor.NO_RETRY_HEADER, "true")
            .cacheControl(if (revalidate) CacheControl.FORCE_NETWORK else ManifestCacheControl)
            .apply { if (isCdn) header("Accept-Encoding", "identity") }
            .build()
        val client = httpClient.newBuilder()
            .followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(if (isCdn) 3 else 8, TimeUnit.SECONDS)
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("mirror HTTP ${response.code}")
            val encoding = response.header("Content-Encoding")
            if (encoding != null && !encoding.equals("identity", ignoreCase = true)) {
                throw IOException("Unsupported manifest Content-Encoding: $encoding")
            }
            val body = response.body.byteStream().readBoundedBytes(MaxMirrorManifestBytes)
            // Some edges have returned compressed bytes without Content-Encoding. Do not treat
            // an HTTP 200 as success unless the entire body parses as a supported manifest.
            parseManifest(body.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
        }
    }

    internal fun parseManifest(body: String, supportedAbis: List<String> = Build.SUPPORTED_ABIS.orEmpty().toList()): MeloXRelease {
        val value = JSONObject(body)
        val version = value.getString("version").trim()
        val pageUrl = value.getString("pageUrl").trim()
        require(versionParts(version) != null && pageUrl.startsWith("https://github.com/MeloX-Third/MeloX-Android/releases/")) {
            "更新清单格式错误"
        }

        fun trusted(url: String): Boolean = ApkUrlPrefixes.any { url.startsWith(it) }

        val assets = buildList {
            val array = value.optJSONArray("assets") ?: return@buildList
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val url = item.optString("url").trim()
                val name = item.optString("name").trim()
                if (name.isBlank() || !trusted(url)) continue
                add(
                    MeloXReleaseAsset(
                        abi = item.optString("abi").trim().ifBlank { apkAbi(name) },
                        name = name,
                        url = url,
                        sha256 = item.optString("sha256").trim(),
                        bytes = item.optLong("bytes", 0L),
                    ),
                )
            }
        }

        val preferred = selectApk(assets, supportedAbis)
        val declaredUrl = value.optString("apkUrl").trim().takeIf(String::isNotBlank)
        require(declaredUrl == null || trusted(declaredUrl)) { "更新下载地址不受信任" }
        // Only use the legacy top-level APK when the manifest has no asset list.
        // Otherwise a default arm64 URL can bypass an explicit ABI mismatch.
        val legacy = declaredUrl?.takeIf { assets.isEmpty() }?.let { url ->
            val name = value.optString("apkName").trim().ifBlank { url.substringAfterLast('/') }
            selectApk(
                listOf(MeloXReleaseAsset(apkAbi(name), name, url, value.optString("apkSha256").trim(),
                    value.optLong("apkBytes", 0L))),
                supportedAbis,
            )
        }
        val selected = preferred ?: legacy

        return MeloXRelease(
            version = version,
            name = value.optString("name").ifBlank { version },
            notes = value.optString("notes"),
            pageUrl = pageUrl,
            apkUrl = selected?.url,
            apkName = selected?.name,
            publishedAt = value.optString("publishedAt"),
            securityCritical = value.optBoolean("securityCritical", false) || isSecurityTag(version),
            apkSha256 = selected?.sha256?.takeIf(String::isNotBlank),
            apkBytes = selected?.bytes ?: 0L,
            assets = assets,
        )
    }

    internal fun parseReleases(body: String, supportedAbis: List<String> = Build.SUPPORTED_ABIS.orEmpty().toList()): MeloXRelease? {
        val releases = JSONArray(body)
        return (0 until releases.length())
            .asSequence()
            .mapNotNull(releases::optJSONObject)
            .filterNot { it.optBoolean("draft", false) }
            .mapNotNull { value ->
                val tag = value.optString("tag_name").trim()
                val parts = versionParts(tag) ?: return@mapNotNull null
                val pageUrl = value.optString("html_url").trim()
                if (!pageUrl.startsWith(ReleasePagePrefix)) return@mapNotNull null
                val assets = value.optJSONArray("assets")?.let { array ->
                    (0 until array.length()).mapNotNull assetLoop@ { index ->
                        val asset = array.optJSONObject(index) ?: return@assetLoop null
                        val name = asset.optString("name").trim()
                        val url = asset.optString("browser_download_url").trim()
                        if (!name.endsWith(".apk", ignoreCase = true) || !url.startsWith(ReleaseDownloadPrefix)) {
                            return@assetLoop null
                        }
                        MeloXReleaseAsset(
                            abi = apkAbi(name),
                            name = name,
                            url = url,
                            sha256 = asset.optString("digest").removePrefix("sha256:"),
                            bytes = asset.optLong("size", 0L),
                        )
                    }
                }.orEmpty()
                val selected = selectApk(assets, supportedAbis)
                parts to MeloXRelease(
                    version = tag,
                    name = value.optString("name").ifBlank { tag },
                    notes = value.optString("body"),
                    pageUrl = pageUrl,
                    apkUrl = selected?.url,
                    apkName = selected?.name,
                    apkSha256 = selected?.sha256?.takeIf(String::isNotBlank),
                    apkBytes = selected?.bytes ?: 0L,
                    assets = assets,
                    publishedAt = value.optString("published_at"),
                    securityCritical = isSecurityTag(tag),
                )
            }
            .maxWithOrNull(compareBy<Pair<List<Int>, MeloXRelease>>(
                { it.first[0] },
                { it.first[1] },
                { it.first[2] },
                { revisionOf(it.second.version) },
                { it.second.publishedAt },
            ))
            ?.second
    }

    fun isNewerThanInstalled(latest: String): Boolean =
        isNewer(latest, MeloXVersion.name, MeloXVersion.rev)

    fun isNewer(latest: String, current: String, currentRevision: Int = revisionOf(current)): Boolean {
        val left = versionParts(latest) ?: return false
        val right = versionParts(current) ?: return false
        for (index in left.indices) {
            val difference = left[index].compareTo(right[index])
            if (difference != 0) return difference > 0
        }
        // 同一个 x.y.z 时，`0.8.0-v3` 表示这条正式版线上的第 3 次重发，
        // 比 `0.8.0`（= v1）和 `0.8.0-v2` 都新。
        return revisionOf(latest) > currentRevision
    }

    /** An unsuffixed release and historical suffixes such as -security are revision 1. */
    private fun revisionOf(version: String): Int =
        RevisionSuffix.find(version.trim())?.groupValues?.get(1)?.toIntOrNull() ?: 1

    private fun apkAbi(name: String): String {
        val normalized = name.lowercase()
        return when {
            "arm64-v8a" in normalized -> "arm64-v8a"
            "armeabi-v7a" in normalized -> "armeabi-v7a"
            "x86_64" in normalized -> "x86_64"
            Regex("(?:^|[^a-z0-9])x86(?:[^a-z0-9]|$)").containsMatchIn(normalized) -> "x86"
            else -> ""
        }
    }

    private fun selectApk(assets: List<MeloXReleaseAsset>, supportedAbis: List<String>): MeloXReleaseAsset? {
        fun abi(asset: MeloXReleaseAsset) = asset.abi.trim().lowercase().ifBlank { apkAbi(asset.name) }
        supportedAbis.forEach { deviceAbi ->
            assets.firstOrNull { abi(it) == deviceAbi }?.let { return it }
        }
        // Old releases use an unqualified APK filename; keep it as a fallback,
        // but never substitute an explicitly incompatible split.
        return assets.firstOrNull { abi(it) in setOf("", "all", "universal") }
    }

    /**
     * Latest commit on the default branch, for development-build update checks.
     * The commit subject is the "what changed" note shown to the user; nothing is
     * downloaded or installed from here.
     */
    suspend fun latestDevCommit(): MeloXDevCommit = withContext(Dispatchers.IO) {
        val router = requireNotNull(routing) { "Context is required for update requests" }
        var lastError: Throwable? = null
        for (source in router.candidates()) {
            val request = Request.Builder()
                .url(router.routedUrl(source, GitHubBranchUrl))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MeloX-Android")
                .build()
            val result = runCatching {
                router.client(source).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("${source.label} HTTP ${response.code}")
                    val commit = JSONObject(response.body.string()).optJSONObject("commit")
                        ?: throw IOException("${source.label} 响应缺少 commit")
                    val sha = commit.optString("sha").takeIf(String::isNotBlank)
                        ?: throw IOException("${source.label} 响应缺少 commit sha")
                    val detail = commit.optJSONObject("commit")
                    MeloXDevCommit(
                        sha = sha,
                        message = detail?.optString("message").orEmpty().substringBefore('\n').trim(),
                        author = commit.optJSONObject("author")?.optString("login").orEmpty(),
                        committedAt = detail?.optJSONObject("author")?.optString("date").orEmpty(),
                    )
                }
            }
            result.getOrNull()?.let { return@withContext it }
            lastError = result.exceptionOrNull()
        }
        throw IOException("获取最新 commit 失败：${lastError?.message ?: "所有源均不可用"}")
    }

    private fun isSecurityTag(value: String): Boolean =
        value.trim().substringAfterLast('-', "").equals("security", ignoreCase = true)

    private fun versionParts(value: String): List<Int>? {
        val match = VERSION_PATTERN.matchEntire(value.trim()) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }

    private companion object {
        // Stable cache variant isolates this request from old entries with broken content encoding.
        const val CdnManifestUrl = "https://mdl-cdn.lladlam.top/app/update.json?format=identity"
        const val MaxMirrorManifestBytes = 128 * 1024
        val ManifestCacheControl = CacheControl.Builder().maxAge(60, TimeUnit.SECONDS).build()
        val RevisionSuffix = Regex("-v([1-9][0-9]*)(?:-security)?$", RegexOption.IGNORE_CASE)
        const val MirrorManifestUrl = "https://mdl.lladlam.top/app/update.json"
        const val GitHubReleasesUrl = "https://api.github.com/repos/MeloX-Third/MeloX-Android/releases?per_page=100"
        const val GitHubBranchUrl = "https://api.github.com/repos/MeloX-Third/MeloX-Android/branches/main"
        const val DevBuildPageUrl =
            "https://github.com/MeloX-Third/MeloX-Android/releases/download/dev-latest/MeloX-Android-debug.apk"
        const val ReleasePagePrefix = "https://github.com/MeloX-Third/MeloX-Android/releases/"
        const val ReleaseDownloadPrefix = "https://github.com/MeloX-Third/MeloX-Android/releases/download/"
        /** 允许的 APK 下载前缀：GitHub 本体 + 自家 R2 镜像（mdl / cdn）。 */
        val ApkUrlPrefixes = listOf(
            ReleaseDownloadPrefix,
            "https://mdl.lladlam.top/app/",
            "https://cdn.lladlam.top/app/",
        )
        val VERSION_PATTERN = Regex(
            pattern = "^(?:android-)?v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-[A-Za-z0-9][A-Za-z0-9.-]*)?$",
            option = RegexOption.IGNORE_CASE,
        )
    }
}
