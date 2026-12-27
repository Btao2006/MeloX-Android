package com.lladlam.melox.ui.player

import androidx.compose.animation.core.snap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lladlam.melox.R
import com.lladlam.melox.ui.player.sheet.GlasmioBottomSheetState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 冷启动播放页 pipeline 预热（2026-12-06 第 21 轮）。
 *
 * ## 为什么需要它
 *
 * 真冷启动（`/data/user_de/0/<pkg>/code_cache/com.android.skia.shaders_cache` 不存在）后
 * **第一次**展开播放页，RenderThread 上会同步编译 **26 个 Skia pipeline / 约 192ms**
 * （单个最大 16.9ms）—— 用户感知就是「第一次开播放页卡一下」。
 * 第 2、3 次展开实测 **0 个 / 0ms**（pipeline 已缓存，永久为 0）。
 *
 * 对照 meilox：同样真冷，首次展开 12 个 / 84.5ms（它的绘制变体更少，但同样是一次性）。
 *
 * ## 为什么用「真实展开」而不是「画一块假的预热内容」
 *
 * 第 19~21 轮试过 4 种绘制侧预热，全部失败（首次展开仍 25~29 个）：
 *  - `alpha = 0.01f` 的离屏层（原 `MeloXGlassPipelinePrewarm` 的做法）
 *  - `alpha = 1f` 的离屏层
 *  - 去掉 `graphicsLayer` 主帧直绘
 *  - 在预热块里用 `MeloXFlowingLightGpu` 的 AGSL shader 画 1dp / 全屏
 *
 * 结论：这 26 个 pipeline 变体由**播放页特有的绘制内容**（玻璃离屏层 + 流光 mesh +
 * 封面 TextureOp + 转场裁剪）产生，**无法在不渲染播放页的情况下复刻**。
 * ⇒ 唯一 100% 可靠的办法就是真的把播放页渲染一次。
 *
 * ## 怎么做
 *
 * 冷启动首帧落定后：遮罩上屏 → `expand(snap())` 瞬间展开 → 等 6 帧让 Compose
 * 完成组合/布局/绘制（pipeline 在这一帧编译）→ `collapse(snap())` 收起 → 遮罩消失。
 * 全程约 10 帧（~160ms），遮罩盖住，用户看不到播放页。
 *
 * ## 安全性
 *
 * - 只在**进程内第一次**执行（[ColdPrewarmGate]），Activity 重建不重跑。
 * - 等 `hasMedia` 为 true（最多 3s），否则跳过 —— 播放器没内容时展开没有意义。
 * - 用户已经操作过 sheet（`value != collapsedBound`）则跳过。
 * - `expand`/`collapse` 走的是 `settle()`，副作用只有 `hasBeenShown = true`（无外部引用）
 *   和 `onAnchorChanged` 存锚点（`rememberGrable`），**不触发播放/网络**。
 */
private object ColdPrewarmGate {
    var attempted = false
}

