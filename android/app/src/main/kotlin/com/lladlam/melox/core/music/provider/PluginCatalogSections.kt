package com.lladlam.melox.core.music.provider

/** Each app tab offers only the operations meaningful in that tab. */
internal enum class PluginCatalogSurface {
    Search, Home, Explore, Library;

    fun sections(available: Set<String>): List<String> = when (this) {
        Search -> listOf("songs", "playlists", "albums", "artists")
        Home -> listOf("home", "playlists", "rankings")
        Explore -> listOf("rankings", "playlists", "home")
        Library -> listOf("library", "localTracks", "localPlaylists", "daily", "savedAlbums", "followedArtists")
    }.filter { it in available }
}
