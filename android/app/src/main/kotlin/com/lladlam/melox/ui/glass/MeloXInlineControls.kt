package com.lladlam.melox.ui.glass

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.glasmio.MeloXChromeIconButton
import com.lladlam.melox.ui.glass.glasmio.MeloXGlasmioSearchField
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.ui.GlasmioButton

@Composable
internal fun canUseInlineGlass(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocalView.current.isHardwareAccelerated

/** The page is recorded by the header. Inline controls must never read that ancestor layer. */
@Composable
internal fun MeloXLocalFilterField(
    query: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val clearLabel = stringResource(R.string.search_clear)
    if (!canUseInlineGlass()) {
        MeloXGlassTextField(
            value = query.text, onValueChange = { onChange(TextFieldValue(it)) },
            placeholder = placeholder, modifier = modifier.fillMaxWidth(), useGlasmioMaterial = false,
            textStyle = MeloXTypography.body.inheritAmbientFamily().copy(color = MaterialTheme.colorScheme.onSurface),
            leadingContent = { MeloXSymbolIcon(MeloXSymbol.Search, Modifier.size(20.dp),
                MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)) },
            trailingContent = if (query.text.isEmpty()) null else ({
                MeloXSymbolIcon(
                    MeloXSymbol.Xmark,
                    Modifier.clickable { onChange(TextFieldValue()) }.padding(8.dp).size(16.dp),
                    MaterialTheme.colorScheme.onSurface.copy(alpha = .7f),
                    contentDescription = clearLabel,
                )
            }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        return
    }
    var active by remember { mutableStateOf(false) }
    fun finish() { active = false; focus.clearFocus() }
    val backdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    val context = LocalContext.current
    val typeface = remember(context) { MeloSfTypefaceCache.obtainBrandMerged(context) }
    GlasmioIconProvider(symbolTypeface = typeface) {
        GlasmioBackdropProvider(backdrop) {
            MeloXGlasmioSearchField(
                query = query, onQueryChange = onChange, active = active, onActiveChange = { active = it },
                onClose = { finish() }, onSearch = { finish() }, placeholder = placeholder,
                closeContentDescription = stringResource(R.string.action_close),
                clearContentDescription = clearLabel,
                modifier = modifier.fillMaxWidth(), backdrop = backdrop, controlHeight = 44.dp,
            )
        }
    }
}

@Composable
internal fun MeloXInlineAction(
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (!canUseInlineGlass() || LocalDialogGlass.current != null) {
        MeloXGlassButton(onClick = onClick, modifier = modifier) {
            Text(title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
        return
    }
    val backdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    GlasmioBackdropProvider(backdrop) {
        GlasmioButton(onClick = onClick, modifier = modifier, backdrop = backdrop) {
            Text(title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun MeloXInlineIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    if (!canUseInlineGlass()) {
        MeloXGlassButton(onClick = onClick, modifier = Modifier.size(44.dp),
            contentPadding = PaddingValues(0.dp)) { content() }
        return
    }
    val backdrop = rememberCanvasBackdrop(MaterialTheme.colorScheme.background)
    GlasmioBackdropProvider(backdrop) {
        MeloXChromeIconButton(onClick = onClick, glassBackdrop = backdrop, size = 44.dp) { content() }
    }
}
