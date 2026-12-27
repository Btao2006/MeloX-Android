import type { PluginUiMethods } from "./ui.js";
/** Version-one JSON transport types. See README for the implemented capability subset. */
export type AudioQualityTier = "standard" | "high" | "lossless" | "hiResolution" | "immersive" | "master";
export type Availability = "unknown" | "playable" | "previewOnly" | "loginRequired" |
  "subscriptionRequired" | "regionRestricted" | "copyrightRestricted" | "unavailable";

/** `id` is opaque within the declaring plugin; duration is in milliseconds. */
export interface MusicTrack {
  id: string;
  /** Present when a resolver plugin receives a track from another source. */
  source?: string;
  title: string;
  artists: Array<{ id?: string; name: string }>;
  album?: { id?: string; name: string; artworkUrl?: string };
  /** Source-local identifier for the track within its album. */
  albumTrackId?: string;
  /** Twelve-character ISO recording code, without separators. */
  isrc?: string;
  artworkUrl?: string;
  durationMs?: number;
  availability?: Availability;
  bestQuality?: AudioQualityTier;
  /** Bits per second. */
  bestBitrate?: number;
}

export type MediaTrackInput = MusicTrack & {
  /** Host-pinned physical target for reviewed Bilibili playback; `id` on the track stays the logical song ID. */
  bilibiliMediaTarget?: {id: string; durationMs?: number; preferOfficial: boolean};
  /** Compatibility ceiling from the host, not a requested or delivered tier. */
  neteaseMaxQuality?: "high";
  /** Host confirmed the account-linked Spotify native transport is available for this invocation. */
  spotifyNativeMediaAvailable?: true;
};

export interface MusicPage<T> {
  items: T[];
  /** One-based page number. */
  page: number;
  pageSize: number;
  total?: number;
  hasMore: boolean;
}

export type PlaybackResolution =
  | { type: "playable"; url: string; headers?: Record<string, string>; actualQuality?: AudioQualityTier;
      bitrate?: number; format?: string; expiresAtEpochMs?: number; credential?: "active" }
  | { type: "localTrack"; id: string }
  | { type: "nativeAccountMedia"; id: string }
  | { type: "preview"; url: string; durationMs?: number }
  | { type: "loginRequired" | "subscriptionRequired" | "regionRestricted" | "copyrightRestricted" }
  | { type: "unavailable"; reason?: string };

export interface LyricSyllable { text: string; startTimeMs: number; endTimeMs: number }

export interface LyricLine {
  /** Absolute milliseconds from start of track. */
  timeMs: number;
  durationMs?: number;
  text: string;
  translation?: string;
  romanization?: string;
  syllables?: LyricSyllable[];
}
export interface LyricsResult { lines: LyricLine[]; isUnsynchronized?: boolean }

export type HttpBinding =
  | { name: string; op: "concat"; parts: string[] }
  | { name: string; op: "md5_hex" | "md5_hex_upper" | "sha1_hex" | "sha256_hex" | "url_encode" | "json_escape"; input: string }
  | { name: string; op: "djb2_hash33"; input: string; seed?: number }
  | { name: string; op: "aes_128_ecb_hex_upper"; input: string; key: string };

export interface LocalScanSummary { total: number; added: number; updated: number; removed: number; incompleteSources?: number }
export type LocalScanState = { state: "idle" | "running" | "failed" } | ({ state: "complete" } & LocalScanSummary);

