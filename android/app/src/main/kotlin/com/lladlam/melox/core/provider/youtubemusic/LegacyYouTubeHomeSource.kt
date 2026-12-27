package com.lladlam.melox.core.provider.youtubemusic

import com.metrolist.innertube.YouTube

/** Only this native fallback owns the existing home request and the underlying response types. */
internal fun legacyYouTubeHomeMedia(prepare: () -> Unit) = LegacyYouTubeHomeMedia(prepare) { cursor ->
    YouTube.home(continuation = cursor).map { page ->
        projectYouTubeHomeMedia(page.sections.asSequence().flatMap { it.items.asSequence() }, page.continuation)
    }
}
