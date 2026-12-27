package com.lladlam.melox.ui.player

import androidx.compose.runtime.Composable
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop

/**
 * meilox BottomSheet 三槽在 melox 侧所需的**背板桥接**（2026-11-25）。
 *
 * · [miniBackdrop] —— meilox `MiniPlayer(backdrop=collapsedBackdrop)` 用的背板。
 *   这里用一个独立的 layerBackdrop；melox 的真背板在 MeloXApp 的
 *   `bottomChromeBackdrop`，装机联调时再统一到同一个对象（避免换源闪一下）。
 * · [BackgroundContent] —— 三槽②播放背景。meilox 用 FluidBackground（依赖
 *   beatMeter/AutoMix，melox 无）；先用空实现占位，保证三槽结构编译通过，
 *   装机后再接 melox 的背景 widget。
 */
internal object MeloXBackdropBridge {
    /** 供三槽迷你栏使用的背板（Composable 内调用）。 */
    @Composable
    fun miniBackdrop(): io.github.neoruaa.glasmio.glass.render.Backdrop = rememberLayerBackdrop()

    /** 三槽②播放背景（占位，装机后接 melox 背景 widget）。 */
    @Composable
    fun BackgroundContent(state: com.lladlam.melox.ui.player.MeloXPlaybackUiState) {
        // 占位：meilox FluidBackground 依赖 melox 没有的 beatMeter/AutoMix。
        // 背景观感由下方 melox 播放页内容层自身的背景承担。
    }
}
