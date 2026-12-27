package com.lladlam.melox.core.network

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Marks an artwork request from a non-player surface. Local images and plugin URLs stay intact. */
internal fun thumbnailArtwork(model: Any?): Any? = when (model) {
    is String -> if (model.startsWith("https://") || model.startsWith("http://")) ThumbnailArtwork(model) else model
    else -> model
}

private data class ThumbnailArtwork(val url: String)
internal data class KuwoFullCover(val url: String)
private data class OriginalArtwork(val url: String)

/** Full cover surfaces opt out; ordinary URL requests default to CDN thumbnails. */
internal fun originalArtwork(model: Any?): Any? =
    if (model is String && (model.startsWith("https://") || model.startsWith("http://"))) {
        OriginalArtwork(model)
    } else model

internal fun originalCoverUrl(source: String): String {
    val url = source.toHttpUrlOrNull() ?: return source
    if (!url.host.endsWith(".music.126.net") || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.queryParameterNames.any { it.lowercase() in SignedParameters } ||
        !NeteaseSize.matches(url.queryParameter("param").orEmpty())
    ) return source
    return url.newBuilder().removeAllQueryParameters("param").build().toString()
}

internal object MeloXArtworkThumbnailInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val source = when (val data = chain.request.data) {
            is OriginalArtwork -> return chain.withRequest(
                chain.request.newBuilder().data(
                    if (data.url.toHttpUrlOrNull()?.host?.matches(KuwoHost) == true) KuwoFullCover(data.url)
                    else originalCoverUrl(data.url),
                ).build(),
            ).proceed()
            is ThumbnailArtwork -> data.url
            is String -> if (data.startsWith("https://") || data.startsWith("http://")) data else return chain.proceed()
            else -> return chain.proceed()
        }
        val width = (chain.size.width as? Dimension.Pixels)?.px ?: 0
        val height = (chain.size.height as? Dimension.Pixels)?.px ?: 0
        val originalRequest = if (chain.request.data is String) chain.request else chain.request.newBuilder().data(source).build()
        val original = chain.withRequest(originalRequest)
        val thumbnail = thumbnailUrl(source, maxOf(width, height)) ?: return original.proceed()
        val result = chain.withRequest(originalRequest.newBuilder().data(thumbnail).build()).proceed()
        return if (result is ErrorResult) original.proceed() else result
    }
}

internal fun thumbnailUrl(original: String, requestedPx: Int): String? {
    val url = original.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (url.queryParameterNames.any { it.lowercase() in SignedParameters }) return null
    val size = when (requestedPx) {
        in 1..160 -> 160
        in 161..320 -> 320
        else -> 480
    }
    val builder = url.newBuilder()
    val path = url.encodedPath
    val host = url.host
    when {
        host.endsWith(".music.126.net") -> {
            val existing = url.queryParameter("param")?.let { NeteaseSize.matchEntire(it) }
            if (url.queryParameter("param") != null &&
                (existing == null || existing.groupValues[1].toInt() <= size || existing.groupValues[2].toInt() <= size)
            ) return null
            builder.setQueryParameter("param", "${size}y$size")
        }
        host in QQHosts && path.startsWith("/music/photo_new/") -> {
            val target = if (requestedPx in 1..150) 150 else 300
            val match = QQSize.find(path) ?: return null
            if (match.groupValues[1].toInt() <= target) return null
            builder.encodedPath(path.replaceRange(match.range, "R${target}x$target"))
        }
        host.endsWith(".mzstatic.com") -> {
            val match = AppleSize.find(path) ?: return null
            if (minOf(match.groupValues[1].toInt(), match.groupValues[2].toInt()) <= size) return null
            builder.encodedPath(path.replaceRange(match.range, "/${size}x${size}bb."))
        }
        host == "imge.kugou.com" && path.startsWith("/stdmusic/") -> {
            val target = if (requestedPx in 1..150) 150 else 400
            val match = KugouSize.find(path) ?: return null
            if (match.groupValues[1].toInt() <= target) return null
            builder.encodedPath(path.replaceRange(match.range, "/stdmusic/$target/"))
        }
        KuwoHost.matches(host) -> {
            val target = if (requestedPx in 1..120) 120 else 300
            val match = KuwoSize.find(path) ?: return null
            if (match.groupValues[1].toInt() <= target) return null
            builder.encodedPath(path.replaceRange(match.range, "/star/albumcover/$target/"))
        }
        host == "lh3.googleusercontent.com" -> {
            val match = YouTubeSize.find(path) ?: return null
            val width = match.groupValues[1].toInt()
            val height = match.groupValues[2].toInt()
            if (maxOf(width, height) <= size) return null
            val scale = size.toDouble() / maxOf(width, height)
            val newWidth = (width * scale).toInt().coerceAtLeast(1)
            val newHeight = (height * scale).toInt().coerceAtLeast(1)
            builder.encodedPath(path.replaceRange(match.range, "=w$newWidth-h$newHeight"))
        }
        BilibiliHost.matches(host) && path.startsWith("/bfs/") && BilibiliImage.containsMatchIn(path) ->
            builder.encodedPath("$path@${size}w.webp")
        else -> return null
    }
    return builder.build().toString()
}

private val SignedParameters = setOf("auth_key", "signature", "sign", "token", "expires", "x-amz-signature", "x-oss-signature", "x-goog-signature", "authkey", "sig")
private val NeteaseSize = Regex("""(\d{1,5})y(\d{1,5})""")
private val QQHosts = setOf("y.qq.com", "y.gtimg.cn")
private val QQSize = Regex("""R(\d{2,4})x\d{2,4}(?=M)""")
private val AppleSize = Regex("""/(\d{2,5})x(\d{2,5})bb\.(?=[a-z]+$)""")
private val KugouSize = Regex("""^/stdmusic/(\d{2,4})/""")
private val KuwoHost = Regex("""img\d*\.kuwo\.cn""")
private val KuwoSize = Regex("""^/star/albumcover/(\d{2,4})/""")
private val YouTubeSize = Regex("""=w(\d{2,5})-h(\d{2,5})(?=-|$)""")
private val BilibiliHost = Regex("""i\d+\.hdslb\.com""")
private val BilibiliImage = Regex("""/[^/@]+\.(?:jpe?g|png|webp)$""", RegexOption.IGNORE_CASE)