export interface HttpResponse { status: number; headers: Record<string, string>; body: string }
export interface HostContext {
  readonly apiVersion: 1;
  readonly platform: "android" | "windows" | "web";
  /** Opaque host account identity. No raw credentials are exposed. */
  readonly account: (AccountSummary & { accountId?: string }) | null;
  http: { request(request: { url: string; method?: "GET" | "POST" | "PUT" | "DELETE"; headers?: Record<string, string>; body?: string; maxResponseBytes?: number; responseEncoding?: "utf8" | "base64"; credential?: "active"; jar?: "login"; bindings?: HttpBinding[] }): Promise<HttpResponse> };
  /** Reviewed account-bound host catalog. Method, resource, and pagination are bound to the active provider call. */
  nativeCatalog?: {
    library(): Promise<AccountSummary | AuthenticationState | PlaylistDetail | MusicPage<PlaylistSummary | AlbumSummary | ArtistSummary> | boolean | null>;
    /** Reviewed car favorite mutation; the host verifies this intent against the active call. */
    favorite?(plan: {id: string; favorite: boolean}): Promise<null>;
    /** Reviewed QQ library operation; no account-local directory ID or URL is accepted. */
    qqOwnedPlaylist?(intent?: {id: string; song: string} | {song: string; favorite: boolean} | {id: string; member: string}): Promise<MusicPage<PlaylistSummary> | boolean | null>;
    /** Optional proof for the exact QQ detail window; member tokens are opaque. */
    qqOwnedMembers?(): Promise<{total: number; hasMore: boolean; rows: Array<{mid: string; member: string}>} | null>;
    /** Account-bound tracks for a reviewed private playlist. IDs and offsets come from the active call. */
    kugouPlaylist?(): Promise<{summary: PlaylistSummary; windows: Array<{offset: number; rows: Array<{
      FileHash: string; SongName: string; SingerName: string; AlbumName?: string; AlbumID?: string;
      album_audio_id?: string; Duration?: number; artworkUrl?: string;
    }>}>; total?: number}>;
    /** Anonymous raw lyrics for the track bound to the current reviewed invocation. */
    qishuiLyrics?(): Promise<string | null>;
    /** Reviewed anonymous car search; query and paging are bound to the active invocation. */
    qishuiSearch?(): Promise<{rows: Array<{
      id: string; name: string; duration_ms?: number; artists: Array<{id?: string; name: string}>;
      album?: {id?: string; name: string}; qualityKeys: string[]; artworkUrl?: string;
    }>; hasMore: boolean}>;
  };
  /** Anonymous, permission-checked progressive media metadata during resolvePlayback. */
  localMedia?: {
    search(query: string, page: number, pageSize: number): Promise<MusicPage<MusicTrack>>;
    lyrics(id: string): Promise<LyricsResult>;
    isFavorite(id: string): Promise<boolean>;
    setFavorite(id: string, favorite: boolean): Promise<null>;
    /** Execute the current playlist request against the host index using its original arguments. */
    playlist(): Promise<MusicPage<PlaylistSummary> | PlaylistSummary | PlaylistDetail | null>;
    albums?(): Promise<MusicPage<AlbumSummary> | CollectionDetail<AlbumSummary>>;
    artists?(): Promise<MusicPage<ArtistSummary> | CollectionDetail<ArtistSummary>>;
    scan?(): Promise<LocalScanSummary>;
    /** Start one host-owned scan from the reviewed scan button; no URI or directory crosses IPC. */
    scanStart?(): Promise<LocalScanState>;
    /** Query the current scan from its approved UI page without restarting it. */
    scanStatus?(): Promise<LocalScanState>;
    recognize?(id: string): Promise<{ matched: boolean; title?: string; artists?: string; album?: string }>;
  };
  auth?: {
    /** Ephemeral, cleared on account change, plugin close, clearJar, commit or expiry. */
    pendingLogin?(): Promise<string | null>;
    setPendingLogin?(state: string): Promise<null>;
    loginReady?(): Promise<boolean>;
    commitSession(spec: { displayName: string; accountId?: string; fields?: Record<string, string>; jarFields?: Record<string, string> }): Promise<null>;
    signOut(): Promise<null>;
    clearJar(): Promise<null>;
  };
  media?: { durationMs(url: string): Promise<number | null> };
  lan?: { origin(): Promise<string | null>; signedIn(): Promise<boolean>; sha256(value: string): Promise<string>; signIn(token: string): Promise<null>; signOut(): Promise<null> };
  storage: { get(key: string): Promise<string | null>; set(key: string, value: string): Promise<void>; remove(key: string): Promise<void> };
  log: { info(message: string): void; warn(message: string): void; error(message: string): void };
}

export interface AccountSummary { id: string; displayName: string; avatarUrl?: string; subtitle?: string }
export type AuthenticationState =
  | { type: "notRequired" }
  | { type: "signedOut" }
  | { type: "signedIn"; account: AccountSummary }
  | { type: "expired"; accountId?: string };

export type PluginErrorCode = "UNSUPPORTED_OPERATION" | "INVALID_ARGUMENT" | "LOGIN_REQUIRED" | "AUTH_EXPIRED" |
  "PERMISSION_DENIED" | "RATE_LIMITED" | "NETWORK_REQUEST_FAILED" | "NOT_FOUND" | "CONFLICT" | "CANCELLED" | "WRITE_OUTCOME_UNKNOWN" | "PLUGIN_ERROR";
export class PluginError extends Error {
  constructor(readonly code: PluginErrorCode, message = code) { super(message); this.name = "PluginError"; }
}

