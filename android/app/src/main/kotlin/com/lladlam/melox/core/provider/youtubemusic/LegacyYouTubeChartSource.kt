package com.lladlam.melox.core.provider.youtubemusic

import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.SongItem

/** Keeps the existing charts request and response models out of caller orchestration. */
internal fun legacyYouTubeCharts(prepare: () -> Unit) = LegacyYouTubeChartCatalog {
    prepare()
    YouTube.getChartsPage().getOrThrow().sections.map { section ->
        YouTubeChartShelf(section.title, section.items.asSequence().filterIsInstance<SongItem>().map { it.toMusicTrack() })
    }
}
