package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.SourceId
import org.json.JSONObject
import java.net.IDN
import java.util.Locale

/** Parsed, bounded input; a valid manifest alone does not authorize execution. */
data class PluginManifest(
    val sourceId: SourceId,
    val name: String,
    val version: String,
    val apiVersion: Int,
    val entry: String,
    val capabilities: Set<PluginCapability>,
    val networkDomains: Set<String>,
    val authentication: PluginAuthentication? = null,
    val author: String? = null,
    val homepage: String? = null,
    val contributions: List<PluginUiEntry> = emptyList(),
    val lanCookie: String? = null,
    val lanTokenHeader: String? = null,
    val mediaDomainSuffixes: Set<String> = emptySet(),
    /** Isolated login jar only. Never a destination for an active credential. */
    val loginJarHost: String? = null,
    val catalogReads: List<PluginCatalogRequest> = emptyList(),
    /** V1-only exclusions: never an independent capability or grant. */
    val unsupportedLibraryCollections: Set<String> = emptySet(),
    val loginMethods: List<String> = emptyList(),
) {
    /**
     * Resolver-only plugins participate in the third-party playback stage and
     * must not be offered as a catalog or main-source provider.
     */
    val usesLan: Boolean get() = lanCookie != null || lanTokenHeader != null

    val isMusicSource: Boolean
        get() = capabilities.any {
            it in setOf(
                PluginCapability.Search, PluginCapability.Playback, PluginCapability.Lyrics,
                PluginCapability.Playlists, PluginCapability.Albums, PluginCapability.Artists,
                PluginCapability.Rankings, PluginCapability.HomeFeed, PluginCapability.UserLibrary,
                PluginCapability.Favorites, PluginCapability.PlaylistWrite, PluginCapability.Community, PluginCapability.Recommendations,
            )
        }
}

data class PluginAuthentication(
    val type: String,
    val header: String = "Authorization",
    val prefix: String = "Bearer ",
    val domains: Set<String> = emptySet(),
    val oauth: PluginOAuthConfiguration? = null,
    val fields: List<String> = emptyList(),
    val loginDomains: Set<String> = emptySet(),
    val cookieHeader: String? = null,
    val cookieImport: Boolean = false,
)

data class PluginOAuthConfiguration(val authorizationEndpoint: String, val tokenEndpoint: String, val clientId: String, val scopes: List<String>)

enum class PluginCapability(val wireName: String, val methods: Set<String>) {
    UserInterface("ui", setOf("uiPage", "uiAction")),
    LocalMedia("localMedia", emptySet()),
    Search("search", setOf("search")), Playback("playback", setOf("resolvePlayback")), Lyrics("lyrics", setOf("lyrics")),
    Playlists("playlists", setOf("playlists", "searchPlaylists", "playlistDetail")),
    PlaylistWrite("playlistWrite", setOf("writablePlaylists", "addTrackToPlaylist")),
    PlaylistCreate("playlistCreate", setOf("createPlaylist")),
    PlaylistRename("playlistRename", setOf("renamePlaylist")),
    PlaylistDelete("playlistDelete", setOf("deletePlaylist")),
    PlaylistRemoveMember("playlistRemoveMember", setOf("removePlaylistMember")),
    PlaylistReorder("playlistReorder", setOf("movePlaylistMember")),
    CatalogSearch("catalogSearch", setOf("searchPlaylists", "searchAlbums", "searchArtists")),
    Albums("albums", setOf("searchAlbums", "albumDetail")),
    Artists("artists", setOf("searchArtists", "artistDetail")),
    Rankings("rankings", setOf("rankings", "rankingTracks")),
    HomeFeed("homeFeed", setOf("homeFeed")),
    UserLibrary("userLibrary", setOf("accountSummary", "userPlaylists", "savedAlbums", "followedArtists")),
    Favorites("favorites", setOf("isFavorite", "setFavorite")),
    FavoriteTracksRead("favoriteTracksRead", setOf("favoriteTracksPage")),
    Authentication("authentication", setOf("authenticationStatus")),
    // Pure adapters for responses requiring an OS-bound transport. No host calls or account data.
    SupplementalCatalog("supplementalCatalog", setOf("cloudTracks", "podcasts", "podcastEpisodes", "podcastCategories")),
    RecognitionRanking("recognitionRanking", setOf("recognitionOrder")),
    LyricLookup("lyricLookup", setOf("lyricLookup")),
    MediaSelection("mediaSelection", setOf("mediaOrder")),
    LibraryMutation("libraryMutation", setOf("libraryMutation")),
    PrivateMessageRead("privateMessageRead", setOf("privateMessageRead")),
    SessionAdapter("sessionAdapter", setOf("sessionTracks", "sessionPlaylists", "sessionFavorite", "sessionLyrics")),
    LibraryHistory("libraryHistory", setOf("favoriteTrackIds", "recentTracks")),
    SubscriptionStatus("subscriptionStatus", setOf("subscriptionStatus")),
    Community("community", setOf("trackComments", "commentReplies", "trackWiki")),
    Recommendations("recommendations", setOf("recommendations")),
    Download("download", setOf("resolveDownload")),
    /**
     * Resolves a track owned by another source. Unlike [Playback], the input
     * track is foreign and the result may use a public HTTP(S) audio URL.
     */
    Resolver("resolver", setOf("resolveFallback"));
}