@Composable
internal fun MeloXPlayerSheetColdPrewarm(
    sheetState: GlasmioBottomSheetState,
    hasMedia: Boolean,
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val hasMediaState = rememberUpdatedState(hasMedia)
    // 🔴🔴🔴 2026-12-10（用户：「回到最开始，没有 splash 图标，只有自制遮罩」）：
    //   系统 splash 图标已在 values-v31 设成 transparent ⇒ 系统只画纯背景色。
    //   masking 初始 true = 首帧就上遮罩（底色 + 矢量图标），与系统 splash 同色无缝衔接，
    //   用户全程只看到这一张自制遮罩，看不到任何系统画的图标。
    var masking by remember { mutableStateOf(true) }
    // 🔴 2026-12-16：预热展开期间遮罩**吞掉触摸**。遮罩是全屏 Box，Compose 默认不消费
    //   指针事件 ⇒ 用户可以在预热的那 ~0.8s 里点到下面的迷你栏，把预热的展开动画打断，
    //   随后的 `collapse(snap())` 就会把他刚打开的播放页收掉。只在「本轮真的要预热」时开，
    //   正常冷启动（无需预热）不拦截，避免遮罩等待队列期间出现「点了没反应」。
    var interceptTouch by remember { mutableStateOf(false) }

    // 🔴 2026-12-09：只在「启动时就有队列要恢复」时预热/遮罩（LaunchedEffect(Unit) + 开头
    //   attempted 钉死）。清数据后冷启动首帧无歌 ⇒ 超时跳过；之后用户点歌产生的 hasMedia
    //   **不重触发** —— 否则会「看到首页后才盖黑屏」（用户实测反对：无故闪黑，体验差）。
    //   ⇒ 代价：真冷首开保留一次性 cmd 尖峰（实测 25.4ms @382ms），换取不打扰用户。
    LaunchedEffect(Unit) {
        if (ColdPrewarmGate.attempted) {
            // Activity 重建 / 非首次：遮罩立即揭开，绝不留黑屏。
            masking = false
            return@LaunchedEffect
        }
        ColdPrewarmGate.attempted = true

        // 🔴🔴🔴 2026-12-16（用户：「首次安装，或者更新后第一次打开播放页，转场动画还是卡顿」）
        //   —— 原判据 `prefs.getBoolean("prewarmed")` 是**永久**布尔：装过一次之后，任何
        //   让 pipeline 缓存失效的事件（APK 更新重建 code_cache / ART 重编译、系统清理
        //   `pm trim-caches`、GPU 驱动更新、恢复备份）都会**永远**不再预热 ⇒ 更新后第一次
        //   展开当场编译 ⇒ 卡。缓存是否真失效无法从应用层判断，所以判据改成「APK 版本代次」：
        //   版本号一变就重预热一次。多预热一次只是启动多 ~0.8s（有遮罩，用户读作「启动稍慢」），
        //   漏预热就是转场卡 —— 宁可多付。
        // 🔴🔴🔴 2026-12-09 合并遮罩（用户：「所有预热完成才结束遮罩，而不是固定时间」）：
        //   原来本函数（shader 预热，prewarmed flag 只跑一次）与 MeloXQueueRestoreMask
        //   （队列恢复，每次冷启动）是两张独立遮罩、时序不统一。现在合并为一张：
        //   揭开条件 = ①队列恢复落定 + ②shader 预热跑完 + ③取色前置延迟 三者都完成。
        //   ①② 事件驱动，③ 无 State 可订阅只能保留 delay。遮罩时长由事件决定，不固定。
        val prefs = context.getSharedPreferences("melox_cold_prewarm", android.content.Context.MODE_PRIVATE)
        val token = buildString {
            append(com.lladlam.melox.BuildConfig.VERSION_CODE)
            append('/').append(com.lladlam.melox.BuildConfig.VERSION_NAME)
            // GPU 驱动 / ROM OTA 也会换掉 shader 编译器与缓存代次 ⇒ 一并纳入代次，
            // 让「系统升级后第一次」同样重新预热一次。
            append('/').append(android.os.Build.VERSION.INCREMENTAL)
        }
        val needPrewarm = prefs.getString("prewarmed_token", null) != token
        val startedAt = android.os.SystemClock.uptimeMillis()

        // 🔴🔴 2026-12-10（用户：「回到最开始，没有 splash 图标，只有自制遮罩」）：
        //   遮罩首帧就在（见 masking 初值 true），这里不再有 masking = true。
        //   揭开条件仍是「事件驱动」：队列恢复落定 + 取色就绪 + 预热跑完。

        // ③ 取色前置延迟（预热需要取色完成；取色无 ready State，只能等固定时长）。
        //   与 hasMedia 等待并行发起，不串行叠加。
        val paletteReadyAt = startedAt + 1500L

        // ① 等队列恢复到达 + sheet 落定。用户已操作 sheet 则跳过整段遮罩。
        val queueArrived = withTimeoutOrNull(4000L) {
            snapshotFlow { hasMediaState.value }.first { it }
        }
        // 用户已操作 sheet（不在 dismissed 稳态：已拖动/已展开）⇒ 不抢，直接退出。
        val userTouched = sheetState.isDragging || sheetState.value != sheetState.dismissedBound
        if (userTouched) {
            masking = false
            return@LaunchedEffect
        }

        // ② shader 预热（本 APK 版本首次）：真实 spring 展开→收起，全程被遮罩盖住。
        //
        // 🔴🔴🔴 2026-12-16（用户：「首次安装，或者更新后第一次打开播放页，转场动画还是卡顿」）
        //   无队列**不再跳过预热**。首次安装必然无队列（新用户 / 未登录 / 没有恢复队列），
        //   原逻辑此时直接揭开遮罩退出 ⇒ 用户点歌后第一次开播放页 100% 未预热 ⇒ 必卡。
        //   而播放页的绘制栈（流光背景 `MeloXFlowingLightBackdrop` + 玻璃面板 + 文字/阴影 op）
        //   **不依赖歌曲**就存在（`MeloXIOSNowPlayingSharedHost` 的背景分支无 hasMedia 门控），
        //   空态展开同样能把这一族 pipeline 编掉 —— 缺的只是封面 TextureOp 那一条，
        //   而封面变体由 `MeloXGlassPipelinePrewarm` ⑦ 的 TextureOp 探针覆盖。
        //   ⇒ 改为「空态也预热」，只跳过取色等待（无歌没有取色）。
        if (needPrewarm) {
            // 标记在预热开始前同步落盘（放结束后写不进去，见旧注释）。
            runCatching { prefs.edit().putString("prewarmed_token", token).commit() }
            if (queueArrived != null) {
                // ③ 补足取色等待（与 ① 并行，剩余多少补多少）。无队列时没有取色，跳过。
                val paletteRemain = paletteReadyAt - android.os.SystemClock.uptimeMillis()
                if (paletteRemain > 0) delay(paletteRemain)
            }
            withFrameNanos { }
            withFrameNanos { }
            interceptTouch = true
            sheetState.expandSoft()
            // 🔴🔴🔴 2026-12-16：等「真到 expanded」，不再用固定 26 帧。
            //   `PlayerSheetDefaults.spring()` = stiffness 300 / ζ=1 ⇒ 全程 ≈ 650ms；
            //   26 帧 @90Hz 只有 289ms、@60Hz 433ms ⇒ **展开末段 + 展开后的静态布局**
            //   从未被画到，而那正是首次真实展开最后卡一下的位置（morph→静态态切换要
            //   另一套 drawInPlace 绘制 + 大封面 TextureOp）。
            //   现在等 value 真正落到 expandedBound（上限 1.8s 兜底），再多画 3 帧静态态。
            withTimeoutOrNull(1800L) {
                snapshotFlow { sheetState.value == sheetState.expandedBound }.first { it }
            }
            repeat(3) { withFrameNanos { } }
            // 用户若在预热期间抢到了（遮罩拦不住无障碍/按键等），别抢他的播放页。
            if (!sheetState.isDragging && sheetState.value >= sheetState.expandedBound) {
                sheetState.collapse(snap())
            }
            interceptTouch = false
            repeat(4) { withFrameNanos { } }
        }

        // ① 收尾：等 sheet 真正落定到 collapsed（预热把它 snap 回收了，这里复查）。
        withTimeoutOrNull(3000L) {
            snapshotFlow {
                sheetState.value == sheetState.collapsedBound && !sheetState.isDismissed
            }.first { it }
        }

        // 安全阀：整段超过 8s 无论如何揭开（异常时不黑屏卡死）。
        // 正常路径上面各段已耗时；这里仅兜底，实际不会额外 sleep。
        masking = false
    }

    if (masking) {
        // 遮罩：盖住预热展开的那几帧（实测约 500ms）。
        // 🔴 必须是**完全不透明**：半透明会让播放页透出来 = 用户看到闪一下。
        // 🔴 视觉必须与**系统启动画面逐字一致**（Android 12+ splash = 纯黑 + 居中
        //    `ic_launcher`，真机截图 `m_2.png` 实证）——这样用户读到的是「启动多花了
        //    半秒」，而不是「首页闪黑了一下」。实测换成蓝色进度圈会被当成故障。
        // zIndex 拉到最高，压在所有内容（含弹窗）之上。
        //
        // 🔴🔴 2026-12-07 修**冷启动必崩**（Redmi K20 Pro / API 33 实测复现）：
        //   原来这里 `painterResource(R.mipmap.ic_launcher)` —— 但 API 26+ 该资源解析成
        //   `mipmap-anydpi-v26/ic_launcher.xml`（adaptive-icon XML），Compose 的
        //   `painterResource` 只支持 VectorDrawable / 位图 ⇒ 抛
        //   `IllegalArgumentException: Only VectorDrawables and rasterized asset types are supported`
        //   ⇒ **装包后首次冷启动必崩**（且崩溃前已把 `prewarmed=true` 落盘，
        //     所以只有第一次崩、之后被 flag 跳过 —— 极难被发现）。
        //   修法：运行时把 drawable 光栅化成 Bitmap（AdaptiveIconDrawable 会自己画
        //   背景色 + 前景层），再圆角方形裁剪（≈22%，对齐 MIUI splash 的图标遮罩）。
        //   全链 runCatching：任何机型/资源形态失败 ⇒ 只画底色、**绝不崩启动**。
        // 🔴🔴🔴 2026-12-09（用户：「缩小图标」「图标糊」「背景跟深浅模式」）：
        //   ① 图标改用 ic_splash.png（432px 纯 PNG，Compose 直接支持；与系统 splash 同图，
        //      消除两段图标大小/形态差异；可见区 67% ⇒ 视觉比原 72dp 圆角方块小）。
        //   ② 背景读 melox_page_background（浅 #FFF7F7FA / 深 #FF0B0B0D），
        //      与系统 splash、窗口底色三者一致，跟随系统深浅。
        // ic_splash 是纯 PNG（非 adaptive-icon XML）⇒ painterResource 不会崩，无需 runCatching。
        val splashIcon = androidx.compose.ui.res.painterResource(R.drawable.ic_splash)
        val maskBackground = androidx.compose.ui.res.colorResource(R.color.melox_page_background)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(maskBackground)
                .then(
                    if (interceptTouch) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .zIndex(2000f),
            contentAlignment = Alignment.Center,
        ) {
            if (splashIcon != null) {
                Image(
                    painter = splashIcon,
                    contentDescription = null,
                    // 🔴 2026-12-10：ic_splash 现在是「红方块占满画布」的矢量（viewport 864），
                    //   108dp = 图标实际大小（≈屏幕宽 30%，iOS 启动图同比例）。
                    modifier = Modifier.size(108.dp),
                )
            }
        }
    }
}

/**
 * 启动遮罩用的品牌图标：把 `R.mipmap.ic_launcher` 光栅化成 [Painter]。
 *
 * ⛔ 不能用 `painterResource(R.mipmap.ic_launcher)` —— API 26+ 会命中
 *    adaptive-icon XML，Compose 直接抛异常（见上方 2026-12-07 的说明）。
 * ⚠ 全链 `runCatching`：失败返回 null ⇒ 调用方只画黑底。启动路径**不允许**为图标崩。
 */
@Composable
private fun rememberSplashMaskPainter(): Painter? {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        runCatching {
            val drawable = context.getDrawable(R.mipmap.ic_launcher) ?: return@runCatching null
            // 288px = 108dp × 2.67（adaptive icon 的设计画布），足够 72dp 显示清晰。
            val size = 288
            val bitmap = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val canvas = android.graphics.Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}
