package com.lladlam.melox.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lladlam.melox.R
import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.audio.MusicQualityPreferences
import com.lladlam.melox.core.download.BatchDownloadTarget
import com.lladlam.melox.core.download.MeloXDownloadPlaylistRef
import com.lladlam.melox.core.download.MeloXDownloadStore
import com.lladlam.melox.core.download.MeloXProviderDownloadStore
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXGlassSheet
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon

/** Multi-selection and explicit quality gate shared by playlists, albums and rankings. */
@Composable
fun MeloXBatchDownloadSheet(
    songs: List<SearchSong>,
    sourcePlaylist: MeloXDownloadPlaylistRef? = null,
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current.applicationContext
    val store = remember(context) { MeloXDownloadStore.get(context) }
    val providerStore = remember(context) { MeloXProviderDownloadStore.get(context) }
    val providers = remember(context) { MeloXMusicProviders.create(context) }
    val providerGeneration by providers.changes.collectAsState()
    var quality by remember { mutableStateOf(MusicQualityPreferences.read(context)) }
    val downloadableSongs = remember(songs, quality, providerGeneration) {
        songs.mapNotNull { song -> BatchDownloadTarget.forSong(song, quality)?.let { it to song } }
            .filter { (target, _) -> target is BatchDownloadTarget.Legacy || MeloXProviderDownloadStore.canDownload(providers, target.id.sourceId) }
            .distinctBy { (target, _) -> target.key }
    }
    val availableKeys = remember(downloadableSongs) { downloadableSongs.mapTo(linkedSetOf()) { it.first.key } }
    // Preserve the user's choices across quality changes and prune unavailable sources at dispatch.
    var explicitSelection by remember(songs) { mutableStateOf<Set<String>?>(null) }
    val selectedKeys = explicitSelection?.intersect(availableKeys) ?: availableKeys
    val selectedSongs = downloadableSongs.filter { (target, _) -> target.key in selectedKeys }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp),
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(18.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(width = 58.dp, height = 4.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .24f), RoundedCornerShape(99.dp)),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal = 18.dp, vertical = 18.dp)) {
            Text(stringResource(R.string.download_options), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f), fontSize = 13.sp)
            Text(stringResource(R.string.download_batch), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp))
            Text(
                stringResource(R.string.download_batch_hint),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .52f),
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Text(stringResource(R.string.player_quality_title), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .58f), fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        MusicQuality.entries.forEachIndexed { index, option ->
                            MeloXIosListRow(
                                title = option.title,
                                leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(21.dp), MaterialTheme.colorScheme.onSurface, iconSize = 20.sp) },
                                trailing = { if (quality == option) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                                showTopSeparator = index > 0,
                                onClick = { quality = option },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.download_song_progress, selectedKeys.size, downloadableSongs.size), fontWeight = FontWeight.SemiBold)
                        Text(
                            if (selectedKeys.size == downloadableSongs.size) stringResource(R.string.library_deselect_all) else stringResource(R.string.library_select_all),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                explicitSelection = if (selectedKeys.size == downloadableSongs.size) emptySet() else availableKeys
                            },
                        )
                    }
                }
                items(downloadableSongs, key = { it.first.key }) { (target, song) ->
                    val selected = target.key in selectedKeys
                    MeloXIosListRow(
                        title = song.name,
                        subtitle = song.artists,
                        leading = { MeloXSymbolIcon(MeloXSymbol.Download, Modifier.size(21.dp), MaterialTheme.colorScheme.onSurface, iconSize = 20.sp) },
                        trailing = { Text(if (selected) "✓" else "○", color = MaterialTheme.colorScheme.primary) },
                        onClick = { explicitSelection = if (selected) selectedKeys - target.key else selectedKeys + target.key },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MeloXGlassButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    style = MeloXGlassButtonStyle.Bordered,
                ) { Text(stringResource(R.string.action_cancel)) }
                MeloXGlassButton(
                    onClick = {
                        selectedSongs.forEach { (target, _) ->
                            when (target) {
                                is BatchDownloadTarget.Legacy -> store.start(target.song, quality, sourcePlaylist)
                                is BatchDownloadTarget.Provider -> if (MeloXProviderDownloadStore.canDownload(providers, target.id.sourceId)) {
                                    providerStore.start(target.track, quality.toProviderTier())
                                }
                            }
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    enabled = selectedSongs.isNotEmpty(),
                    style = MeloXGlassButtonStyle.BorderedProminent,
                ) { Text(stringResource(R.string.download_count, selectedSongs.size)) }
            }
        }
    }
}

private fun MusicQuality.toProviderTier(): AudioQualityTier = when (this) {
    MusicQuality.Standard -> AudioQualityTier.Standard
    MusicQuality.High -> AudioQualityTier.High
    MusicQuality.Lossless -> AudioQualityTier.Lossless
    MusicQuality.HiResolution -> AudioQualityTier.HiResolution
    MusicQuality.HighDefinitionSurround, MusicQuality.ImmersiveSurround, MusicQuality.Dolby -> AudioQualityTier.Immersive
    MusicQuality.UltraClearMaster -> AudioQualityTier.Master
}
