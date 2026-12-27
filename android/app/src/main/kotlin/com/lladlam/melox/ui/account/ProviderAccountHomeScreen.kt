package com.lladlam.melox.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.AccountProfileCapability
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.ProviderAccountProfile
import com.lladlam.melox.core.music.provider.ProviderProfileCache
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.network.thumbnailArtwork
import com.lladlam.melox.ui.MeloXBottomContentClearance
import com.lladlam.melox.ui.glass.MeloXGlassCard
import com.lladlam.melox.ui.glass.MeloXPinnedListPage
import com.lladlam.melox.ui.library.MeloXUnifiedPlaylistDetailScreen

/**
 * 通用个人中心：资料卡 + 用户歌单。
 *
 * 与网易的 [AccountHomeScreen] 并存 —— 后者带听歌排行/听歌概览，只有网易有对应接口；
 * 这里只渲染 provider 真正能提供的数据，空字段整行隐藏，不编造 0。
 */
@Composable
internal fun ProviderAccountHomeScreen(sourceId: SourceId, onBack: () -> Unit) {
    val context = LocalContext.current
    val registry = remember(context) { MeloXMusicProviders.create(context) }
    val provider = remember(registry, sourceId) { registry[sourceId] }
    var profile by remember(sourceId) { mutableStateOf<ProviderAccountProfile?>(null) }
    var playlists by remember(sourceId) { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var loading by remember(sourceId) { mutableStateOf(true) }
    var error by remember(sourceId) { mutableStateOf<String?>(null) }
    var selectedPlaylist by remember(sourceId) { mutableStateOf<MusicPlaylistSummary?>(null) }

    suspend fun refresh() {
        val target = provider
        if (target == null) {
            error = context.getString(R.string.account_profile_failed)
            loading = false
            return
        }
        loading = true
        error = null
        val library = target as? UserLibraryCapability

        // 🔴 2026-12-17：资料与歌单**分开取**。原来包在同一个 runCatching 里，
        //   酷狗等源的 userPlaylists 一旦失败（网络/未登录态）整页就报「资料加载失败」，
        //   连本来就有的昵称/ID 都看不到。歌单失败只让歌单区空着，不影响资料卡。
        val loadedProfile = runCatching {
            val summary = runCatching { library?.accountSummary() }.getOrNull()
            val detail = runCatching { (target as? AccountProfileCapability)?.accountProfile() }.getOrNull()
            detail ?: summary?.let { ProviderAccountProfile(it.id, it.displayName, it.avatarUrl) }
        }.getOrNull()
        profile = loadedProfile
        if (loadedProfile == null) error = context.getString(R.string.account_profile_failed)

        playlists = runCatching {
            library?.userPlaylists(page = 1, pageSize = 30)?.items.orEmpty()
        }.getOrDefault(emptyList())
        loading = false
    }

    LaunchedEffect(sourceId) { if (profile == null) refresh() }

    selectedPlaylist?.let { playlist ->
        // 统一详情页的入参仍是旧展示模型；`MeloXLegacyUiBridge` 会把 provider 歌单
        // 包成 NeteasePlaylistSummary（带 `providerPlaylist`），内部按 provider 拉详情。
        MeloXUnifiedPlaylistDetailScreen(
            playlist = remember(playlist) { MeloXLegacyUiBridge.playlist(playlist) },
            onBack = { selectedPlaylist = null },
        )
        return
    }

    MeloXPinnedListPage(
        title = provider?.displayName ?: stringResource(R.string.account_profile_title),
        onNavigateBack = onBack,
        bottomPadding = MeloXBottomContentClearance,
    ) {
        profile?.let { value ->
            item(key = "account-hero") { ProviderAccountHero(value, playlists.size) }
        }
        if (loading && profile == null) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(64.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        error?.let { message ->
            item(key = "error") {
                MeloXGlassCard(Modifier.fillMaxWidth()) {
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (playlists.isNotEmpty()) {
            item(key = "playlist-title") {
                Text(
                    stringResource(R.string.account_playlists_count, playlists.size),
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 14.dp, start = 4.dp),
                )
            }
            playlists.forEach { playlist ->
                item(key = "playlist-${playlist.id}") {
                    ProviderPlaylistRow(playlist) { selectedPlaylist = playlist }
                }
            }
        }
    }
}

@Composable
private fun ProviderAccountHero(profile: ProviderAccountProfile, playlistCount: Int) {
    MeloXGlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (profile.avatarUrl != null) {
                AsyncImage(
                    model = profile.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(132.dp).clip(CircleShape),
                )
            } else {
                Box(
                    Modifier.size(132.dp).clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(profile.nickname.take(1), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                profile.nickname,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            profile.signature?.takeIf(String::isNotBlank)?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (profile.level != null && profile.listenSongs != null) {
                Text(
                    stringResource(R.string.account_level_listens, profile.level, profile.listenSongs),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val hasMetrics = profile.follows != null || profile.followers != null ||
                profile.playlistCount != null || playlistCount > 0
            if (hasMetrics) {
                Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                    profile.follows?.let {
                        ProviderAccountMetric(it, stringResource(R.string.account_following), Modifier.weight(1f))
                    }
                    profile.followers?.let {
                        ProviderAccountMetric(it, stringResource(R.string.account_followers), Modifier.weight(1f))
                    }
                    val count = profile.playlistCount?.takeIf { it > 0 } ?: playlistCount
                    if (count > 0) {
                        ProviderAccountMetric(count, stringResource(R.string.account_playlists), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderAccountMetric(value: Int, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProviderPlaylistRow(playlist: MusicPlaylistSummary, onClick: () -> Unit) {
    MeloXGlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                thumbnailArtwork(playlist.artworkUrl),
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(11.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    playlist.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.player_track_count, playlist.trackCount ?: 0),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("›", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