export interface PlaylistSummary { id: string; title: string; artworkUrl?: string; creatorName?: string; description?: string; trackCount?: number; playCount?: number; isEditable?: boolean; creatorId?: string; collectionType?: number; isSubscribed?: boolean; privateCollectionId?: string }
export interface AlbumSummary { id: string; title: string; artists?: Array<{ id?: string; name: string }>; artworkUrl?: string; trackCount?: number; releaseDate?: string }
export interface ArtistSummary { id: string; name: string; artworkUrl?: string; description?: string; songCount?: number; albumCount?: number }
export interface RankingSummary { previewTracks?: MusicTrack[]; id: string; title: string; subtitle?: string; artworkUrl?: string }
export interface CollectionDetail<T> { summary: T; tracks: MusicPage<MusicTrack> }
export interface PlaylistDetail extends CollectionDetail<PlaylistSummary> { memberIds?: string[] }
export interface CommunityComment {
  id: string; user: string; avatarUrl?: string; content: string; timeText: string; likedCount: number; replyCount: number;
}
export interface CommunityPage {
  hotComments: CommunityComment[]; comments: CommunityComment[]; totalCount: number; hasMore: boolean; nextOffset: number; beforeTime: number;
}
export interface RepliesPage {
  owner?: CommunityComment; replies: CommunityComment[]; totalCount: number; hasMore: boolean; nextTime: number;
}
export interface HomeFeed { recommendedPlaylists: PlaylistSummary[]; newSongs: MusicTrack[]; rankings: RankingSummary[] }

