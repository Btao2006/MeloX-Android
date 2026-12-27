package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

/** Exact reviewed archive bytes only. Never derive trust from installed packages. */
internal object ReviewedMigrationPackages {
    private val archives = mapOf(
        // melox-local 1d5a10db, V1, no network domains. Legacy switches remain opt-in.
        MusicSource.Local to setOf("897ff5fc89fe30d63ebd6b45878c8fd8d6d7be3a6499ff337d05ace601914916"),
    )
    fun approved(source: MusicSource): Set<String> = archives[source].orEmpty()

    // Read-only catalog routes. Do not use these pins to authorize account access,
    // native media, mutations, or background jobs.
    private val catalogArchives = mapOf(
        MusicSource.Netease to setOf("847ec40f719abcd0f81d8221445e926a200196020a41eab2e7a5301bfdf3794b", "35377be08a2f6133c96e4b3097b5ae0cced89c585f888f2e3941c9906a093a5d"),
        MusicSource.Bilibili to setOf("112ea8c78f451a7cbea231c0acde4d7c1a395167891a4c7765bcb49aa2369d04", "3c7313099b6b984e98488bed3a362975d8b31983d4952ad6d3c50d44feb060ff"),
        MusicSource.Qishui to setOf("886571c3e4c58e0a90865afa65a8c4f31b833c437e69df5eedbcf797c59dd7f9", "850e65e20bfde1267bbf71114e7aea816ac1c124469aeda0dcd68ec46d3397b7"),
        MusicSource.Spotify to setOf("49081a4f8b95350ab78d006d1c39a2a8dc83ff710ec46d317f7da8f6f2ceec5e"),
        MusicSource.QQMusic to setOf("104ab83d46397028a228e525219e343c7c786fbd37a7bb3af9e96e6d0af796ce"),
        MusicSource.Kuwo to setOf("1fba793b02b57d61f1e2b6860825faf6b0c13c9e3cb484191e5ec6a4df3b4f15"),
        MusicSource.Kugou to setOf("ec0800e293abfe26e8655e34460bdbef170751f48127f750e5a69b4cbefe8be6", "1b7c16f4e8161b6beaa1f5c29e10ca45df8dde8c46f1815da7bac26e1c1326c6"),
        MusicSource.KugouLite to setOf("c0402d412b7e996bfae9d53ef1557f7f303b6d9cdc927779086fee09f52cc2db"),
        MusicSource.Jellyfin to setOf("a6eebe1a0f43dacf8be666df99986ab011a436d13e1997921ac34349e5a41228"),
        MusicSource.YouTubeMusic to setOf("bbb4edccbf3af8cff285e9d3cfd15adf2e984b5f5c99fd8688884ed50f4deba3", "4c27b0187235127b1ebc72da5b5f113a8ea81f0f5fa3124efb522f15b9f088c5"),
    )
    fun catalogReads(source: MusicSource): Set<String> =
        approved(source) + catalogArchives[source].orEmpty()

    // A general QQ archive review does not prove that DelSonglist honors dirId outside
    // the favorites directory. Only include an exact archive after that behavior is verified.
    val qqOrdinaryPlaylistRemoval: Set<String> = emptySet()
    private fun catalog(source: MusicSource, suffix: String) = Binding(source, "org.melox.$suffix",
        Regex("[A-Za-z0-9_-]{1,128}"), catalogReads(source), "legacy_guest_catalog")
    val standard = catalog(MusicSource.Kugou, "kugou")
    val lite = catalog(MusicSource.KugouLite, "kugou-lite")
    val qq = catalog(MusicSource.QQMusic, "qqmusic")
    val youtube = catalog(MusicSource.YouTubeMusic, "youtube-music")
    val jellyfinDelete = Binding(MusicSource.Jellyfin, "org.melox.jellyfin", Regex("[A-Za-z0-9_-]{1,128}"),
        approved(MusicSource.Jellyfin), "legacy_playlist_delete")
}
