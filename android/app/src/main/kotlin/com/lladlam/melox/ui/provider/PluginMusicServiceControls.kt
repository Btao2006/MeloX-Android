package com.lladlam.melox.ui.provider

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicServiceSources
import com.lladlam.melox.core.plugin.MeloXPlugins
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginManager
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.ui.glass.MeloXPreferenceGroup
import com.lladlam.melox.ui.glass.MeloXPreferenceRow
import com.lladlam.melox.ui.glass.MeloXSymbol
import com.lladlam.melox.ui.glass.MeloXSymbolIcon
import com.lladlam.melox.ui.glass.MeloXSystemColors
import com.lladlam.melox.ui.plugin.PluginUiEntries
import com.lladlam.melox.ui.settings.PluginAccounts
import com.lladlam.melox.ui.settings.PluginLanSettings

@Composable
internal fun PluginServiceStatus(entry: MusicServiceSources.Entry): String = stringResource(when {
    entry.canSelect -> R.string.provider_plugin_source
    entry.plugin.status == PluginManager.Status.Disabled -> R.string.provider_plugin_source_disabled
    entry.plugin.status == PluginManager.Status.Failed -> R.string.provider_plugin_source_failed
    else -> R.string.provider_plugin_source_unavailable
})

/** The same account/action area as a native source, scoped to the selected plugin (or its setup). */
@Composable
internal fun PluginMusicServiceControls(
    entry: MusicServiceSources.Entry,
    manager: PluginManager,
    busy: Boolean,
    error: String?,
    onEnable: () -> Unit,
) = key(entry.id) {
    val manifest = entry.plugin.manifest
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MeloXPreferenceGroup {
            MeloXPreferenceRow(
                title = manifest.name,
                subtitle = PluginServiceStatus(entry),
                leading = { MeloXSymbolIcon(MeloXSymbol.Person, Modifier.size(25.dp), MeloXSystemColors.Red) },
                showTopSeparator = false,
            )
            if (!entry.canSelect && entry.plugin.status != PluginManager.Status.Enabled) {
                MeloXPreferenceRow(
                    title = stringResource(R.string.provider_plugin_enable_source),
                    onClick = if (busy) null else onEnable,
                )
            }
            (error ?: entry.plugin.error?.let(PluginErrors::message))?.let { message ->
                MeloXPreferenceRow(title = message)
            }
        }
        if (entry.canSelect) {
            if (manifest.usesLan) PluginLanSettings(manifest, manager, busy)
            val consumed = com.lladlam.melox.ui.plugin.SourceLogin(manager, entry.plugin)
            PluginUiEntries(PluginUiSlot.PluginDetails, owner = entry.id, groupedRows = true, excludedIds = consumed)
            PluginUiEntries(PluginUiSlot.Services, owner = entry.id, groupedRows = true)
            PluginAccounts(entry.plugin, manager)
        }
    }
}

/** Settings points to music services; it never lists/install-switches unrelated plugins. */
@Composable
internal fun selectedPluginServiceSubtitle(source: SourceId): String {
    val context = LocalContext.current
    val manager = remember(context) { MeloXPlugins.get(context) }
    val plugins by manager.plugins.collectAsState()
    return plugins[source]?.manifest?.takeIf { it.isMusicSource }?.name
        ?: stringResource(R.string.provider_plugin_source_unavailable)
}

@Composable
internal fun SelectedPluginServicesCard(subtitle: String, onOpenServices: (() -> Unit)?) {
    MeloXPreferenceGroup {
        MeloXPreferenceRow(
            title = stringResource(R.string.tab_services),
            subtitle = subtitle,
            leading = { MeloXSymbolIcon(MeloXSymbol.MusicNote, Modifier.size(30.dp), MeloXSystemColors.Red) },
            onClick = onOpenServices,
            showTopSeparator = false,
        )
    }
}
