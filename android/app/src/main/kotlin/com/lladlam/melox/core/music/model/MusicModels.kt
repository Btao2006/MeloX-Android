package com.lladlam.melox.core.music.model

/** Host-owned catalog policy; neither a permission nor a preference a plugin can advertise.
 * Search aggregation and existing-record matching have deliberately distinct historical weights. */
internal data class CatalogSourcePolicy(val aggregationBonus: Int = 0, val recordingMatchBonus: Int = 0,
    val visibleInPicker: Boolean = true)
internal val SourceId.catalogPolicy: CatalogSourcePolicy get() = builtIn?.catalogPolicy ?: neutralCatalogPolicy
private val neutralCatalogPolicy = CatalogSourcePolicy()

/** Music service that owns a resource. IDs are only unique together with [MusicSource]. */
enum class MusicSource(
    val storageValue: String,
    val displayName: String,
    internal val catalogPolicy: CatalogSourcePolicy = CatalogSourcePolicy(),
) {
    Netease("netease", "网易云音乐", CatalogSourcePolicy(1, 3)),
    QQMusic("qq_music", "QQ音乐", CatalogSourcePolicy(2, 5)),
    Kugou("kugou", "酷狗音乐", CatalogSourcePolicy(1, 2)),
    KugouLite("kugou_lite", "酷狗概念版", CatalogSourcePolicy(1, 2)),
    Kuwo("kuwo", "酷我音乐", CatalogSourcePolicy(1, 2)),
    AppleMusic("apple_music", "Apple Music", CatalogSourcePolicy(3, 4, visibleInPicker = false)),
    Bilibili("bilibili", "Bilibili", CatalogSourcePolicy(0, 1)),
    Spotify("spotify", "Spotify"),
    YouTubeMusic("youtube_music", "YouTube Music"),
    Jellyfin("jellyfin", "Jellyfin"),
    Qishui("qishui", "汽水音乐"),
    Local("local", "本地音乐");

    companion object {
        fun fromStorageValue(value: String?): MusicSource =
            entries.firstOrNull { it.storageValue == value } ?: Netease
    }
}

data class MusicResourceId(
    val sourceId: SourceId,
    val value: String,
) {
    constructor(source: MusicSource, value: String) : this(SourceId.fromBuiltIn(source), value)

    /** Legacy built-in-only API. Unknown identities never fall back to a built-in. */
    val source: MusicSource get() = sourceId.builtIn
        ?: error("Source ${sourceId.value} is not a built-in music source")
    init {
        require(value.isNotBlank()) { "music resource id must not be blank" }
    }
}

data class MusicArtistRef(
    val id: MusicResourceId? = null,
    val name: String,
)

data class MusicAlbumRef(
    val id: MusicResourceId? = null,
    val name: String,
    val artworkUrl: String? = null,
)

data class MusicArtistSummary(
    val id: MusicResourceId,
    val name: String,
    val artworkUrl: String? = null,
    val description: String? = null,
    val songCount: Long? = null,
    val albumCount: Long? = null,
)

data class MusicArtistDetail(
    val summary: MusicArtistSummary,
    val tracks: List<MusicTrack>,
    val totalTracks: Long? = null,
    val hasMore: Boolean? = null,
)

data class MusicAlbumSummary(
    val id: MusicResourceId,
    val title: String,
    val artworkUrl: String? = null,
    val artists: List<MusicArtistRef> = emptyList(),
    val releaseDate: String? = null,
    val trackCount: Long? = null,
)

data class MusicAlbumDetail(
    val summary: MusicAlbumSummary,
    val tracks: List<MusicTrack>,
    val totalTracks: Long? = null,
    val hasMore: Boolean? = null,
)

enum class TrackAvailability {
    Unknown,
    Playable,
    PreviewOnly,
    LoginRequired,
    SubscriptionRequired,
    RegionRestricted,
    CopyrightRestricted,
    Unavailable,
}

