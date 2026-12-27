import type { UiEntry } from "./ui.js";
/** Manifest accepted by Android's PluginManifestParser (API version 1). */
export type PluginCapability = "search" | "playback" | "lyrics" | "playlists" | "catalogSearch" | "playlistWrite" | "playlistCreate" | "playlistRename" | "playlistDelete" | "playlistRemoveMember" | "playlistReorder" | "albums" | "artists" |
  "supplementalCatalog" | "lyricLookup" | "recognitionRanking" | "mediaSelection" | "privateMessageRead" | "libraryMutation" | "sessionAdapter" | "libraryHistory" | "subscriptionStatus" | "community" | "recommendations" | "rankings" | "homeFeed" | "userLibrary" | "favorites" | "favoriteTracksRead" | "authentication" | "download" | "resolver" | "ui" | "localMedia";

export interface PluginManifest {
  /** Lowercase dotted identifier; the host prepends `plugin:`. */
  id: string;
  name: string;
  version: string;
  apiVersion: 1;
  /** Relative archive path to the JavaScript entry file. */
  entry: string;
  capabilities: PluginCapability[];
  /** V1 opt-out only. The four userLibrary methods must still be exported for older hosts. */
  unsupportedLibraryCollections?: ("savedAlbums" | "followedArtists")[];
  lanCookie?: string;
  lanTokenHeader?: string;
  contributions?: UiEntry[];
  loginMethods?: LoginMethod[];
  /** Exact lowercase ASCII hostnames. Android permits public HTTPS targets on port 443 only. */
  networkDomains?: string[];
  /** Optional exclusive temporary login cookie host, distinct from active credential hosts. */
  loginJarHost?: string;
  /** Optional multi-label suffixes permitted strictly for anonymous progressive media streams. */
  mediaDomainSuffixes?: string[];
  author?: string;
  homepage?: string;
  authentication?:
    | { type: "none" }
    | { type: "apiToken"; header: string; prefix: string; domains: string[] }
    | { type: "oauth2Pkce"; authorizationEndpoint: string; tokenEndpoint: string; clientId: string; scopes: string[]; domains: string[] }
    | { type: "session"; domains: string[]; loginDomains?: string[]; fields: string[]; cookieHeader?: string; cookieImport?: boolean };
}

export type PhoneAdapter = "neteaseSms" | "qqSms" | "kuwoSms";
export type QrAdapter = "neteaseQr" | "qqQr" | "wechatQr" | "kugouQr" | "qishuiCar" | `entry:${string}`;
export type WebAdapter = "neteaseWeb" | "youtubeWeb" | "spotifyWeb" | "oauth2Pkce";
export type LoginMethod = `phone:${PhoneAdapter}` | `qr:${QrAdapter}` | `web:${WebAdapter}`;
/** Declarative host UI. No phone number, SMS code or browser cookie is passed to plugin JS. */
export const login = {
  phone: (adapter: PhoneAdapter): LoginMethod => `phone:${adapter}`,
  qr: (adapter: QrAdapter): LoginMethod => `qr:${adapter}`,
  web: (adapter: WebAdapter): LoginMethod => `web:${adapter}`,
} as const;
