package com.lladlam.melox.playback


import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.lladlam.melox.core.audio.MeloXPlaybackUnavailableException
import com.lladlam.melox.core.audio.MusicQualityRuntime
import com.lladlam.melox.core.audio.NeteasePlaybackUnavailableException
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.provider.bilibili.BilibiliProvider
import com.lladlam.melox.core.music.provider.lanMediaReadGuard
import com.lladlam.melox.core.music.provider.LinkedLanPlaybackAdapter
import com.lladlam.melox.core.music.provider.legacyProviderCatalog
import android.content.Context
import com.lladlam.melox.core.music.provider.PlaybackSessionMode
import kotlinx.coroutines.CancellationException
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.PlaybackCapability
import java.io.IOException
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Hard bound for a single provider resolution attempt. */
private const val PROVIDER_RESOLVE_TIMEOUT_MS = 20_000L

/**
 * Adds provider-aware `melox://track/...` URIs while delegating every legacy
 * `melox://song/<Long>` URI to the untouched NetEase resolver.
 */
@OptIn(UnstableApi::class)
class ProviderPlaybackResolver(
    private val neteaseResolver: NeteasePlaybackResolver,
    private val providers: MusicProviderRegistry,
    private val localSourceProvider: (MusicResourceId) -> Uri? = { null },
    private val authKeyProvider: (MusicSource) -> String = { "" },
    private val providerPlaybackEnabled: (MusicSource) -> Boolean = { true },
    private val lxUserPlayback: LxUserPlaybackResolver? = null,
    private val pyncmdPlayback: PyncmdPlaybackResolver? = null,
    private val thirdPartySourcesEnabled: () -> Boolean = { true },
    /** 本地 fork 的「第三方只用于会员/版权兜底」开关（前置 LX 替换层据此跳过）。 */
    private val thirdPartyOnlyForMembership: () -> Boolean = { false },
    private val crossProviderFallback: CrossProviderPlaybackFallbackResolver? = null,
    private val thirdPartyResolver: ThirdPartyPlaybackResolver? = null,
    /**
     * 只能拿到试听片段时的提示回调（由播放服务弹 toast）。
     * 开了「从其他平台获取不可用资源」会先尝试换成完整音频，只有换不到时才回调。
     */
    private val previewOnlyNotice: ((MusicTrack) -> Unit)? = null,
) : ResolvingDataSource.Resolver {
    private val thirdPartyCoordinator = ThirdPartyFallbackCoordinator(
        lxUserPlayback = lxUserPlayback,
        pyncmdPlayback = pyncmdPlayback,
        logTag = TAG,
    )

    private data class ResolveKey(
        val requestUri: String,
        val authKey: String,
        val quality: AudioQualityTier,
        val fallbackIdentity: String,
    )
    private data class ResolvedRequest(
        val uri: Uri,
        val headers: Map<String, String>,
        val expiresAtEpochMs: Long? = null,
        /**
         * 第三方通道胜出时的原始请求。
         *
         * 直链失效（B 站 CDN 几分钟就 403 / 响应体被截断）时需要拿它去作废**通道层**的
         * 缓存，否则重解析会立刻从 `BilibiliPlaybackResolver.resolved` 拿回同一条死链。
         */
        val fallbackRequest: CrossProviderFallbackRequest? = null,
        val actual: AudioQualityTier? = null,
        val bitrate: Int? = null,
        val format: String? = null,
        val nativeMediaCurrent: (() -> Boolean)? = null,
    )

    private val resolvedUris = PlaybackResolutionCache<ResolveKey, ResolvedRequest>(
        capacity = MAX_RESOLVED_URIS,
        expired = { it.expiresAtEpochMs?.let { expires -> System.currentTimeMillis() >= expires } == true || it.nativeMediaCurrent?.invoke() == false },
        waitTimeoutMs = PROVIDER_RESOLVE_TIMEOUT_MS,
    )

    private val fallbackChain = PlaybackFallbackChain(crossProviderFallback, thirdPartyResolver)

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec = resolveDataSpec(dataSpec, MediaReadPurpose.Playback)

    internal fun resolveDataSpec(dataSpec: DataSpec, purpose: MediaReadPurpose): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != MeloXScheme) return dataSpec
        if (uri.host == LegacySongHost) return neteaseResolver.resolveDataSpec(dataSpec, purpose)
        if (uri.host != ProviderTrackHost) return dataSpec
        val dynamicSource = uri.pathSegments.firstOrNull()?.let(SourceId::parse)?.takeIf { it.builtIn == null }
        if (dynamicSource != null) return resolveDynamicRequest(dataSpec, dynamicSource, purpose)
        val legacy = parseSource(uri)
        val replacement = legacy?.let { ProviderPlaybackRuntime.legacyPlugin(SourceId.fromBuiltIn(it)) }
        if (legacy != null && replacement != null && providerPlaybackEnabled(legacy)) {
            val resource = uri.pathSegments.getOrNull(1)?.let(Uri::decode)
                ?.takeIf { LegacyPluginPlayback.forLegacy(legacy)?.accepts(it) == true }
            if (resource != null) {
                val id = MusicResourceId(legacy, resource)
                val lan = legacyProviderCatalog.linkedLanPlayback(legacy)
                val sessionMode = legacyProviderCatalog.playbackSessionMode(legacy)
                if (lan != null) {
                    resolveLinkedLanRequest(lan, dataSpec, id, replacement, purpose)?.let { return it }
                } else if (sessionMode != null) {
                    resolveSessionRequest(sessionMode, dataSpec, id, replacement, purpose)?.let { return it }
                } else when (legacy) {
                    MusicSource.QQMusic, MusicSource.Kuwo, MusicSource.Kugou, MusicSource.KugouLite, MusicSource.Netease -> {
                        localSourceProvider(id)?.let { return dataSpec.buildUpon().setUri(it).setKey(it.toString()).build() }
                        val track = MusicTrack(id, uri.getQueryParameter(TrackTitleQuery).orEmpty(), emptyList(),
                            durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull(), providerMetadata = providerMetadata(uri, id))
                        val requested = currentQuality(uri, purpose)
                        resolveReviewedMedia(dataSpec, track, requested, purpose) { result ->
                            ProviderPlaybackQualityRuntime.recordActual(id, requested, result.actualQuality, result.bitrate, result.format)
                        }?.let { return it }
                    }
                    MusicSource.Bilibili -> resolveBilibiliRequest(dataSpec, id, purpose)?.let { return it }
                    else -> return resolveDynamicRequest(dataSpec, replacement, purpose, legacyDownload = id)
                }
            }
        }
        val resolved = resolveProviderRequest(uri, purpose)
        return dataSpec.buildUpon()
            .setUri(resolved.uri)
            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + resolved.headers)
            // Provider CDN URLs are short-lived. Do not reuse bytes cached for an earlier resolution.
            // Some providers negotiate variants via headers on the same URL.
            .setKey(if (purpose == MediaReadPurpose.Analysis) "analysis:standard:${resolved.uri}" else resolved.uri.toString())
            // ⚠ 内置 provider 解析出的 CDN 直链不带任何 plugin 媒体授权上下文。若保留上游
            //   dataSpec 里的 `PluginMediaRequest`，`PluginMediaDataSource` 会误判为 plugin
            //   媒体而走 `mediaClient(credentialRequested=true)`，给 CDN 加上认证/Cookie 头
            //   → douyinvod 直接回 403（真机实测：裸 OkHttp 请求同一 URL 是 206）。
            //   清除后走普通 `fallback` DataSource，与 curl 行为一致。
            .setCustomData(resolved.nativeMediaCurrent?.let(::NativeMediaRequest))
            .build()
    }

    internal fun resolveReviewedMedia(dataSpec: DataSpec, track: MusicTrack, requested: AudioQualityTier,
        purpose: MediaReadPurpose, modeCurrent: () -> Boolean = { true }, publish: (PlaybackResolution.Playable) -> Unit): DataSpec? {
        val app = ProviderPlaybackRuntime.appContext ?: return null
        val route = LegacyPluginPlayback.forLegacy(track.id.sourceId.builtIn) ?: return null
        val generation = providers.generation
        val selected = runBlocking(Dispatchers.IO) {
            kotlinx.coroutines.withTimeoutOrNull(PROVIDER_RESOLVE_TIMEOUT_MS) {
                com.lladlam.melox.core.download.ReviewedMediaRoutes.resolve(app, track, requested, route)
            }
        }
        if (!modeCurrent()) throw IOException("音源或账号已更换，请重新播放")
        if (selected == null) return null
        if (!modeCurrent() || !selected.current() || providers.generation != generation || providers[route.source] !== selected.provider)
            throw IOException("音源或账号已更换，请重新播放")
        val audio = selected.resolution
        if (purpose.publishesQuality) publish(audio)
        return dataSpec.buildUpon().setUri(audio.url).setHttpRequestHeaders(audio.requestHeaders)
            .setCustomData(PluginMediaRequest(selected.provider, providers, generation, remainsApproved = { modeCurrent() && selected.current() },
                reResolve = when {
                    audio.nativeMediaCurrent == null -> ({ NativeMediaRequest(modeCurrent).checked { resolveDataSpec(dataSpec, purpose) } })
                    (route.legacy == MusicSource.Bilibili || route.legacy == MusicSource.Netease) -> ({ NativeMediaRequest { modeCurrent() && selected.current() }.checked { resolveDataSpec(dataSpec, purpose) } })
                    else -> null
                }))
            .setKey("plugin:${route.source.value}:$generation:${requested.name}:${audio.url}").build()
    }

    private fun resolveLinkedLanRequest(adapter: LinkedLanPlaybackAdapter, dataSpec: DataSpec,
        id: MusicResourceId, expected: SourceId, purpose: MediaReadPurpose): DataSpec? {
        localSourceProvider(id)?.let { return dataSpec.buildUpon().setUri(it).setKey(it.toString()).build() }
        val context = ProviderPlaybackRuntime.appContext ?: return null
        val uri = dataSpec.uri
        val track = MusicTrack(id, uri.getQueryParameter(TrackTitleQuery).orEmpty(), emptyList(),
            durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull())
        val selected = runBlocking(Dispatchers.IO) {
            kotlinx.coroutines.withTimeoutOrNull(PROVIDER_RESOLVE_TIMEOUT_MS) {
                adapter.bind(context, track, currentQuality(uri, purpose), expected, providers)
            }
        } ?: return null
        val plugin = selected.plugin
        val result = selected.resolution
        val current = lanMediaReadGuard(plugin, selected.generation, { providers.generation }, { providers[expected] }) {
            plugin.sourceId == expected && selected.current()
        }
        if (!plugin.manifest.usesLan || result.credentialReference != "active" || !current()) return null
        return dataSpec.buildUpon().setUri(result.url).setHttpRequestHeaders(result.requestHeaders)
            .setCustomData(PluginMediaRequest(plugin, providers, selected.generation,
                credentialRequested = true, remainsApproved = current))
            .setKey("plugin:${plugin.sourceId.value}:${selected.generation}:${result.url}").build()
    }

    private fun resolveBilibiliRequest(dataSpec: DataSpec, id: MusicResourceId, purpose: MediaReadPurpose): DataSpec? {
        localSourceProvider(id)?.let { return dataSpec.buildUpon().setUri(it).setKey(it.toString()).build() }
        val context = ProviderPlaybackRuntime.appContext ?: return null
        val (bvid, cid) = BilibiliProvider.parseIdentity(id.value) ?: return null
        val requested = currentQuality(dataSpec.uri, purpose)
        val legacyTrack = MusicTrack(id, dataSpec.uri.getQueryParameter(TrackTitleQuery).orEmpty(), emptyList(),
            durationMs = dataSpec.uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull(),
            providerMetadata = ProviderTrackMetadata.Bilibili(bvid, cid))
        return resolveReviewedMedia(dataSpec, legacyTrack, requested, purpose) { result ->
            ProviderPlaybackQualityRuntime.recordActual(id, requested, result.actualQuality, result.bitrate, result.format)
        }
    }

    private fun resolveSessionRequest(modeProvider: (Context) -> PlaybackSessionMode, dataSpec: DataSpec, id: MusicResourceId, source: SourceId, purpose: MediaReadPurpose): DataSpec? {
        localSourceProvider(id)?.let { return dataSpec.buildUpon().setUri(it).setKey(it.toString()).build() }
        val context = ProviderPlaybackRuntime.appContext ?: return null
        val mode = modeProvider(context)
        if (mode is PlaybackSessionMode.Reviewed) {
            if (!mode.current()) throw IOException("音源或账号已更换，请重新播放")
            val uri = dataSpec.uri
            val quality = currentQuality(uri, purpose)
            val track = MusicTrack(id, uri.getQueryParameter(TrackTitleQuery).orEmpty(), emptyList(),
                durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull())
            return resolveReviewedMedia(dataSpec, track, quality, purpose, mode.current) { audio ->
                ProviderPlaybackQualityRuntime.recordActual(id, quality, audio.actualQuality, audio.bitrate, audio.format)
            }
        }
        if (mode !is PlaybackSessionMode.Guest) return null
        val binding = LegacyPluginPlayback.forLegacy(id.sourceId.builtIn) ?: return null
        val plugin = providers[source] as? PluginMusicProvider ?: return null
        val generation = providers.generation
        fun stillCurrent() = binding.source == source && binding.approved(plugin.archiveDigest) && providers.generation == generation &&
            providers[source] === plugin && mode.current()
        if (!plugin.supports(MusicCapability.Playback) || !stillCurrent()) return null
        val uri = dataSpec.uri
        val track = MusicTrack(MusicResourceId(source, id.value), uri.getQueryParameter(TrackTitleQuery).orEmpty(),
            emptyList(), durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull())
        val quality = currentQuality(uri, purpose)
        val result = try {
            runBlocking(Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(PROVIDER_RESOLVE_TIMEOUT_MS) {
                    plugin.resolvePlayback(track, quality, ::stillCurrent)
                }
            } as? PlaybackResolution.Playable
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return null
        if (!stillCurrent() || result.credentialReference != null ||
            result.expiresAtEpochMs?.let { it <= System.currentTimeMillis() } == true) return null
        if (purpose.publishesQuality) ProviderPlaybackQualityRuntime.recordActual(id, quality, result.actualQuality, result.bitrate, result.format)
        val headers = result.requestHeaders + ("User-Agent" to mode.userAgent)
        return dataSpec.buildUpon().setUri(result.url).setHttpRequestHeaders(headers)
            .setCustomData(PluginMediaRequest(plugin, providers, generation, remainsApproved = ::stillCurrent,
                reResolve = { NativeMediaRequest(::stillCurrent).checked { resolveDataSpec(dataSpec, purpose) } }))
            .setKey("plugin:${source.value}:$generation:${result.url}").build()
    }

    private fun resolveDynamicRequest(dataSpec: DataSpec, source: SourceId, purpose: MediaReadPurpose, expected: PluginMusicProvider? = null,
        legacyDownload: MusicResourceId? = null): DataSpec {
        val uri = dataSpec.uri
        val value = legacyDownload?.value ?: uri.pathSegments.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: throw IOException("Invalid plugin resource ID")
        // A downloaded plugin track has to play from the local file, exactly
        // like the built-in sources do. The local copy wins and the plugin is
        // only asked when there is no local file (otherwise the download is
        // useless and offline playback of a plugin track fails).
        if (expected == null) {
            (legacyDownload?.let(localSourceProvider) ?: localSourceProvider(MusicResourceId(source, value)))?.let { local ->
                return dataSpec.buildUpon().setUri(local).setKey(local.toString()).build()
            }
        }
        if (providers[source] == null) providers.awaitPluginRestore()
        val generation = providers.generation
        val provider = providers[source] as? PluginMusicProvider
            ?: throw IOException("Music source ${source.value} is missing or disabled")
        if (expected != null && provider !== expected) throw IOException("Plugin account or package changed before retry")
        if (!provider.supports(com.lladlam.melox.core.music.provider.MusicCapability.Playback))
            throw IOException("Plugin does not support playback")
        val restored = uri.getQueryParameter("standardTrack")?.let { raw ->
            runCatching {
                com.lladlam.melox.core.plugin.PluginJson.check(raw)
                com.lladlam.melox.core.music.model.MeloXTrackJson.decode(org.json.JSONObject(raw))
            }.getOrNull()?.takeIf { it.id == MusicResourceId(source, value) }
        }
        val track = restored ?: MusicTrack(MusicResourceId(source, value), uri.getQueryParameter(TrackTitleQuery).orEmpty(),
            uri.getQueryParameter(TrackArtistsQuery).orEmpty().split('\u001f').filter { it.isNotBlank() }
                .map { com.lladlam.melox.core.music.model.MusicArtistRef(name = it) },
            durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull())
        val requested = currentQuality(uri, purpose)
        val resolution = runBlocking(Dispatchers.IO) {
            kotlinx.coroutines.withTimeout(PROVIDER_RESOLVE_TIMEOUT_MS) {
                provider.resolvePlayback(track, requested)
            }
        }
        if (providers.generation != generation || providers[source] !== provider ||
            (legacyDownload != null && ProviderPlaybackRuntime.legacyPlugin(legacyDownload.sourceId) != source)) {
            throw IOException("Plugin changed during resolution")
        }
        val (url, headers) = when (resolution) {
            is PlaybackResolution.Playable -> resolution.url to resolution.requestHeaders
            is PlaybackResolution.Preview -> resolution.url to resolution.requestHeaders
            else -> throw IOException("Plugin audio unavailable: ${resolution.javaClass.simpleName}")
        }
        val playable = resolution as? PlaybackResolution.Playable
        val nativeCurrent = playable?.nativeMediaCurrent ?: (resolution as? PlaybackResolution.Preview)?.nativeMediaCurrent
        if (nativeCurrent?.invoke() == false) throw IOException("Plugin media authorization changed")
        val spotifyUri = if (playable?.nativeSpotifyFile != null) {
            val file = com.lladlam.melox.core.plugin.ReviewedSpotifyMedia.authorizedFile(source, requireNotNull(playable))
                ?: throw IOException("Spotify media file no longer authorized")
            Uri.fromFile(file)
        } else null
        if (purpose.publishesQuality) ProviderPlaybackQualityRuntime.recordActual(legacyDownload ?: track.id, requested,
            playable?.actualQuality, playable?.bitrate, playable?.format)
        return dataSpec.buildUpon().setUri(url).setHttpRequestHeaders(headers)
            .setCustomData(PluginMediaRequest(provider, providers, generation, (resolution as? PlaybackResolution.Playable)?.credentialReference == "active",
                reResolve = when {
                    nativeCurrent == null -> ({ resolveDynamicRequest(dataSpec, source, purpose, provider, legacyDownload) })
                    source.value in setOf("plugin:org.melox.bilibili", "plugin:org.melox.netease") -> ({
                        NativeMediaRequest(requireNotNull(nativeCurrent)).checked { resolveDynamicRequest(dataSpec, source, purpose, provider, legacyDownload) }
                    })
                    else -> null
                },
                localTrackId = value.takeIf { url.startsWith("content://") },
                nativeSpotifyUri = spotifyUri,
                remainsApproved = { nativeCurrent?.invoke() != false &&
                    (legacyDownload == null || ProviderPlaybackRuntime.legacyPlugin(legacyDownload.sourceId) == source) }))
            .setKey("plugin:${source.value}:$generation:$url").build()
    }

    override fun resolveReportedUri(uri: Uri): Uri {
        if (uri.scheme != MeloXScheme) return uri
        if (uri.host == LegacySongHost) return neteaseResolver.resolveReportedUri(uri)
        if (uri.host != ProviderTrackHost) return uri
        val source = parseSource(uri) ?: return uri
        val resourceValue = uri.pathSegments.getOrNull(1)?.let(Uri::decode)?.takeIf(String::isNotBlank)
        if (resourceValue != null) {
            localSourceProvider(MusicResourceId(source, resourceValue))?.let { return it }
        }
        if (ProviderPlaybackRuntime.legacyPlugin(SourceId.fromBuiltIn(source)) != null) return uri
        val quality = currentQuality(uri)
        return resolvedUris.cached(ResolveKey(uri.toString(), authKeyProvider(source), quality, fallbackIdentity()))?.uri ?: uri
    }

    internal fun prefetch(uri: Uri) {
        val source = uri.pathSegments.firstOrNull()?.let(SourceId::parse) ?: return
        if (source.builtIn == null || ProviderPlaybackRuntime.legacyPlugin(source) != null) return
        if (isProviderTrackUri(uri)) resolveProviderRequest(uri)
    }

    /**
     * 作废「某条已解析直链」的缓存，并连带作废产出它的第三方通道缓存。
     *
     * ⚠ 为什么必须要有这一步（2026-10-24 真机复现）：第三方（B 站）直链带时效。
     * 播放中把进度条拖到缓冲外时 ExoPlayer 会丢弃媒体周期、重开 DataSource，
     * `resolveDataSpec` 于是又跑一遍 —— 而 LRU 里躺着的还是那条**已经死掉**的直链
     * （TTL 3 分钟），取流在 `DefaultExtractorInput` 读到 EOFException。
     * ExoPlayer 默认把它当可重试错误连试 3 次，可每次拿回的都是同一条死链 ⇒ 三次全灭 ⇒
     * `onPlayerError` ⇒ 用户看到的就是「一拖进度条就跳无音源 / 卡住不动」。
     * 所以取流一失败就要把这条直链、以及 B 站 / pyncmd 通道层的解析结果与失败冷却
     * 一起作废，让下一次重试真的重新解析出一条新链。
     */
    internal fun invalidateResolvedUrl(url: String) {
        val removed = resolvedUris.invalidateValues { it.uri.toString() == url }.firstOrNull() ?: return
        onInvalidated(removed, "url")
    }

    /** 按音轨 URI（`melox://track/...`）作废解析结果，供播放器原地重开前调用。 */
    internal fun invalidateTrack(uri: Uri) {
        val source = parseSource(uri) ?: return
        val key = ResolveKey(uri.toString(), authKeyProvider(source), currentQuality(uri), fallbackIdentity())
        val removed = resolvedUris.invalidate { it == key }.firstOrNull() ?: return
        onInvalidated(removed, "track")
    }

    private fun onInvalidated(removed: ResolvedRequest, via: String) {
        Log.i(
            TAG,
            "Invalidate stale link via=$via thirdParty=${removed.fallbackRequest != null} " +
                "url=${removed.uri.toString().take(72)}",
        )
        // 通道层缓存也要清：B 站 resolved 有 3 分钟 TTL、pyncmd 干脆没有 TTL，
        // 留着的话重解析会原样交回同一条死链。
        removed.fallbackRequest?.let { thirdPartyCoordinator.invalidate(it) }
    }

    /** 作废指定多平台曲目的已缓存直链，供播放中途断流或链接过期自愈重连使用。 */
    internal fun invalidate(uri: Uri?) {
        uri ?: return
        if (!isProviderTrackUri(uri)) return
        val target = uri.toString().substringBefore('?').substringBefore('#')
        resolvedUris.invalidate { key ->
            key.requestUri.substringBefore('?').substringBefore('#') == target
        }
        Log.i(TAG, "Invalidated cached provider URL for ${uri.path}")
    }

    private fun resolveProviderRequest(uri: Uri, purpose: MediaReadPurpose = MediaReadPurpose.Prefetch): ResolvedRequest {
        val source = parseSource(uri)
            ?: throw IOException("Invalid MeloX provider source: $uri")
        val resourceValue = uri.pathSegments.getOrNull(1)
            ?.let(Uri::decode)
            ?.takeIf(String::isNotBlank)
            ?: throw IOException("Invalid MeloX provider track ID: $uri")
        val id = MusicResourceId(source, resourceValue)
        // 本地绑定/已下载文件拥有最高优先级，绕过在线 URL 缓存，绑定与解绑均即时生效。
        localSourceProvider(id)?.let { local ->
            if (purpose.publishesQuality) ProviderPlaybackQualityRuntime.clear(id)
            return ResolvedRequest(local, emptyMap())
        }
        if (!providerPlaybackEnabled(source)) {
            throw IOException("${source.displayName} 播放接口已由远程兼容性配置临时关闭")
        }
        val quality = currentQuality(uri, purpose)
        val key = ResolveKey(uri.toString(), authKeyProvider(source), quality, fallbackIdentity())
        val opened = resolvedUris.getOrResolve(key) resolve@{
            val track = MusicTrack(
                id = id,
                title = uri.getQueryParameter(TrackTitleQuery).orEmpty(),
                artists = uri.getQueryParameter(TrackArtistsQuery).orEmpty().split('\u001f')
                    .filter(String::isNotBlank)
                    .map { com.lladlam.melox.core.music.model.MusicArtistRef(name = it) },
                durationMs = uri.getQueryParameter(TrackDurationQuery)?.toLongOrNull(),
                providerMetadata = providerMetadata(uri, id),
            )
            Log.d(TAG, "resolve detail source=${source.storageValue} id=${resourceValue.take(8)} title=${track.title.take(40)} " +
                "artists=${track.artistText.take(60)} durationMs=${track.durationMs} metadata=${track.providerMetadata.javaClass.simpleName}")
            Log.i(TAG, "Resolve start purpose=$purpose source=${source.storageValue} quality=${quality.name} thirdParty=${thirdPartySourcesEnabled()}")

            // ── 前置「替换」：第三方脚本优先（0.6.0 语义）────────────────────────
            // `c8465c2`（merge 上游 0.6.5）删掉了这一层，导致第三方脚本永远跑不到
            // （上一轮只恢复了「官方失败后才兜底」）。0.5.2 / 0.6.0 的正确语义是：
            //   非 Jellyfin + 启用第三方 + 非「仅会员兜底」→ 先在**官方解析之前**让
            //   LX 脚本试一把，拿到直链就直接用（替换官方音源）；失败才回落官方。
            // ⚠ `membershipFallbackOnly` 置真时跳过前置层（保持"只有会员歌才用第三方"）；
            //   但兜底层（subscription/版权）不受它限制 —— 见下方 thirdPartyFallbackOrThrow。
            val allowExternalResolver = source != MusicSource.Jellyfin && source != MusicSource.Local
            val lx = if (allowExternalResolver && thirdPartySourcesEnabled() && !thirdPartyOnlyForMembership()) {
                runCatching { lxUserPlayback?.resolve(track, quality) }
                    .onFailure { error ->
                        Log.w(TAG, "LX stage failed source=${source.storageValue} detail=${error.message.orEmpty()}")
                    }
                    .getOrNull()
            } else null
            if (lx != null) {
                Log.i(TAG, "Resolve success source=${source.storageValue} stage=lx script=${lx.sourceId}")
                val result = ResolvedRequest(Uri.parse(lx.url), lx.requestHeaders, actual = lx.actualQuality)
                return@resolve result
            }

            val provider = providers.require(source)
            val playback = provider as? PlaybackCapability
                ?: throw IOException("${provider.displayName} 当前没有实现播放能力")
            // `builtInPlaybackResult` 会把「无音源」异常归一化成 `SubscriptionRequired`。
            // 这里把被归一化掉的那个原始异常留住，否则「无版权 / 只有试听」在 provider
            // 路径上会一律显示成「需要会员」。
            val officialCause = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
            /**
             * 若被归一化掉的是网易云「无音源」异常，就用它带的 detail 生成官方通道结果。
             *
             * 这样 provider 路径上的网易云曲目也能区分「无版权 / 只有试听 / 需要会员」，
             * 而不是一律显示 `SubscriptionRequired`。
             */
            fun neteaseOutcome(): PlaybackChannelOutcome? =
                (officialCause.get() as? NeteasePlaybackUnavailableException)
                    ?.let { NeteaseFailureMapper.toOutcome(it.detail) }
            val resolution = runBlocking(Dispatchers.IO) {
                kotlinx.coroutines.withTimeout(PROVIDER_RESOLVE_TIMEOUT_MS) {
                    builtInPlaybackResult(
                        fallbackEnabled = thirdPartySourcesEnabled(),
                        onCause = officialCause::set,
                    ) { playback.resolvePlayback(track, quality) }
                }
            }

            /**
             * 官方音源不可用时的统一兜底入口。
             *
             * 2026-10-19：`c8465c2`（merge 上游 0.6.5 / fork public upload）曾把这里的
             * `lxUserPlayback` 接线删掉，第三方脚本不再参与播放（官方失败直接抛异常）。
             * 现在按 0.5.2 恢复：官方失败（会员 / 版权 / 地区 / 拿不到链接）时先让本地导入的
             * LX 音乐源脚本试一把，拿到直链就用；全失败才抛不可播放异常。
             *
             * ⚠ `disabled` 语义：官方失败且**不启用**第三方 / 没有脚本时，直接抛原始
             *   `MeloXPlaybackUnavailableException`（保持「无音源」跳过语义不变）。
             *
             * 2026-10-25（merge 上游 0.7.0）之后的实际顺序：
             *  1. 本地第三方裁决层（[ThirdPartyFallbackCoordinator]：B 站 / pyncmd / LX 脚本，
             *     由 [ThirdPartyArbiter] 按「准确性 > 音质 > 通道可靠度」裁决）；
             *  2. 上游统一兜底链 [PlaybackFallbackChain]：跨平台官方严格全曲匹配
             *     → 已配置的第三方解析器（CHKSZ / LX）。
             *  跨平台阶段只在用户打开「从其他平台获取不可用资源」时跑；最后一层只在配置了
             *  第三方源且授权开关打开时跑。本地裁决层仍然在前（2026-10-23 的优先级决定）。
             */
            fun fallbackOrThrow(
                track: MusicTrack,
                quality: AudioQualityTier,
                message: String,
                membershipFailure: Boolean,
                kind: PlaybackFailureKind = PlaybackFailureKind.NO_SOURCE,
                officialOutcome: PlaybackChannelOutcome? = null,
            ): ResolvedRequest {
                // 门控与 0.5.2 的 `resolveThirdParty` 一致：`thirdPartySourcesEnabled()` 开 +
                // 非 Jellyfin 即可试（会员/版权/地区都是「官方失败」场景，`membershipFallbackOnly`
                // 不额外排除它 —— 它会排除**正常歌**的前置尝试，而不是这里的兜底）。
                val allowExternal = source != MusicSource.Jellyfin && thirdPartySourcesEnabled()
                val thirdPartyAttempted = allowExternal &&
                    track.title.isNotBlank() && track.artistText.isNotBlank() &&
                    (lxUserPlayback != null || pyncmdPlayback != null)
                // 每条第三方通道这次的结论；失败时随异常一起给 UI。纯观测，不参与裁决。
                val thirdPartyOutcomes = mutableListOf<PlaybackChannelOutcome>()
                if (thirdPartyAttempted) {
                    // 2026-10-24：不再按固定 ladder 抢答。所有通道各自出候选，由
                    // ThirdPartyArbiter 按「准确性 > 音质 > 通道历史可靠度」裁决。
                    val request = CrossProviderFallbackRequest(
                        songId = 0L,
                        title = track.title,
                        artist = track.artistText,
                        durationMs = track.durationMs,
                        quality = quality,
                    )
                    thirdPartyCoordinator.resolve(
                        request,
                        onDiagnostics = { thirdPartyOutcomes += it },
                    )?.let { winner ->
                        return ResolvedRequest(
                            Uri.parse(winner.url),
                            winner.headers,
                            expiresAtEpochMs = System.currentTimeMillis() + THIRD_PARTY_URL_TTL_MS,
                            fallbackRequest = request,
                            bitrate = winner.bitrateKbps.takeIf { it in 1..2_000_000 }?.times(1000),
                        )
                    }
                }
                // 上游 0.7.0 的统一兜底链（跨平台官方严格匹配 → 已配置的第三方解析器
                // CHKSZ / LX）。放在本地裁决层之后：本地通道优先（2026-10-23 的优先级决定），
                // 上游新增的 CHKSZ 通道由这一层负责，仍然可达。
                // 跨平台严格匹配 / 已配置解析器这两级的结果也带上，失败时才能说出
                // 「不只是没会员，连跨平台兜底也没找到」。
                val fallbackOutcomes = mutableListOf<PlaybackChannelOutcome>()
                val fallback = runCatching {
                    fallbackChain.resolve(track, quality, membershipFailure) { diagnostics ->
                        fallbackOutcomes += diagnostics
                    }
                }.onFailure { Log.w(TAG, "Playback fallback failed", it) }
                    .getOrNull()
                if (fallback != null) {
                    return ResolvedRequest(
                        uri = Uri.parse(fallback.url),
                        actual = fallback.crossProvider?.actualQuality ?: fallback.thirdParty?.actualQuality,
                        headers = fallback.requestHeaders,
                        expiresAtEpochMs = fallback.expiresAtEpochMs,
                        nativeMediaCurrent = fallback.crossProvider?.nativeMediaCurrent,
                    )
                }
                // 官方音源不可用 + 第三方已启用却也没拿到链接 ⇒ 把这一事实带进异常链，
                // 让 `onPlayerError` / `describe()` 能在提示里告诉用户「不止没会员，第三方也试过」。
                // 类型换成 [PlaybackFailureException]（仍是 MeloXPlaybackUnavailableException
                // 子类），跳过 / 冷却语义不变，只是多带一份「每个平台各自为什么失败」。
                val channels = buildList {
                    add(
                        officialOutcome ?: PlaybackChannelOutcome(
                            sourceLabel = provider.displayName,
                            kind = kind,
                            detail = message,
                        ),
                    )
                    addAll(fallbackOutcomes)
                    addAll(thirdPartyOutcomes)
                    if (thirdPartyAttempted) {
                        add(
                            PlaybackChannelOutcome(
                                sourceLabel = "第三方替换",
                                kind = PlaybackFailureKind.THIRD_PARTY_EXHAUSTED,
                                detail = "已尝试，仍没有取得可播放链接",
                            ),
                        )
                    } else if (thirdPartyOutcomes.isEmpty()) {
                        add(
                            PlaybackChannelOutcome(
                                sourceLabel = "第三方替换",
                                kind = PlaybackFailureKind.NOT_ATTEMPTED,
                                detail = "没有参与（开关关闭或缺少歌名/歌手）",
                                attempted = false,
                            ),
                        )
                    }
                }
                throw PlaybackFailureException(
                    message = if (thirdPartyAttempted) "$message${THIRD_PARTY_FAILED_SUFFIX}" else message,
                    channels = channels,
                )
            }
            if (source == MusicSource.Local && resolution is PlaybackResolution.Unavailable) {
                throw IOException(resolution.reason ?: "本地歌曲不可读")
            }
            when (resolution) {
                is PlaybackResolution.Playable -> {
                    ResolvedRequest(
                        Uri.parse(resolution.url), resolution.requestHeaders, resolution.expiresAtEpochMs,
                        actual = resolution.actualQuality, bitrate = resolution.bitrate, format = resolution.format,
                        nativeMediaCurrent = resolution.nativeMediaCurrent,
                    )
                }
                // 平台只给试听片段（汽水非会员常见 30 秒）：先按设置从其他平台换完整音频，
                // 换不到（或「从其他平台获取不可用资源」关闭）才退回试听，并提示用户这是片段。
                is PlaybackResolution.Preview -> {
                    val whole = crossProviderFallback?.resolve(
                        CrossProviderFallbackRequest(
                            songId = 0L,
                            title = track.title,
                            artist = track.artistText,
                            durationMs = track.durationMs,
                            quality = quality,
                            source = track.id.source,
                            resourceId = track.id.value,
                        ),
                    )
                    if (whole != null) {
                        ResolvedRequest(
                            uri = Uri.parse(whole.url),
                            actual = whole.actualQuality,
                            headers = whole.requestHeaders,
                            expiresAtEpochMs = whole.expiresAtEpochMs,
                            nativeMediaCurrent = whole.nativeMediaCurrent,
                        )
                    } else {
                        if (purpose.publishesQuality) previewOnlyNotice?.invoke(track)
                        ResolvedRequest(Uri.parse(resolution.url), resolution.requestHeaders, nativeMediaCurrent = resolution.nativeMediaCurrent)
                    }
                }
                // ⚠ 以下「拿不到链接」的分支必须用 `MeloXPlaybackUnavailableException`
                //   而不是普通 `IOException`（2026-09-28 修「切到无音源的歌会弹回原曲」）：
                //   服务端的 `onPlayerError` 靠这个类型把它和「网络抖动」区分开，
                //   从而**向前跳过**而不是卡在错误态等一个永远不会来的重试。
                //   注意 `LoginRequired` **不**归这一类 —— 登录态是全局的，一旦缺失
                //   整队都播不了，逐个跳过只会把整个队列清空，应该保留现曲目等人处理。
                PlaybackResolution.LoginRequired -> throw PlaybackLoginRequiredException(
                    providerLabel = provider.displayName,
                    message = "${provider.displayName} 需要登录后播放",
                )
                PlaybackResolution.SubscriptionRequired -> fallbackOrThrow(
                    track, quality, "${provider.displayName} 当前歌曲需要对应会员权益", membershipFailure = true,
                    kind = PlaybackFailureKind.SUBSCRIPTION_REQUIRED,
                    officialOutcome = neteaseOutcome(),
                )
                PlaybackResolution.RegionRestricted -> fallbackOrThrow(
                    track, quality, "${provider.displayName} 当前地区不可播放", membershipFailure = true,
                    kind = PlaybackFailureKind.REGION_RESTRICTED,
                    officialOutcome = neteaseOutcome(),
                )
                PlaybackResolution.CopyrightRestricted -> fallbackOrThrow(
                    track, quality, "${provider.displayName} 当前版权不可播放", membershipFailure = true,
                    kind = PlaybackFailureKind.COPYRIGHT_RESTRICTED,
                    officialOutcome = neteaseOutcome(),
                )
                is PlaybackResolution.Unavailable -> fallbackOrThrow(
                    track, quality,
                    resolution.reason ?: "${provider.displayName} 暂时没有可播放音源",
                    membershipFailure = false,
                    kind = PlaybackFailureKind.NO_SOURCE,
                    officialOutcome = neteaseOutcome(),
                )
            }
        }
        opened.nativeMediaCurrent?.let { NativeMediaRequest(it).verify() }
        if (purpose.publishesQuality) ProviderPlaybackQualityRuntime.recordActual(id, quality, opened.actual, opened.bitrate, opened.format)
        return opened
    }

    /**
     * Settings that change the fallback chain must invalidate resolved URLs too.
     *
     * 2026-10-25：上游的 [fallbackChain] 身份之外，把本地第三方裁决层
     * （[ThirdPartyFallbackCoordinator]：B 站 / pyncmd / LX 脚本）也算进来 —— 换了脚本或
     * 解析接口地址后，LRU 里那条由旧通道产出的直链必须失效。
     */
    private fun fallbackIdentity(): String =
        "${fallbackChain.cacheIdentity()}|${thirdPartyCoordinator.cacheIdentity()}"

    private fun currentQuality(
        uri: Uri,
        purpose: MediaReadPurpose = MediaReadPurpose.Playback,
    ): AudioQualityTier = purpose.providerQuality {
        // Playback and its prefetch use the latest selection, not a stale queue URI.
        MusicQualityRuntime.selected.takeIf { it.apiLevel.isNotBlank() }?.toCommonTier()
            ?: uri.getQueryParameter(QualityQuery)
                ?.let { raw -> AudioQualityTier.entries.firstOrNull { it.name == raw } }
            ?: AudioQualityTier.Standard
    }

    private fun parseSource(uri: Uri): MusicSource? {
        val raw = uri.pathSegments.firstOrNull() ?: return null
        return MusicSource.entries.firstOrNull { it.storageValue == raw }
    }

    private fun providerMetadata(uri: Uri, id: MusicResourceId) = LegacyTrackLocator.decode(uri, id)

    companion object {
        private const val MeloXScheme = "melox"
        private const val LegacySongHost = "song"
        private const val ProviderTrackHost = "track"
        private const val QualityQuery = "qualityTier"
        private const val TrackTitleQuery = "trackTitle"
        private const val TrackArtistsQuery = "trackArtists"
        private const val TrackDurationQuery = "trackDurationMs"
        private const val TAG = "MeloXThirdParty"
        /** 第三方直链带签名/时效，缓存别超过这个时长，否则会把死链交给播放器（B 站实测几分钟就 403）。 */
        private const val THIRD_PARTY_URL_TTL_MS = 3 * 60_000L
        private const val MAX_RESOLVED_URIS = 96

        /** 追加到异常 message 的标记：第三方音源已启用且尝试过、但仍无结果。 */
        const val THIRD_PARTY_FAILED_SUFFIX = "，已尝试第三方音源仍无可播放源"

        fun isProviderTrackUri(uri: Uri): Boolean =
            uri.scheme == MeloXScheme && uri.host == ProviderTrackHost

        internal fun routeSavedLocalUri(uri: Uri, id: MusicResourceId?): Uri {
            if (uri.scheme != "content" || id?.sourceId?.builtIn != MusicSource.Local ||
                LegacyPluginPlayback.forLegacy(MusicSource.Local)?.accepts(id.value) != true) return uri
            return Uri.Builder().scheme(MeloXScheme).authority(ProviderTrackHost)
                .appendPath(id.sourceId.value).appendPath(id.value)
                .appendQueryParameter("localContentUri", uri.toString()).build()
        }

        fun uriForTrack(track: MusicTrack, quality: AudioQualityTier): Uri = LegacyTrackLocator.uriForTrack(track, quality)
    }
}