/**
 * Provider-only identifiers that must survive mapping into the common model.
 * They intentionally never leak into Compose or Media3 APIs.
 */
sealed interface ProviderTrackMetadata {
    /** Existing native recording evidence only. Some imported records retain this metadata
     * under another source ID. A generic catalog ISRC is not equivalent legacy evidence. */
    val legacyRecordingMatchKey: String? get() = null

    data object Empty : ProviderTrackMetadata

    data class Netease(
        val numericId: Long,
    ) : ProviderTrackMetadata

    data class QQMusic(
        val songMid: String,
        val mediaMid: String? = null,
        val numericSongId: Long? = null,
    ) : ProviderTrackMetadata

    data class Kugou(
        val hash: String,
        val albumAudioId: Long? = null,
        val albumId: String? = null,
    ) : ProviderTrackMetadata

    data class Kuwo(
        val mid: Long,
    ) : ProviderTrackMetadata

    data class AppleMusic(
        val catalogId: String,
        val storefront: String,
        val previewUrl: String? = null,
    ) : ProviderTrackMetadata

    data class Bilibili(
        val bvid: String,
        val cid: Long,
        val aid: Long? = null,
        val page: Int = 1,
        /**
         * 搜索结果里平台标注的 tag（`音乐现场,LIVE,日语现场`）。
         *
         * 2026-12-17：本地 B站匹配算法合进上游跨平台链后，上游的现场版判据也靠它工作 ——
         * 标题一字不差、时长只差 5.7% 的现场版只有 tag 说得清。加在末尾并给默认值，
         * 不影响已有的 bvid/cid/aid/page 构造点。
         */
        val tag: String = "",
    ) : ProviderTrackMetadata

    data class Spotify(
        val trackId: String,
        val isrc: String? = null,
    ) : ProviderTrackMetadata {
        override val legacyRecordingMatchKey: String? get() = isrc?.uppercase()
    }

    /**
     * [setVideoId] is the playlist membership token YouTube requires to remove or
     * reorder a song. Search results do not have one, so it stays null there.
     */
    data class YouTube(
        val videoId: String,
        val setVideoId: String? = null,
    ) : ProviderTrackMetadata

    data class Local(
        val contentUri: String,
        val fileKey: String,
    ) : ProviderTrackMetadata
}

data class MusicTrack(
    val id: MusicResourceId,
    val title: String,
    val artists: List<MusicArtistRef>,
    val album: MusicAlbumRef? = null,
    val artworkUrl: String? = album?.artworkUrl,
    val durationMs: Long? = null,
    val availability: TrackAvailability = TrackAvailability.Unknown,
    val providerMetadata: ProviderTrackMetadata = ProviderTrackMetadata.Empty,
    /** Best quality advertised by the provider's search response, when it exposes one. */
    val bestQuality: AudioQualityTier? = null,
    /** Best advertised bitrate in bits per second, when known. */
    val bestBitrate: Int? = null,
    /** Opaque persistence extensions, never passed to plugin code or used for network authorization. */
    val persistenceExtras: String? = null,
    /** Optional source-local identifier for the track within its album. */
    val albumTrackId: String? = null,
    val isrc: String? = null,
) {
    val artistText: String
        get() = artists.joinToString(" / ") { it.name }.ifBlank { "未知歌手" }
}

/** Provider-neutral playlist card used by Home and Library experiences. */
data class MusicPlaylistSummary(
    val id: MusicResourceId,
    val title: String,
    val artworkUrl: String? = null,
    val creatorName: String? = null,
    val description: String? = null,
    val trackCount: Int? = null,
    val playCount: Long? = null,
    val isEditable: Boolean? = null,
    val creatorId: String? = null,
    val collectionType: Int? = null,
    val isSubscribed: Boolean? = null,
    /** Host-only account scope for rows returned by a reviewed private library. Not part of a plugin resource ID. */
    val privateLibraryScope: String? = null,
    /** A verified global collection reference; it is not a device-local writable list ID. */
    val privateCollectionId: String? = null,
    /** A host-issued grant to use this exact row in the current writable-playlist picker. */
    val playlistWriteScope: String? = null,
)

