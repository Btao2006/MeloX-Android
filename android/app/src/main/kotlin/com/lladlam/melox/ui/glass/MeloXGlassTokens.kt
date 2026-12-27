package com.lladlam.melox.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule

/** The two Liquid Glass variants Apple exposes for custom components. */
enum class MeloXGlassMaterial {
    Clear,
    Regular,
}

/**
 * 「底栏 / 迷你栏」三档材质（[com.lladlam.melox.ui.settings.MeloXBottomBarMaterial]）里
 * **原 MeloX 引擎**那一支的局部毛玻璃覆盖：
 *   · Ios27 ⇒ 走 Glasmio 引擎，不涉及本 Local；
 *   · Liquid ⇒ 原 MeloX 底栏引擎 + 强制 **liquid**（false）；
 *   · Frosted ⇒ 原 MeloX 底栏引擎 + 强制 **frosted**（true）。
 * null ⇒ 跟随全局 [MeloXSettingsRuntime.frostedGlassEnabled]（其它面板的既有行为不变）。
 *
 * ⚠ 只在原 MeloX 底栏（含其内联迷你栏）子树里 provide；⛔ 不要全局 provide，
 *   否则会把「设置页等其它玻璃面板」的毛玻璃开关也一并劫持。
 */
val LocalMeloXChromeFrosted = staticCompositionLocalOf<Boolean?> { null }

/** 玻璃函数统一的「是否毛玻璃」判定：有局部覆盖用覆盖，否则回落到全局开关。 */
@Composable
fun meloXChromeFrosted(): Boolean =
    LocalMeloXChromeFrosted.current ?: MeloXSettingsRuntime.frostedGlassEnabled

/** Semantic colors used by the iOS Native Components reference. */
object MeloXSystemColors {
    val Blue = Color(0xFF0A84FF)
    val Red = Color(0xFFFF3B30)
    val SecondaryFill = Color(0x26787880)
    val TertiaryFill = Color(0x1F767680)
    val Separator = Color(0x4A3C3C43)
}

/** Shared geometry for the iOS-style surfaces used outside the player. */
object MeloXShapes {
    // Use the same continuous/capsule geometry exposed by the public Kyant
    // library that Mei uses. RoundedCornerShape remains only where iOS needs
    // asymmetric corners (the bottom sheet).
    val capsule: Shape = Capsule()
    val compact: Shape = ContinuousRoundedRectangle(16.dp)
    val card: Shape = ContinuousRoundedRectangle(22.dp)
    val largeCard: Shape = ContinuousRoundedRectangle(28.dp)
    val sheet: Shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
    val circle: Shape = CircleShape
}

/** iOS-derived type sizes. Family is inherited from MaterialTheme typography,
 * which already follows the system-font toggle. */
object MeloXTypography {
    val largeTitle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 41.sp)
    val title2 = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp)
    val headline = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val body = TextStyle(fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 22.sp)
    val subheadline = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val caption = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
}

/**
 * Glass styles intentionally carry no fontFamily. Passing them straight to
 * `Text(style = …)` REPLACES the ambient style instead of merging, so a null
 * family falls back to the platform default and never follows the system-font
 * scope. Merging into [LocalTextStyle] restores the inheritance from
 * MaterialTheme typography (whose family follows the scope).
 */
@Composable
fun TextStyle.inheritAmbientFamily(): TextStyle = LocalTextStyle.current.merge(this)

enum class MeloXGlassButtonStyle {
    Bordered,
    BorderedProminent,
    Plain,
    Destructive,
}

data class MeloXGlassSpec(
    val blurRadius: Dp,
    val lensRadius: Dp,
    val refractionHeight: Dp,
    /** Regular is the opaque-enough control material; Clear is reserved for rich media. */
    val useLens: Boolean,
) {
    companion object {
        fun forMaterial(material: MeloXGlassMaterial): MeloXGlassSpec = when (material) {
            // Keep the same optical envelope as Mei: low blur, visible lens,
            // and a shallow refraction depth. The distinction between Clear
            // and Regular is carried by the tint, not by disabling refraction.
            MeloXGlassMaterial.Clear -> MeloXGlassSpec(2.dp, 24.dp, 12.dp, useLens = true)
            MeloXGlassMaterial.Regular -> MeloXGlassSpec(2.dp, 24.dp, 12.dp, useLens = true)
        }
    }
}