export interface MusicPlugin extends PluginUiMethods {
  search?(query: string, page: number, pageSize: number, context: HostContext): Promise<MusicPage<MusicTrack>>;
  resolvePlayback?(track: MediaTrackInput, quality: AudioQualityTier, context: HostContext): Promise<PlaybackResolution>;
  resolveDownload?(track: MediaTrackInput, quality: AudioQualityTier, context: HostContext): Promise<PlaybackResolution>;
  /** Resolve a track owned by another source. Requires the `resolver` capability. */
  resolveFallback?(track: MusicTrack, quality: AudioQualityTier, context: HostContext): Promise<PlaybackResolution>;
  lyrics?(track: MusicTrack, context: HostContext): Promise<LyricsResult>;
  playlists?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<PlaylistSummary>>;
  /** List only playlists the selected account can append tracks to. */
  writablePlaylists?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<PlaylistSummary>>;
  createPlaylist?(name: string, context: HostContext): Promise<PlaylistSummary>;
  movePlaylistMember?(playlistId: string, memberId: string, anchorId: string, before: boolean, context: HostContext): Promise<void>;
  removePlaylistMember?(playlistId: string, memberId: string, context: HostContext): Promise<void>;
  deletePlaylist?(playlistId: string, context: HostContext): Promise<void>;
  renamePlaylist?(playlistId: string, name: string, context: HostContext): Promise<void>;
  addTrackToPlaylist?(track: MusicTrack, playlistId: string, context: HostContext): Promise<void>;
  searchPlaylists?(query: string, page: number, pageSize: number, context: HostContext): Promise<MusicPage<PlaylistSummary>>;
  playlistDetail?(id: string, page: number, pageSize: number, context: HostContext): Promise<PlaylistDetail>;
  searchAlbums?(query: string, page: number, pageSize: number, context: HostContext): Promise<MusicPage<AlbumSummary>>;
  albumDetail?(id: string, page: number, pageSize: number, context: HostContext): Promise<CollectionDetail<AlbumSummary>>;
  searchArtists?(query: string, page: number, pageSize: number, context: HostContext): Promise<MusicPage<ArtistSummary>>;
  artistDetail?(id: string, page: number, pageSize: number, context: HostContext): Promise<CollectionDetail<ArtistSummary>>;
  rankings?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<RankingSummary>>;
  rankingTracks?(id: string, page: number, pageSize: number, context: HostContext): Promise<MusicPage<MusicTrack>>;
  trackComments?(id: string, offset: number, beforeTime: number, limit: number, context: HostContext): Promise<CommunityPage>;
  commentReplies?(id: string, parentId: string, time: number, limit: number, context: HostContext): Promise<RepliesPage>;
  trackWiki?(id: string, context: HostContext): Promise<{ sections: { title: string; lines: string[] }[] }>;
  recommendations?(mode: "daily" | "explore" | "familiar" | "heart", seed: string, playlist: string, limit: number, context: HostContext): Promise<{items: MusicTrack[]}>;
  homeFeed?(playlistLimit: number, newSongLimit: number, rankingLimit: number, context: HostContext): Promise<HomeFeed>;
  /** Offline only: host calls are forbidden and no active account is supplied. */
  sessionTracks?(rows: Record<string,unknown>[]): Promise<{items:MusicTrack[]}>;
  sessionPlaylists?(rows: Record<string,unknown>[]): Promise<{items:PlaylistSummary[]}>;
  cloudTracks?(input: SupplementalCatalogQuery, host: HostContext): Promise<SupplementalPage<CloudCatalogTrack> & {usedBytes:number;maxBytes:number}>;
  podcastCategories?(input: SupplementalCatalogQuery, host: HostContext): Promise<SupplementalPage<PodcastCatalogHost>>;
  podcasts?(input: SupplementalCatalogQuery, host: HostContext): Promise<SupplementalPage<PodcastCatalogItem>>;
  podcastEpisodes?(input: SupplementalCatalogQuery, host: HostContext): Promise<SupplementalPage<PodcastCatalogEpisode>>;
  lyricLookup?(title:string, artist:string): Promise<{items:Array<{title:string;artist?:string}>}>;
  recognitionOrder?(options: Array<{key:string; resultOrder:number; durationMs:number; startTimeMs:number}>): Promise<{keys:string[]}>;
  mediaOrder?(requested:string, options: Array<{key:string; tier:string; bitrate:number; codec:string; score:number; priority:number}>): Promise<{keys:string[]}>;
  /** Offline plan only; receives no account credentials or private message response. */
  privateMessageRead?(input: {action:"contacts" | "conversations"; limit:number} | {action:"history"; peer:string; limit:number}): Promise<{operation:"contacts" | "conversations" | "history"; payload:string}>;
  libraryMutation?(input: {action:string; kind?:string; resource?:string; room?:string; user?:string; song?:string; songType?:number; playlist?:string; member?:string; successor?:string; name?:string; value?:boolean}): Promise<{operation:string;payload:string}>;
  sessionLyrics?(krc:string): Promise<{lrc:string}>;
  sessionFavorite?(id:string, favorite:boolean): Promise<{id:string;favorite:boolean;operation:string;payload:string}>;
  favoriteTrackIds?(context: HostContext): Promise<{ids: string[]}>;
  recentTracks?(limit: number, context: HostContext): Promise<{items: MusicTrack[]}>;
  subscriptionStatus?(context: HostContext): Promise<{active:boolean; premium:boolean; tier:number; expiresAtSeconds:number; freeListen:boolean}>;
  accountSummary?(context: HostContext): Promise<AccountSummary | null>;
  userPlaylists?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<PlaylistSummary>>;
  savedAlbums?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<AlbumSummary>>;
  followedArtists?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<ArtistSummary>>;
  /** Authenticated track-favorite list, with no playlist guessing or write permissions. */
  favoriteTracksPage?(page: number, pageSize: number, context: HostContext): Promise<MusicPage<MusicTrack>>;
  isFavorite?(track: MusicTrack, context: HostContext): Promise<boolean>;
  setFavorite?(track: MusicTrack, favorite: boolean, context: HostContext): Promise<void>;
  /** Requires authentication capability and a matching Manifest authentication policy. */
  authenticationStatus?(context: HostContext): Promise<AuthenticationState>;
}

export function definePlugin<T extends MusicPlugin>(plugin: T): T { return plugin; }

export interface SupplementalCatalogQuery {mode:string; id?:string; offset:number; limit:number; ascending:boolean}
export interface SupplementalPage<T> {items:T[]; offset:number; limit:number; total:number; hasMore:boolean}
export interface CloudCatalogTrack {id:string; track:MusicTrack; fileSize:number; bitrate:number; addedAt:number}
export interface PodcastCatalogHost {id:string; title:string; artworkUrl?:string}
export interface PodcastCatalogItem extends PodcastCatalogHost {
  host?:PodcastCatalogHost; description?:string; recommendation?:string; category?:string; categoryId?:string;
  episodeCount:number; subscribers:number; playCount:number; subscribed:boolean;
}
export interface PodcastCatalogEpisode extends PodcastCatalogHost {
  host?:PodcastCatalogHost; description?:string; track?:MusicTrack; podcastId:string; podcastTitle:string; durationMs:number;
  createdAt:number; listenerCount:number; likedCount:number; commentCount:number;
}