data class MusicPlaylistDetail(
    val summary: MusicPlaylistSummary,
    val tracks: List<MusicTrack>,
    val total: Long? = null,
    /** Upstream resource pagination may differ from track count (e.g. Bilibili multi-part videos). */
    val hasMore: Boolean? = null,
    /** Optional source-local member IDs in the same order as tracks. */
    val memberIds: List<String>? = null,
    /** Positional pages from a provider that does not issue member IDs. */
    val preservesRepeatedTracks: Boolean = false,
)

/** A ranking is intentionally not modelled as a playlist: some services expose different semantics. */
data class MusicRankingSummary(
    val id: MusicResourceId,
    val title: String,
    val artworkUrl: String? = null,
    val subtitle: String? = null,
    val previewTracks: List<MusicTrack> = emptyList(),
)

/** Minimal account information that can be displayed without leaking provider-specific credentials. */
data class MusicAccountSummary(
    val sourceId: SourceId,
    val id: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val subtitle: String? = null,
) {
    constructor(source: MusicSource, id: String, displayName: String, avatarUrl: String? = null, subtitle: String? = null) :
        this(SourceId.fromBuiltIn(source), id, displayName, avatarUrl, subtitle)
    val source: MusicSource get() = sourceId.builtIn ?: error("Account source ${sourceId.value} is not built-in")
}

sealed interface MusicAuthenticationState {
    data object NotRequired : MusicAuthenticationState
    data object SignedOut : MusicAuthenticationState
    data class SignedIn(val account: MusicAccountSummary) : MusicAuthenticationState
    data class Expired(val accountId: String?) : MusicAuthenticationState
}

/**
 * Common semantic feed. Empty lists are meaningful: a provider may simply not
 * expose one of these sections. Experience decides which non-empty sections to render.
 */
data class MusicHomeFeed(
    val recommendedPlaylists: List<MusicPlaylistSummary> = emptyList(),
    val newSongs: List<MusicTrack> = emptyList(),
    val rankings: List<MusicRankingSummary> = emptyList(),
)

data class MusicPage<T>(
    val items: List<T>,
    val page: Int,
    val pageSize: Int,
    val total: Long? = null,
    val hasMore: Boolean = total?.let { page.toLong() * pageSize < it } ?: (items.size >= pageSize),
)

enum class AudioQualityTier {
    Standard,
    High,
    Lossless,
    HiResolution,
    Immersive,
    Master,
}

sealed interface PlaybackResolution {
    data class Playable(
        val url: String,
        val requestHeaders: Map<String, String> = emptyMap(),
        val requestedQuality: AudioQualityTier,
        val actualQuality: AudioQualityTier? = null,
        val bitrate: Int? = null,
        val format: String? = null,
        val expiresAtEpochMs: Long? = null,
        /** Opaque host credential reference; never a token. */
        val credentialReference: String? = null,
        /** Host-only authorization bound to this result, never serialized to a plugin. */
        internal val nativeMediaCurrent: (() -> Boolean)? = null,
        /** Exact host-created file for a reviewed Spotify resolution; scripts cannot supply it. */
        internal val nativeSpotifyFile: java.io.File? = null,
    ) : PlaybackResolution

    data class Preview(
        val url: String,
        val durationMs: Long? = null,
        /** 与 [Playable.requestHeaders] 同理：试听直链也可能需要覆盖全局 Referer/UA。 */
        val requestHeaders: Map<String, String> = emptyMap(),
        internal val nativeMediaCurrent: (() -> Boolean)? = null,
    ) : PlaybackResolution

    data object LoginRequired : PlaybackResolution
    data object SubscriptionRequired : PlaybackResolution
    data object RegionRestricted : PlaybackResolution
    data object CopyrightRestricted : PlaybackResolution

    data class Unavailable(
        val reason: String? = null,
    ) : PlaybackResolution
}
