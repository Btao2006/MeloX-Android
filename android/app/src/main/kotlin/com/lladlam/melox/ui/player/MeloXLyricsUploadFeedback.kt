package com.lladlam.melox.ui.player

import com.lladlam.melox.R
import com.lladlam.melox.core.lyrics.MeloXSharedLyrics.UploadResult

internal fun UploadResult.feedbackRes(): Int = when (this) {
    UploadResult.Accepted -> R.string.player_lyrics_upload_done
    UploadResult.AlreadyShared -> R.string.player_lyrics_already_shared
    UploadResult.AlreadyUploaded -> R.string.player_lyrics_upload_duplicate
    UploadResult.Ineligible, UploadResult.InvalidTimeline -> R.string.player_lyrics_upload_invalid
    UploadResult.Offline -> R.string.player_lyrics_upload_offline
    UploadResult.Unavailable -> R.string.player_lyrics_upload_unavailable
    UploadResult.DeviceLimit -> R.string.player_lyrics_upload_daily_limit
    UploadResult.RateLimited -> R.string.player_lyrics_upload_rate_limit
    UploadResult.Removed -> R.string.player_lyrics_upload_removed
    UploadResult.Failed -> R.string.player_lyrics_upload_failed
}
