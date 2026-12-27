package com.lladlam.melox.core.plugin

import org.json.JSONObject

/** An untrusted request to inspect, never evidence that the package has a grant. */
data class PluginCatalogRequest(val capability: PluginCapability, val entry: String, val operation: String,
    val revision: Int, val identityPolicy: String, val descriptorSha256: String? = null) {
    internal fun bind(source: String, digest: String) = CatalogScope(source,digest,capability.wireName,entry,operation,revision,identityPolicy,descriptorSha256)

    companion object {
        private val names = Regex("[a-zA-Z][a-zA-Z0-9.-]{0,99}")
        internal val readEntries = setOf("search","lyrics","playlists","searchPlaylists","playlistDetail",
            "searchAlbums","albumDetail","searchArtists","artistDetail","rankings","rankingTracks","homeFeed",
            "accountSummary","userPlaylists","savedAlbums","followedArtists","isFavorite","favoriteTracksPage",
            "writablePlaylists","authenticationStatus","favoriteTrackIds","recentTracks","subscriptionStatus")
        internal fun parse(value: JSONObject, capabilities: Set<PluginCapability>): List<PluginCatalogRequest> {
            require(capabilities.all { cap -> cap == PluginCapability.LocalMedia ||
                cap.methods.any { it in readEntries } }) { "unsupported scoped catalog capability" }
            val list = value.optJSONArray("catalogReads") ?: error("missing catalogReads")
            require(list.length() in 0..64)
            val requests = (0 until list.length()).map { i ->
                val item = list.getJSONObject(i)
                val fields = setOf("capability","entry","operation","revision","identityPolicy")
                require(item.keys().asSequence().toSet() in setOf(fields,fields+"descriptorSha256"))
                val descriptor = if (item.has("descriptorSha256")) (item.opt("descriptorSha256") as? String)
                    ?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: error("invalid catalog descriptor digest") else null
                fun name(k:String) = (item.opt(k) as? String)?.takeIf(names::matches) ?: error("invalid catalog request")
                val cap = capabilities.single { it.wireName == name("capability") }
                val entry = name("entry")
                require(entry in readEntries && entry in cap.methods)
                val revision = item.opt("revision"); require(revision is Int && revision > 0)
                PluginCatalogRequest(cap, entry, name("operation"), revision, name("identityPolicy"), descriptor)
            }
            require(requests.distinctBy { Triple(it.capability,it.entry,it.operation) }.size == requests.size)
            return java.util.Collections.unmodifiableList(requests)
        }
    }
}