object PluginManifestParser {
    private const val MaxManifestBytes = 32 * 1024
    private val pathSegment = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,127}")

    /** Reject unsupported versions and capabilities instead of silently granting them. */
    fun parse(json: String): PluginManifest = parse(json, catalogPreview = false)
    internal fun inspect(json: String): PluginManifest = parse(json, catalogPreview = true)

    private fun parse(json: String, catalogPreview: Boolean): PluginManifest {
        require(json.toByteArray(Charsets.UTF_8).size <= MaxManifestBytes) { "manifest too large" }
        PluginJson.check(json, 32 * 1024)
        val value = JSONObject(json)
        require(!value.has("catalogMutations")) { "mutation declarations require separate signed review" }
        listOf("id", "name", "version", "entry").forEach { require(value.opt(it) is String) { "manifest field must be a string: $it" } }
        val rawId = value.getString("id")
        val sourceId = SourceId.parse("plugin:$rawId")
            ?: throw IllegalArgumentException("invalid plugin id")
        val name = value.getString("name").trim()
        require(name.isNotEmpty() && value.getString("name").length <= 120) { "invalid plugin name" }
        val version = value.getString("version")
        require(version.length <= 80 && PluginVersion.valid(version)) { "invalid plugin version" }
        val versionNumber = value.opt("apiVersion") as? Number ?: error("unsupported plugin API version")
        val apiVersion = versionNumber.toInt()
        val catalog = apiVersion == 2 && catalogPreview
        require(versionNumber.toDouble() == apiVersion.toDouble() && (apiVersion == 1 || catalog)) { "unsupported plugin API version" }
        if (catalog) require(value.keys().asSequence().all {
            it in setOf("id", "name", "version", "apiVersion", "entry", "capabilities", "author", "homepage", "catalogReads")
        }) { "legacy fields cannot be used by a scoped catalog" }
        else require(!value.has("catalogReads")) { "catalog reads require the scoped protocol" }
        val entry = value.getString("entry")
        require(entry.length <= 512 && entry.endsWith(".js") &&
            entry.split('/').all { it != "." && it != ".." && pathSegment.matches(it) }
        ) { "invalid plugin entry path" }
        val rawCapabilities = value.getJSONArray("capabilities")
        require(rawCapabilities.length() <= PluginCapability.entries.size) { "too many capabilities" }
        val capabilities = buildSet {
            for (index in 0 until rawCapabilities.length()) {
                require(rawCapabilities.opt(index) is String) { "capability must be a string" }
                val name = rawCapabilities.getString(index)
                val capability = PluginCapability.entries.firstOrNull { it.wireName == name }
                    ?: throw IllegalArgumentException("unsupported capability")
                require(add(capability)) { "duplicate capability" }
            }
        }
        val unsupportedLibraryCollections = if (value.has("unsupportedLibraryCollections")) {
            require(!catalog && PluginCapability.UserLibrary in capabilities) { "userLibrary is required for collection exclusions" }
            val entries = value.getJSONArray("unsupportedLibraryCollections")
            require(entries.length() in 1..2) { "invalid library collection exclusions" }
            buildSet {
                for (index in 0 until entries.length()) {
                    val method = entries.opt(index) as? String ?: error("invalid library collection exclusion")
                    require(method in setOf("savedAlbums", "followedArtists") && add(method)) {
                        "invalid or duplicate library collection exclusion"
                    }
                }
            }
        } else emptySet()
        val catalogReads = if (catalog) PluginCatalogRequest.parse(value, capabilities) else emptyList()
        val domains = value.optJSONArray("networkDomains")
        require(!value.has("networkDomains") || domains != null) { "networkDomains must be an array" }
        require(domains == null || domains.length() <= 32) { "too many network domains" }
        val networkDomains = buildSet {
            if (domains != null) for (index in 0 until domains.length()) {
                require(domains.opt(index) is String) { "network domain must be a string" }
                val domain = domains.getString(index)
                val normalized = runCatching { IDN.toASCII(domain, IDN.USE_STD3_ASCII_RULES) }
                    .getOrElse { throw IllegalArgumentException("invalid network domain") }
                    .lowercase(Locale.ROOT)
                require(domain == normalized && normalized.length <= 253 && '.' in normalized &&
                    normalized.split('.').all { it.isNotEmpty() && it.length <= 63 } &&
                    normalized.any { it in 'a'..'z' }
                ) { "invalid network domain" }
                require(add(normalized)) { "duplicate network domain" }
            }
        }
        val mediaSuffixesRaw = value.optJSONArray("mediaDomainSuffixes")
        require(!value.has("mediaDomainSuffixes") || mediaSuffixesRaw != null) { "mediaDomainSuffixes must be an array" }
        require(mediaSuffixesRaw == null || mediaSuffixesRaw.length() <= 8) { "too many media domain suffixes" }
        val mediaDomainSuffixes = buildSet {
            if (mediaSuffixesRaw != null) for (index in 0 until mediaSuffixesRaw.length()) {
                require(mediaSuffixesRaw.opt(index) is String) { "media domain suffix must be a string" }
                val suffix = mediaSuffixesRaw.getString(index)
                val normalized = runCatching { IDN.toASCII(suffix, IDN.USE_STD3_ASCII_RULES) }
                    .getOrElse { throw IllegalArgumentException("invalid media domain suffix") }
                    .lowercase(Locale.ROOT)
                val labels = normalized.split('.')
                val secondLevelPublic = labels.size == 2 && labels[1].length == 2 &&
                    labels[0] in setOf("com", "net", "org", "gov", "edu", "ac", "co")
                require(suffix == normalized && normalized.length <= 128 && labels.size >= 2 && !secondLevelPublic &&
                    labels.all { it.isNotEmpty() && it.length <= 63 } && normalized.any { it in 'a'..'z' }
                ) { "invalid media domain suffix" }
                require(add(normalized)) { "duplicate media domain suffix" }
            }
        }
        val authentication = if (value.has("authentication")) {
            require(PluginCapability.Authentication in capabilities) { "authentication capability is required" }
            val auth = value.getJSONObject("authentication")
            require(auth.opt("type") is String) { "authentication type must be a string" }
            when (auth.getString("type")) {
                "none" -> PluginAuthentication("none")
                "apiToken", "oauth2Pkce" -> {
                    val oauthMode = auth.getString("type") == "oauth2Pkce"
                    require(oauthMode || (auth.opt("header") is String && auth.opt("prefix") is String)) { "credential header and prefix must be strings" }
                    val header = if (oauthMode) "Authorization" else auth.getString("header")
                    val prefix = if (oauthMode) "Bearer " else auth.getString("prefix")
                    require(header.matches(Regex("[A-Za-z0-9-]{1,80}")) && header.lowercase(Locale.ROOT) !in setOf(
                        "host", "connection", "content-length", "transfer-encoding", "proxy-authorization", "proxy-connection", "upgrade"
                    )) { "invalid credential header" }
                    require(prefix.length <= 80 && prefix.all { it.code in 32..126 }) { "invalid credential prefix" }
                    val requested = auth.getJSONArray("domains")
                    require(requested.length() in 1..32)
                    val domains = (0 until requested.length()).map { require(requested.opt(it) is String); requested.getString(it) }.toSet()
                    require(domains.size == requested.length() && domains.all { it in networkDomains }) { "credential domain permission denied" }
                    if (header.equals("Cookie", ignoreCase = true)) {
                        require(domains.size == 1 && prefix.matches(Regex("[A-Za-z0-9_-]{1,64}="))) {
                            "invalid cookie credential policy"
                        }
                    }
                    val oauth = if (oauthMode) {
                        require(listOf("clientSecret", "client_secret", "redirectUri", "grantType").none(auth::has)) { "unsupported OAuth option" }
                        fun endpoint(key: String): String {
                            require(auth.opt(key) is String)
                            val raw = auth.getString(key)
                            val url = java.net.URI(raw)
                            require(raw.length <= 2048 && url.scheme == "https" && url.port in setOf(-1, 443) &&
                                url.host in networkDomains && url.rawUserInfo == null && url.rawFragment == null && url.rawQuery == null) { "invalid OAuth endpoint" }
                            return raw
                        }
                        require(auth.opt("clientId") is String)
                        val client = auth.getString("clientId")
                        require(client.isNotBlank() && client.length <= 512 && client.all { it.code in 33..126 })
                        val scopes = auth.getJSONArray("scopes")
                        require(scopes.length() <= 32)
                        PluginOAuthConfiguration(endpoint("authorizationEndpoint"), endpoint("tokenEndpoint"), client,
                            (0 until scopes.length()).map { index ->
                                require(scopes.opt(index) is String)
                                scopes.getString(index).also { scope -> require(scope.length in 1..128 && scope.all { it.code in 33..126 && it != '"' && it != '\\' }) }
                            }.also { require(it.distinct().size == it.size) })
                    } else null
                    PluginAuthentication(if (oauthMode) "oauth2Pkce" else "apiToken", header, prefix, domains, oauth)
                }
                "session" -> {
                    val requested = auth.getJSONArray("domains")
                    require(requested.length() in 1..32)
                    val domains = (0 until requested.length()).map { require(requested.opt(it) is String); requested.getString(it) }.toSet()
                    require(domains.size == requested.length() && domains.all { it in networkDomains }) { "credential domain permission denied" }
                    val loginDomains = if (auth.has("loginDomains")) {
                        val rawLogin = auth.getJSONArray("loginDomains")
                        require(rawLogin.length() <= 32)
                        val set = (0 until rawLogin.length()).map { require(rawLogin.opt(it) is String); rawLogin.getString(it) }.toSet()
                        require(set.size == rawLogin.length() && set.all { it in networkDomains }) { "login domain permission denied" }
                        set
                    } else emptySet()
                    val rawFields = auth.getJSONArray("fields")
                    require(rawFields.length() in 1..16) { "session fields required" }
                    val fields = (0 until rawFields.length()).map { index ->
                        require(rawFields.opt(index) is String)
                        rawFields.getString(index).also { require(it.matches(Regex("[A-Za-z0-9_.-]{1,64}"))) { "invalid session field" } }
                    }.also { require(it.distinct().size == it.size) { "duplicate session field" } }
                    val cookieHeader = if (auth.has("cookieHeader")) {
                        require(auth.opt("cookieHeader") is String) { "cookieHeader must be a string" }
                        auth.getString("cookieHeader").also { tpl ->
                            require(tpl.isNotBlank() && tpl.length <= 1024 && tpl.all { it.code in 32..126 }) { "invalid cookieHeader" }
                        }
                    } else null
                    val cookieImport = if (auth.has("cookieImport")) {
                        require(auth.opt("cookieImport") is Boolean) { "cookieImport must be a boolean" }
                        auth.getBoolean("cookieImport")
                    } else false
                    PluginAuthentication(
                        type = "session",
                        header = if (cookieHeader != null) "Cookie" else "Authorization",
                        prefix = "",
                        domains = domains,
                        fields = fields,
                        loginDomains = loginDomains,
                        cookieHeader = cookieHeader,
                        cookieImport = cookieImport,
                    )
                }
                else -> error("unsupported authentication mode")
            }
        } else null
        require(catalog || PluginCapability.Authentication !in capabilities || authentication != null) { "authentication configuration is required" }
        val author = if (value.has("author")) {
            require(value.opt("author") is String)
            value.getString("author").also { require(it.isNotBlank() && it.length <= 120) }
        } else null
        val homepage = if (value.has("homepage")) {
            require(value.opt("homepage") is String)
            value.getString("homepage").also {
                val uri = java.net.URI(it)
                require(it.length <= 2048 && uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null)
            }
        } else null
        require(value.has("contributions") == (PluginCapability.UserInterface in capabilities))
        val contributions = if (value.has("contributions")) PluginUiContract.entries(value.getJSONArray("contributions")) else emptyList()
        val loginMethods = if (!value.has("loginMethods")) emptyList() else {
            val methods = value.getJSONArray("loginMethods")
            require(methods.length() in 1..12 && PluginCapability.UserInterface in capabilities)
            val supported = setOf("phone:neteaseSms", "web:neteaseWeb", "qr:neteaseQr", "phone:qqSms", "qr:qqQr", "qr:wechatQr", "phone:kuwoSms", "qr:kugouQr", "qr:qishuiCar", "web:youtubeWeb", "web:spotifyWeb", "web:oauth2Pkce")
            List(methods.length()) { i ->
                val method = methods.get(i) as? String ?: error("invalid login method")
                if (method == "web:oauth2Pkce") require(authentication?.type == "oauth2Pkce")
                require(method in supported || contributions.any {
                    it.slot == PluginUiSlot.PluginDetails && method == "qr:entry:${it.id}"
                })
                method
            }.also { require(it.distinct().size == it.size) }
        }
        val lanCookie = if (value.has("lanCookie")) {
            require(value.opt("lanCookie") is String && value.getString("lanCookie").matches(Regex("[A-Za-z0-9_-]{1,64}")))
            require(networkDomains.isEmpty() && authentication == null && PluginCapability.UserInterface in capabilities && PluginCapability.Resolver !in capabilities)
            value.getString("lanCookie")
        } else null
        val lanTokenHeader = if (value.has("lanTokenHeader")) {
            require(lanCookie == null && networkDomains.isEmpty() && authentication == null &&
                PluginCapability.UserInterface in capabilities && PluginCapability.Resolver !in capabilities)
            val header = value.opt("lanTokenHeader") as? String ?: error("invalid LAN token header")
            require(header.matches(Regex("[A-Za-z0-9-]{1,64}")) && header.lowercase(Locale.ROOT) !in
                setOf("host", "cookie", "connection", "content-length", "transfer-encoding", "proxy-authorization", "proxy-connection", "upgrade"))
            header
        } else null
        if (lanCookie != null || lanTokenHeader != null) {
            require(mediaDomainSuffixes.isEmpty()) { "LAN plugins cannot use public media domain suffixes" }
        }
        if (PluginCapability.LocalMedia in capabilities) {
            require(networkDomains.isEmpty() && mediaDomainSuffixes.isEmpty() && authentication == null &&
                lanCookie == null && lanTokenHeader == null && PluginCapability.Resolver !in capabilities) {
                "local media plugins cannot use network access"
            }
        }
        val loginJarHost = if (value.has("loginJarHost")) {
            val host = value.opt("loginJarHost") as? String ?: error("invalid login jar host")
            require(authentication?.type == "apiToken" && authentication.header.equals("Cookie", true) &&
                host in networkDomains && host !in authentication.domains && PluginCapability.UserInterface in capabilities)
            host
        } else null
        return PluginManifest(sourceId, name, version, apiVersion, entry, capabilities, networkDomains,
            authentication, author, homepage, contributions, lanCookie, lanTokenHeader, mediaDomainSuffixes, loginJarHost, catalogReads, unsupportedLibraryCollections, loginMethods)
    }
}
