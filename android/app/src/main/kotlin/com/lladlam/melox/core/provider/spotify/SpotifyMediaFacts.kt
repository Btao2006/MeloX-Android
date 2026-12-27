package com.lladlam.melox.core.provider.spotify

import android.media.MediaMetadataRetriever
import com.lladlam.melox.core.music.model.AudioQualityTier
import java.io.File

/** Report facts from the existing engine's completed file, not from the caller's quality request. */
internal data class SpotifyMediaFacts(val format: String?, val bitrate: Int?, val tier: AudioQualityTier?) {
    companion object {
        fun fromMetadata(mime: String?, bitrate: Int?): SpotifyMediaFacts {
            val format = when (mime?.substringBefore(';')?.trim()?.lowercase()) {
                "application/ogg", "audio/ogg", "audio/vorbis", "audio/opus" -> "ogg"
                "audio/mp4" -> "m4a"
                "audio/mpeg" -> "mp3"
                else -> null
            }
            val rate = bitrate?.takeIf { it in 1..2_000_000 }
            val tier = if (format == null || rate == null) null else if (rate >= 256_000) AudioQualityTier.High else AudioQualityTier.Standard
            return SpotifyMediaFacts(format, rate, tier)
        }

        fun read(file: File): SpotifyMediaFacts {
            val metadata = MediaMetadataRetriever()
            return try {
                metadata.setDataSource(file.absolutePath)
                fromMetadata(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull())
            } catch (_: RuntimeException) { fromMetadata(null, null) }
            finally { runCatching { metadata.release() } }
        }
    }
}
