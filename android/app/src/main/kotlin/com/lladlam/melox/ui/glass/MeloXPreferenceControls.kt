package com.lladlam.melox.ui.glass

import android.os.Build
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioProgressView
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle

/** Opt-in for short groups only. Lists of tracks and library-owned pages have their own layout. */
@Composable
internal fun MeloXPreferenceGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        MeloXIosGroupedList(modifier, surfaceColor = MaterialTheme.colorScheme.surface, content = content)
    } else {
        GlasmioGroupedList(modifier = modifier, content = content)
    }
}

@Composable
internal fun MeloXPreferenceHeading(title: String, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlasmioSectionTitle(title, modifier)
    } else {
        Text(title, modifier.padding(start = 8.dp, bottom = 8.dp), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = .52f))
    }
}

@Composable
internal fun MeloXPreferenceRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevronTint: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .42f),
    onClick: (() -> Unit)? = null,
    showTopSeparator: Boolean = true,
    subtitleMaxLines: Int = 2,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        MeloXIosListRow(title, modifier, subtitle, detail, leading, trailing, chevronTint, onClick,
            showTopSeparator, subtitleMaxLines)
        return
    }
    // Regular Glasmio rows have a fixed 52dp height. Use the growing label slot for long
    // translations and large text. Never let an unbounded account detail squeeze the title away.
    val flexible = subtitle != null || title.length > 14 || LocalDensity.current.fontScale > 1.2f
    val secondary = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f)
    GlasmioListRow(
        titleContent = {
            Text(title, style = MeloXTypography.body.inheritAmbientFamily(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (flexible) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        },
        subtitleContent = if (!flexible) null else ({
            if (subtitle != null) Text(subtitle, Modifier.padding(top = 2.dp),
                style = MeloXTypography.subheadline.inheritAmbientFamily(), color = secondary,
                maxLines = subtitleMaxLines, overflow = TextOverflow.Ellipsis)
        }),
        modifier = modifier,
        leading = leading,
        onClick = onClick,
        showTopSeparator = showTopSeparator,
        // The app intentionally ships a subset of SF icons; use our own disclosure glyph.
        showDisclosure = false,
        trailing = if (detail == null && trailing == null && onClick == null) null else ({
            if (detail != null) Text(detail, Modifier.padding(start = 8.dp).widthIn(max = 112.dp),
                style = MeloXTypography.subheadline.inheritAmbientFamily(), color = secondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (trailing != null) trailing()
            else if (onClick != null) MeloXSymbolIcon(MeloXSymbol.ChevronRight,
                Modifier.padding(start = 8.dp).size(16.dp), chevronTint, iconSize = 16.sp)
        }),
    )
}

/** Only for determinate tasks. A missing total must not be interpreted as zero progress. */
@Composable
internal fun MeloXTaskProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val progress = fraction?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && progress != null) {
        GlasmioProgressView(progress = progress, modifier = modifier.fillMaxWidth(),
            progressTintColor = MaterialTheme.colorScheme.primary)
    } else {
        MeloXThinProgressBar(fraction = progress, modifier = modifier.heightIn(min = 4.dp), height = 4.dp)
    }
}
