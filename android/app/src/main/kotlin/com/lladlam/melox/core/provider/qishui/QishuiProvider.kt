package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.provider.orCompatibility
import android.content.Context
import com.lladlam.melox.core.lyrics.LrcLyricsParser
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

class QishuiProvider(
    private val sessionProvider: () -> QishuiSession,
    private val http: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: Context? = null,
) : MusicProvider, SearchCapability, PlaybackCapability, LyricsCapability, HomeFeedCapability, PlaylistCapability, UserLibraryCapability, AccountProfileCapability, FavoriteStateCapability, DownloadCapability {
    override val source = MusicSource.Qishui
    override val displayName = source.displayName
    override val capabilities = setOf(MusicCapability.Search, MusicCapability.Playback, MusicCapability.Lyrics,
        MusicCapability.HomeRecommendations, MusicCapability.Playlists, MusicCapability.Library, MusicCapability.Favorites, MusicCapability.Download)
    private val api = QishuiApiClient(sessionProvider, http)

    /**
     * 车机业务客户端：搜索/歌词/播放统一走车机协议（与登录 ticket 同一 id 空间）。
     * 🔴 2026-12-17：luna/pc（api.qishui.com/luna/pc）与 passport 一样在平台侧失效，
     *   `/luna/pc/search/track` 合规设备也只回 HTTP 200 + 空体，所以车机优先、luna 兜底。
     */
    private val carApi = QishuiCarClient(sessionProvider, {
        context?.let { QishuiSessionStore.carDeviceId(it.applicationContext) }.orEmpty()
            .ifBlank { sessionProvider().carDeviceId }
    }, http, context)

    private val legacySearch = context?.let { LegacyQishuiSearch.create(it.applicationContext, sessionProvider) }
    private val reviewedSearch = context?.let { LegacyQishuiSearch.create(it.applicationContext, sessionProvider, car = true) }
    private data class SearchRoute(val session: QishuiSession, val carRevision: Long, val car: Boolean)
    private val nativeSearchRoutes = LinkedHashMap<Pair<String, Int>, SearchRoute>(16, 0.75f, true)
    private val nativeSearchGuard = Mutex()

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
        if (query.isBlank()) return MusicPage(emptyList(), page, pageSize.coerceIn(1, 50), 0, false)
        require(page > 0 && page <= Int.MAX_VALUE / 50) { "INVALID_ARGUMENT" }
        return reviewedSearch?.search(query, page, pageSize) { snapshot -> compatibilitySearch(query, page, pageSize, snapshot) }
            ?: compatibilitySearch(query, page, pageSize, sessionProvider())
    }

    private suspend fun compatibilitySearch(query: String, page: Int, pageSize: Int, before: QishuiSession): MusicPage<MusicTrack> =
        nativeSearchGuard.withLock {
            val keyword = query.trim()
            val size = pageSize.coerceIn(1, 50)
            val key = keyword to size
            val revision = QishuiSessionStore.carRevision()
            fun checkCurrent() = check(sessionProvider() == before && QishuiSessionStore.carRevision() == revision) {
                "汽水账号已切换，请从第一页重新搜索"
            }
            suspend fun carPage() = carApi.search(keyword, page, size).also { checkCurrent() }
            suspend fun pcPage() = (legacySearch?.search(keyword, page, size) { snapshot -> api.search(keyword, page, size, snapshot) }
                ?: api.search(keyword, page, size, before)).also { checkCurrent() }
            fun remember(car: Boolean) {
                nativeSearchRoutes[key] = SearchRoute(before, revision, car)
                if (nativeSearchRoutes.size > 16) nativeSearchRoutes.remove(nativeSearchRoutes.keys.first())
            }

            checkCurrent()
            if (page > 1) {
                val route = nativeSearchRoutes[key]
                check(route != null && route.session == before && route.carRevision == revision) { "汽水搜索已失效，请从第一页重新搜索" }
                return@withLock if (route.car) carPage() else pcPage()
            }
            nativeSearchRoutes.remove(key)
            try {
                return@withLock carPage().also { remember(true) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                checkCurrent()
            }
            pcPage().also { remember(false) }
        }
    private val legacyHome = context?.let { LegacyQishuiHome(it.applicationContext, sessionProvider) }

    override suspend fun homeFeed(playlistLimit: Int, newSongLimit: Int, rankingLimit: Int) =
        legacyHome?.load(playlistLimit) ?: api.home(playlistLimit)
    private val legacyPlaylist = context?.let { LegacyQishuiPlaylist(it.applicationContext, sessionProvider) }

    private val legacyCarCatalog = context?.let { LegacyQishuiCarCatalog(it.applicationContext, sessionProvider) }

    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail {
        val before = sessionProvider()
        return if (legacyCarCatalog != null && com.lladlam.melox.core.plugin.ReviewedQishuiLibrary.binding.accepts(playlist.id.value)) legacyCarCatalog.detail(before, playlist, page, pageSize) {
            compatibilityPlaylistDetail(playlist, page, pageSize, before)
        } else compatibilityPlaylistDetail(playlist, page, pageSize, before)
    }

    private data class ReadKey(val playlist: MusicResourceId?, val size: Int)
    private val compatibilityReads = QishuiReadRoutePin<ReadKey, QishuiSession>(sessionProvider, QishuiSessionStore::carRevision)

    private suspend fun compatibilityPlaylistDetail(
        playlist: MusicPlaylistSummary, page: Int, pageSize: Int, before: QishuiSession,
    ): MusicPlaylistDetail {
        val size = pageSize.coerceIn(1, 100)
        return compatibilityReads.read(
            key = ReadKey(playlist.id, size), page = page, expected = before,
            hasCar = before.ticket.isNotBlank(), canFallbackToPc = true,
            acceptCarFirstPage = { it.tracks.isNotEmpty() || (it.total ?: 0L) <= 0L },
            car = { current -> carApi.playlistDetail(playlist, page, size, current = current) },
            pc = {
                legacyPlaylist?.load(playlist, page, size) { snapshot ->
                    check(snapshot == before) { "CANCELLED" }
                    api.playlist(playlist, page, size, snapshot)
                } ?: api.playlist(playlist, page, size, before)
            },
        )
    }

    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) {
        require(track.id.sourceId.builtIn == source)
        val current = LegacyQishuiFavorite.pin(context, sessionProvider(), sessionProvider)
        check(current()) { "请先选用汽水车机账号" }
        LegacyQishuiFavorite.use(context, track, current) { projected, guard ->
            setFavorite(projected, favorite, guard)
        } ?: carApi.setFavorite(track, favorite, current)
    }

    override suspend fun isFavorite(track: MusicTrack): Boolean {
        require(track.id.sourceId.builtIn == source)
        val before = sessionProvider()
        if (before.ticket.isBlank()) return false
        val current = LegacyQishuiFavorite.pin(context, before, sessionProvider)
        check(current()) { "请先选用汽水车机账号" }
        return LegacyQishuiFavorite.use(context, track, current) { projected, guard ->
            isFavorite(projected, guard)
        } ?: carApi.isFavorite(track.id.value, current)
    }

    override suspend fun accountProfile(): ProviderAccountProfile? {
        val s = sessionProvider()
        if (s.ticket.isNotBlank()) {
            // 优先用持久化头像；在线 profile 能拿到更完整的资料时刷新。
            val live = runCatching { carApi.profile() }.getOrElse {
                if (it is CancellationException) throw it
                android.util.Log.i("MeloXQishui", "accountProfile: live profile failed=" + it.message)
                null
            }
            check(sessionProvider() == s && (s.userId.isBlank() || live?.id.isNullOrBlank() || live?.id == s.userId)) { "汽水账号已切换" }
            val id = live?.id?.takeIf(String::isNotBlank) ?: s.userId
            if (id.isBlank()) return null
            val nickname = live?.nickname?.takeIf(String::isNotBlank) ?: s.nickname
            val avatar = live?.avatarUrl?.takeIf(String::isNotBlank) ?: s.avatarUrl
            if (live != null && context != null && nickname.isNotBlank()) {
                ProviderProfileCache.write(context, MusicSource.Qishui, id, nickname, avatar.ifBlank { null })
                if (avatar.isNotBlank()) QishuiSessionStore.saveAvatar(context, avatar, s)
            }
            return ProviderAccountProfile(id, nickname.ifBlank { "汽水音乐用户" }, avatar.ifBlank { null })
        }
        return api.profile()?.let { profile ->
            ProviderAccountProfile(profile.id, profile.displayName, profile.avatarUrl)
        }
    }

    override suspend fun accountSummary(): MusicAccountSummary? {
        return LegacyQishuiLibrary.account(context, sessionProvider).orCompatibility { compatibilityAccountSummary() }
    }

    private suspend fun compatibilityAccountSummary(): MusicAccountSummary? {
        val s = sessionProvider()
        if (s.ticket.isNotBlank()) {
            // 旧版本 session 没有 avatar_url：头像为空时在线刷新一次，尽量取回头像/昵称。
            val live = if (s.avatarUrl.isBlank() || s.userId.isBlank()) {
                runCatching { carApi.profile() }.getOrElse {
                if (it is CancellationException) throw it
                    android.util.Log.i("MeloXQishui", "accountSummary: live profile failed=" + it.message)
                    null
                }
            } else null
            check(sessionProvider() == s && (s.userId.isBlank() || live?.id.isNullOrBlank() || live?.id == s.userId)) { "汽水账号已切换" }
            val id = live?.id?.takeIf(String::isNotBlank) ?: s.userId
            if (id.isBlank()) return null
            val nickname = live?.nickname?.takeIf(String::isNotBlank) ?: s.nickname
            val avatar = live?.avatarUrl?.takeIf(String::isNotBlank) ?: s.avatarUrl
            // 老 session 没有头像字段：在线补到后写回展示缓存 + session，账号卡下次即可同步渲染头像。
            if (live != null && context != null && nickname.isNotBlank()) {
                ProviderProfileCache.write(context, MusicSource.Qishui, id, nickname, avatar.ifBlank { null })
                if (avatar.isNotBlank()) QishuiSessionStore.saveAvatar(context, avatar, s)
            }
            return MusicAccountSummary(MusicSource.Qishui, id, nickname.ifBlank { "汽水音乐用户" },
                avatarUrl = avatar.ifBlank { null }, subtitle = "汽水音乐")
        }
        return api.profile()
    }
    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> {
        val before = sessionProvider()
        return if (legacyCarCatalog != null) legacyCarCatalog.playlists(before, page, pageSize) {
            compatibilityUserPlaylists(page, pageSize, before)
        } else compatibilityUserPlaylists(page, pageSize, before)
    }

    private suspend fun compatibilityUserPlaylists(page: Int, pageSize: Int, before: QishuiSession): MusicPage<MusicPlaylistSummary> {
        val size = pageSize.coerceIn(1, 100)
        return compatibilityReads.read(
            key = ReadKey(null, size), page = page, expected = before,
            hasCar = before.ticket.isNotBlank(), canFallbackToPc = before.sessionId.isNotBlank(),
            allowColdPcPage = true,
            car = { current -> carApi.userPlaylists(page, size, current) },
            pc = {
                val currentSession = { sessionProvider().also { check(it == before) { "CANCELLED" } } }
                LegacyQishuiLibrary.playlists(context, currentSession, page, size)
                    .orCompatibility { api.userPlaylists(page, size, before) }
            },
        )
    }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        carApi.lyrics(track)?.let { return LrcLyricsParser.parse(it) }
        val body = api.seo(track.id)
        return LrcLyricsParser.parse(QishuiParsing.text(body.optJSONObject("lyric"), "content"))
    }

    /**
     * 汽水 CDN 直链的请求头。
     *
     * 🔴 必须显式覆盖 `Referer`：播放器全局 `httpFactory` 把 Referer 硬编码成
     *   `https://music.163.com/`（网易云专用），而 douyinvod CDN 对非抖音 Referer 直接回
     *   403（真机实测：music.163.com→403，www.douyin.com / 无 Referer→206）。之前「汽水能
     *   解析出音频地址却一律 403」就是被这个全局 Referer 害的。
     */
    private val mediaHeaders get() = mapOf(
        "User-Agent" to QishuiApiClient.WebAgent,
        "Referer" to "https://www.douyin.com/",
    )

    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution {
        // 登录态优先走车机：/media/mget/ 能拿到 player_info 明文地址（匿名无 player_info）。
        // ⚠ 但车机对「非会员 / 无播放权益」账号根本不下发 player_info（所有音质都是
        //   benefit_play_*），所以绝大多数情况下会落到下面的 luna seo_track 通道。
        val before = sessionProvider()
        if (before.isLoggedIn) {
            try {
                carApi.audio(track, quality)?.let { audio ->
                    check(sessionProvider() == before)
                    fun current() = sessionProvider() == before &&
                        (before.ticket.isBlank() || before.ticketExpiresAt == 0L || before.ticketExpiresAt > System.currentTimeMillis()) &&
                        audio.expiresAtMs?.let { it > System.currentTimeMillis() } != false
                    if (audio.preview) return PlaybackResolution.Preview(audio.url, audio.durationMs, mediaHeaders, ::current)
                    return PlaybackResolution.Playable(
                        audio.url, mediaHeaders, quality,
                        actualQuality = audio.tier ?: if (audio.bitrate >= 256_000) AudioQualityTier.High else AudioQualityTier.Standard,
                        bitrate = audio.bitrate.takeIf { it > 0 }, format = audio.format, expiresAtEpochMs = audio.expiresAtMs,
                        nativeMediaCurrent = ::current,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 车机播放失败回退到 luna/pc（seo 显式预览）。
            }
        }
        check(sessionProvider() == before) { "汽水账号已切换" }
        val body = api.playbackBody(track, quality)
        check(sessionProvider() == before) { "汽水账号已切换" }
        val fullDuration = body.optJSONObject("seo_track")?.optJSONObject("track")?.optLong("duration", 0)?.takeIf { it > 0 } ?: track.durationMs
        val audio = QishuiParsing.audio(body, fullDuration, quality)
            ?: return PlaybackResolution.Unavailable("汽水音乐未返回可播放的明文音频，或当前账号没有对应权限")
        if (audio.preview) return PlaybackResolution.Preview(audio.url, audio.durationMs, mediaHeaders)
        return PlaybackResolution.Playable(
            audio.url, mediaHeaders, quality,
            actualQuality = audio.tier ?: if (audio.bitrate >= 256_000) AudioQualityTier.High else AudioQualityTier.Standard,
            bitrate = audio.bitrate.takeIf { it > 0 }, format = audio.format, expiresAtEpochMs = audio.expiresAtMs,
        )
    }

    override suspend fun resolveDownload(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution {
        require(track.id.sourceId.builtIn == MusicSource.Qishui)
        if (track.availability in setOf(TrackAvailability.PreviewOnly, TrackAvailability.Unavailable))
            return PlaybackResolution.Unavailable()
        val before = sessionProvider()
        fun current() = sessionProvider() == before && (before.ticket.isBlank() ||
            before.ticketExpiresAt == 0L || before.ticketExpiresAt > System.currentTimeMillis())
        if (!current()) return PlaybackResolution.LoginRequired
        val audio = if (before.ticket.isNotBlank()) {
            // Never use the hidden PC cookie or a public preview after a car authorization fails.
            carApi.audio(track, quality, strictMetadata = true)
        } else {
            val body = api.playbackBody(track, quality)
            val duration = body.optJSONObject("seo_track")?.optJSONObject("track")?.optLong("duration")
                ?.takeIf { it > 0 } ?: track.durationMs
            QishuiParsing.audio(body, duration, quality, requireFull = true)
        }
        check(current()) { "DOWNLOAD_ACCOUNT_CHANGED" }
        if (audio == null || audio.preview) return PlaybackResolution.Unavailable("汽水音乐未返回有完整时长和音质信息的音轨")
        val tier = audio.tier ?: return PlaybackResolution.Unavailable()
        fun stillAuthorized() = current() && audio.expiresAtMs?.let { it > System.currentTimeMillis() } != false
        if (tier > quality || !stillAuthorized() || audio.bitrate <= 0 && audio.format.isNullOrBlank())
            return PlaybackResolution.Unavailable()
        return PlaybackResolution.Playable(audio.url, mediaHeaders, quality, tier, audio.bitrate.takeIf { it > 0 },
            audio.format, audio.expiresAtMs, nativeMediaCurrent = ::stillAuthorized)
    }

}
