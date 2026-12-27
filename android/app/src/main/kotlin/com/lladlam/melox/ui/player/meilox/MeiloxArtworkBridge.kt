package com.lladlam.melox.ui.player.meilox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lladlam.melox.ui.player.sheet.LocalPlayerArtwork
import com.lladlam.melox.ui.player.sheet.PlayerSheetLayers
import com.lladlam.melox.ui.player.sheet.ResolvedPlayerCover

@Composable
internal fun ProvideMeiloxArtwork(url: String?, layers: PlayerSheetLayers, content: @Composable () -> Unit) {
    val artwork = rememberMeiloxArtwork(url, layers)
    CompositionLocalProvider(LocalPlayerArtwork provides artwork, content = content)
}

internal fun miniCoverPainter(url: String, thumbnail: Painter?, decoded: ResolvedPlayerCover?): Painter? =
    thumbnail ?: decoded?.takeIf { it.url == url }?.painter

// Coil owns the request, not the consumers. Sharing the live AsyncImagePainter
// as another request's placeholder lets that request forget/cancel the mini's job.
// Publish only decoded pictures; a loading painter cannot own the flying artwork.
@Composable
internal fun rememberMeiloxArtwork(artworkUrl: String?, layers: PlayerSheetLayers? = null): Pair<String, Painter>? {
    if (artworkUrl.isNullOrBlank()) return null
    val context = LocalContext.current
    return key(artworkUrl) {
        val request = remember(context, artworkUrl) {
            ImageRequest.Builder(context).data(artworkUrl).size(160, 160).crossfade(false).build()
        }
        val state by rememberAsyncImagePainter(model = request).state.collectAsState()
        val small = (state as? AsyncImagePainter.State.Success)?.painter
        val painter = miniCoverPainter(artworkUrl, small, if (small == null) layers?.resolvedCover else null)
        remember(artworkUrl, painter) { painter?.let { artworkUrl to it } }
    }
}
