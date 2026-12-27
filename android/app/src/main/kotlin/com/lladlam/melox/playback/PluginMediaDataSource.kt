package com.lladlam.melox.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.plugin.PluginHttpBroker
import com.lladlam.melox.core.plugin.PluginMusicProvider
import java.io.IOException

internal data class PluginMediaRequest(val provider: PluginMusicProvider, val registry: MusicProviderRegistry, val generation: Long,
    val credentialRequested: Boolean = false, val reResolve: (() -> DataSpec)? = null,
    val localTrackId: String? = null,
    val nativeSpotifyUri: Uri? = null,
    val remainsApproved: () -> Boolean = { true })

/** Host-only authorization for an existing native media transport. Not a plugin credential. */
internal class NativeMediaRequest(private val current: () -> Boolean) {
    fun verify() { if (!current()) throw IOException("Native media account changed or authorization expired") }
    fun <T> checked(action: () -> T): T {
        verify()
        return action().also { verify() }
    }
}

internal fun bypassResolvedMediaCache(customData: Any?): Boolean = customData is NativeMediaRequest || customData is PluginMediaRequest

/** Applies plugin network policy to actual Media3 socket opens, not just resolved URL strings. */
@androidx.annotation.OptIn(UnstableApi::class)
class PluginMediaDataSource(private val fallback: DataSource.Factory) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null
    private var broker: PluginHttpBroker? = null
    private var policy: PluginMediaRequest? = null
    private var transferred = 0L
    private var retrying = false

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener); delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        check(delegate == null)
        policy = dataSpec.customData as? PluginMediaRequest
        val request = policy
        try {
        val source = if (request != null) {
            checkEnabled(request)
            val localId = request.localTrackId
            if (request.nativeSpotifyUri != null) {
                if (request.provider.sourceId != com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.binding.source ||
                    request.nativeSpotifyUri.scheme != "file" || request.nativeSpotifyUri != dataSpec.uri || request.credentialRequested)
                    throw IOException("Spotify media file no longer authorized")
                fallback.createDataSource()
            } else if (localId != null) {
                if (request.provider.localPlayback(localId) != dataSpec.uri) throw IOException("Local track no longer available")
                fallback.createDataSource()
            } else {
                val secure = request.provider.mediaBroker(com.lladlam.melox.core.plugin.PluginBrokerUse.Playback, stillCurrent = request.remainsApproved)
                broker = secure
                secure.authorizeMediaUrl(dataSpec.uri.toString())
                OkHttpDataSource.Factory(secure.mediaClient(request.credentialRequested)).createDataSource()
            }
        } else fallback.createDataSource()
        delegate = source
        listeners.forEach(source::addTransferListener)
            val size = source.open(dataSpec)
            request?.let(::checkEnabled)
            if (request != null && size > MAX_MEDIA_BYTES) throw IOException("Plugin media exceeds quota")
            return size
        } catch (error: Throwable) {
            close()
            // Only playback opens are retried, once; never replay account/library writes.
            if (!retrying && request?.reResolve != null && error is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                error.responseCode in setOf(401, 403, 410)) {
                checkEnabled(request)
                retrying = true
                try {
                    if (request.credentialRequested && error.responseCode in setOf(401, 403)) request.provider.requestAuthorizationRefresh()
                    return open(request.reResolve.invoke())
                } finally { retrying = false }
            }
            throw error
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        policy?.let(::checkEnabled)
        val count = (delegate ?: error("data source not opened")).read(buffer, offset, length)
        policy?.let(::checkEnabled)
        if (count > 0 && policy != null) {
            transferred += count
            if (transferred > MAX_MEDIA_BYTES) throw IOException("Plugin media exceeds quota")
        }
        return count
    }

    override fun getUri(): Uri? = delegate?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders.orEmpty()
    override fun close() {
        try { delegate?.close() } finally {
            delegate = null; broker?.close(); broker = null; policy = null; transferred = 0
        }
    }

    private fun checkEnabled(request: PluginMediaRequest) {
        if (!request.remainsApproved() || request.registry.generation != request.generation ||
            request.registry[request.provider.sourceId] !== request.provider)
            throw IOException("Plugin media source changed or disabled")
    }

    private companion object { const val MAX_MEDIA_BYTES = 512L * 1024 * 1024 }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun bypassMediaCache(uri: Uri): Boolean {
    if (NeteasePlaybackResolver.isSongUri(uri)) return NeteasePlaybackResolver.usesReviewedPlayback()
    if (uri.scheme != "melox" || uri.host != "track") return false
    val id = uri.pathSegments.firstOrNull()?.let(com.lladlam.melox.core.music.model.SourceId::parse) ?: return false
    return id.builtIn == null || ProviderPlaybackRuntime.legacyPlugin(id) != null
}

/** Resolve once before selecting the cache. Account-scoped media must always traverse its guard. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PluginCacheRoutingDataSource(
    private val routes: ResolvedMediaSources,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null
    private var native: NativeMediaRequest? = null
    override fun addTransferListener(transferListener: TransferListener) { listeners.add(transferListener) }
    override fun open(dataSpec: DataSpec): Long {
        check(delegate == null)
        val resolved = routes.resolver.resolveDataSpec(dataSpec)
        native = resolved.customData as? NativeMediaRequest
        val guarded = bypassResolvedMediaCache(resolved.customData) || bypassMediaCache(dataSpec.uri)
        return try {
            native?.verify()
            val source = routes.createRoute(guarded)
            delegate = source
            listeners.forEach(source::addTransferListener)
            source.open(resolved).also { native?.verify() }
        } catch (error: Throwable) { close(); throw error }
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val source = delegate ?: error("data source not opened")
        return native?.checked { source.read(buffer, offset, length) } ?: source.read(buffer, offset, length)
    }
    override fun getUri(): Uri? = delegate?.uri?.let(routes.resolver::resolveReportedUri)
    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders.orEmpty()
    override fun close() { try { delegate?.close() } finally { delegate = null; native = null } }
}
