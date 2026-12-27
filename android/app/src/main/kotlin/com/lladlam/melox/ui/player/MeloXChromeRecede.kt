package com.lladlam.melox.ui.player

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.compose.ui.unit.dp
import com.lladlam.melox.BuildConfig
import com.lladlam.melox.ui.animation.MeloXPlayerRecede
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime

/**
 * 背景页「下沉 + 缩小」的变换公式 —— **全仓唯一实现**。
 *
 * 两个消费者：
 *  ① `MeloXApp` 里 recede 外层 `graphicsLayer`（背景页本体）；
 *  ② [meloXChromeRecedeLayer]（底部 chrome，2026-10-26 用户口径「底栏跟着背景页一起
 *     下沉缩小、相对位置不变」）。
 *
 * ⚠⚠ 这两处**必须逐字同参**：一旦其中一处单独改数值（或单独加个 smoothStep 窗口），
 *   底栏就会相对背景页漂移，而这正是本文件要修掉的那个症状。所以公式只能从这里出。
 *
 * ⛔ 需要「下沉—回弹」的是**迷你播放栏**，不是这里：那条通道在共享元素 bounds 几何里
 *   （`meloXPlayerSharedBoundsTransform` 的 `dy`）。本层（导航栏）**只**做
 *   「与背景页逐像素同参」，⛔ 别在这层加任何位移（2026-10-27 加过一次，已撤）。
 *   下面的 kdoc 抄自 `MeloXApp` 里那段历史注释，改数值前先读它。
 */

/**
 * 横向缩放比例（`f=0` → 1，`f=1` → [MeloXPlayerRecede.PageScaleX]）。
 *
 * @param f 下沉进度（= `MeloXApp.recedeFraction()`，可能与 1 的差为负 —— 关闭过冲）。
 */
internal fun meloXRecedeScaleX(f: Float): Float = lerp(1f, MeloXPlayerRecede.PageScaleX, f)

/**
 * 纵向缩放比例。
 *
 * 默认**由横向内缩反推**（`sy = 1 − (1−sx)·宽/高` ⇒ 可见内缩在 x/y 上相等，黑边才等宽）；
 * [MeloXPlayerRecede.PageScaleYOverride] 非 0 时改用它（加大纵向内缩 ⇒ 底边额外上移，
 * 解掉用户 2026-10-20 报的「背景下沉的底部几乎不上移」，且 `PageSinkDp` 一行未动）。
 *
 * ⚠ 推导要用**缩放层自己的尺寸**：`f=0` 时 `lerp` 起点恒为 1，与尺寸无关；但 `f∈(0,1)`
 *   时 `sy` 依赖 `width/height`。页面层与 chrome 层都是**满屏**尺寸（这是它们共用同一
 *   变换的前提，见 [meloXChromeRecedeLayer] 的 transformOrigin 说明），所以同一个公式
 *   在两边给出同一个值。
 */
internal fun meloXRecedeScaleY(f: Float, width: Float, height: Float): Float {
    if (width <= 0f || height <= 0f) return 1f
    val syFull = if (MeloXPlayerRecede.PageScaleYOverride > 0f) {
        MeloXPlayerRecede.PageScaleYOverride
    } else {
        1f - (1f - MeloXPlayerRecede.PageScaleX) * width / height
    }
    return lerp(1f, syFull, f)
}

/**
 * 背景页 / 底部 chrome 共用的**向下沉降位移**（px，正值 = 向下）。
 *
 * ## 为什么不直接 `PageSinkDp.dp.toPx() * f`
 * `PageSinkDp`=30dp 是在竖屏 1440×3168 上定档的固定位移；横屏时屏幕**高度**只有一半，
 * 纵向可缩余量 `(H/2)(1−sy)` 从 206px 掉到 93.6px，而位移仍是 120px
 * ⇒ 卡片底边被推出屏幕 26px，底边与圆角整段硬裁（用户 2026-10-27 报的
 * 「下半页面在打开动画时表现为截断」）。
 *
 * ⇒ 改成**按可缩余量的比例**：`(H/2)(1−sy) × PageSinkRatio`。
 *   竖屏结果 = 206 × 0.583 = 120.1px（与旧值逐像素等同 ⇒ 竖屏观感零变化）；
 *   横屏 = 93.6 × 0.583 = 54.6px（下黑边 39px，与竖屏同一百分比）。
 *
 * ## 🔴🔴 2026-11-09：**不许再乘一个 `f`**（用户报「背景页下沉收回不够丝滑」的真因）
 *
 * 本条公式曾经写成 `(H/2)(1−sy) × PageSinkRatio × f`，看起来只是「再乘一次进度」，
 * 但 `sy` 本身就是 `lerp(1, syFull, f)` ⇒ `(1−sy) = (1−syFull)·f` **已经带一个 f**
 * ⇒ 位移实际是 **∝ f²**，而缩放与压暗都是 **∝ f**。
 *
 * 后果不是「快慢不同」这么轻，而是**卡片在动画里被拉伸**。取 iQOO15 竖屏
 * （H=3168、syFull=0.87 ⇒ 余量 206.3px、峰值 120.1px），代入上下边沿：
 *
 * | f | 上边沿 (206.3f+120.1f²) | 下边沿 (120.1f²−206.3f) |
 * |---|---|---|
 * | 1.00 | 326.4 | −86.2 |
 * | 0.90 | 282.9 | −88.4 |
 * | 0.80 | 241.9 | −88.1 |
 * | 0.50 | 133.2 | −73.2 |
 * | 0.00 | 0 | 0 |
 *
 * ① **下边沿在 f∈[1, 0.86] 先向下走 2.2px 再掉头** —— 那正好是关闭起步的头 5~8 帧，
 *   肉眼就是「按下去先黏一下才往上收」。
 * ② 上半程上边沿走完 59%、下边沿只走 8% ⇒ 高度被**额外压缩**，卡片读起来像被「挤扁」
 *   而不是被「整块压下去」。
 * ⇒ 正确形态是让平移与缩放**同一个 f 的一次函数**：整条变换就是两个矩形之间的线性插值，
 *   卡片是刚体，上下边沿同速。峰值不变（120.1px），只有中途路径变均匀。
 *
 * ⚠ 副作用（刻意接受）：同一时刻的位移比旧值**更大**（f=0.5 时 60px，旧 30px）——
 *   因为旧值把「中段该走的那一半」欠到了尾段。若嫌整体压得太深，
 *   **调 [MeloXPlayerRecede.PageSinkRatio]（终点值）**，不要再动这里的 f 次数。
 *
 * ⚠ 页面层与 chrome 层**必须**都走这个函数：一处用旧固定值、另一处用比例值，
 *   底栏就会相对背景页纵向漂移（正是 `meloXChromeRecedeLayer` 要保的那条不变式）。
 *
 * @param height 本层节点高度（= 屏幕高；两层都是满屏节点）
 * @param scaleY 本次 `meloXRecedeScaleY` 的结果（**已含 f**）⇒ 余量与缩放天然同一帧
 */
internal fun meloXRecedeSinkPx(f: Float, height: Float, scaleY: Float): Float {
    if (f == 0f) return 0f
    // 尺寸未知（首帧 measure 前）：给 0，让这一帧维持恒等 —— 下一帧 height 一定有效。
    if (height <= 0f) return 0f
    // ⚠ `scaleY` 是**当前帧**的插值结果 ⇒ `1−scaleY` 已 ∝ f，**此处不得再乘 f**。
    val available = (height / 2f) * (1f - scaleY)
    return available * MeloXPlayerRecede.PageSinkRatio
}

/**
 * 底部 chrome 的「跟着背景页下沉缩小」层。
 *
 * ## 为什么必须是**满屏**的一层
 * `graphicsLayer` 默认绕**自己节点的中心**缩放。背景页那层是满屏的，中心 = 屏幕中心；
 * 要让底栏与背景页保持**逐像素**相同的相对位置（用户原话「跟背景页相对位置不变」），
 * 只能让这一层也绕**同一个点**（屏幕中心）缩放 —— 即让节点尺寸也等于屏幕尺寸，
 * 再用内部 `align` 把底栏摆到底部。**不要**把它改成 `matchParentSize` / 只包底栏本体：
 * 那样缩放中心变成底栏自己的中心（离屏幕中心约 1450px），转场期间底栏会绕自己转，
 * 与背景页错开一大截（f=1 时纵向差可达 60dp 以上）。
 *
 * 另外两边都在**同一个 lambda 里读同一个 `fraction()`**（同一条 master 曲线、
 * 同一帧求值）⇒ 缩/沉与背景页天然同拍，不存在两条 spec 错拍的可能。
 *
 * ## 为什么不会缩坏 sharedBounds 的迷你栏
 * 迷你栏（含内联那一档）确实落在这一层里，它同时是播放器外壳 `sharedBounds` 的源。
 * 但 `MeloXBottomChrome` 里那个 `AnimatedVisibility(visible = { !value })` 在**转场期间
 * 整个不组合**（`currentState` 在收起方向仍是"打开侧" ⇒ `currentlyVisible=false`），
 * 于是 morph 的两端几何都取自 `f≈0` 的录制值 —— 那一帧本层变换恰为**恒等**
 * ⇒ morph 几何与不缩时逐像素相同。
 * ⚠ 若将来把迷你栏改成"转场期间也保持组合"，这条前提就失效了 —— 那时必须把迷你栏
 *   移出本层（它是唯一需要排除的子树）。
 *
 * ## 为什么不需要 `shape` / `clip`
 * 背景页那层带系统圆角 + 裁剪，是因为它自己要收成卡片；底栏整块都在卡片**内部**
 * （f=1 时 nav 底边 2965px vs 卡片底边 3056px，边距 91px），裁不裁都看不见，
 * 少一层全屏路径裁剪反而更省。
 */
/**
 * ⛔⛔ 曾是「底栏专属前段俯冲」（2026-10-27 11:26 一版，`26dp × easeOutQuint`），
 * 已**整条删除**。
 *
 * 删除理由（用户原话）：「我说的是**迷你栏**下沉，底栏一直保持跟背景页相对位置就行了」。
 * ⇒ 导航栏（底栏）**不许有任何自己的位移**，它只做「跟背景页逐像素同参」这一件事；
 *   需要下沉的是**迷你播放栏**，那条通道在共享元素 bounds 几何里
 *   （`meloXPlayerSharedBoundsTransform` 的 `dy`，见 `MeloXPlayerTransitionSpec`）。
 * ⚠ 别再往这一层加任何位移 —— 那等于把导航栏和背景页拆开。
 */

/**
 * master 进度 → 下沉进度 `f` 的**唯一映射**。
 *
 * 🔴 2026-12-08 R95：本函数存在的理由与数值无关，是**订阅**。
 *
 * 旧实现把 `playerRootFraction`（`by` 委托 = 组合期值捕获）闭包进 `recedeFraction`
 * lambda ⇒ 那个 lambda 里读的是**普通 Float，不订阅任何 State**。于是「f 归零」这件事
 * 本身不构成失效源：绘制 lambda 会不会重跑，全看旁边有没有别的东西恰好让它失效。
 * 只要有一次刷新时机错位，某一档 `f`（例如 0.059 ⇒ scale 0.99）就会被永久留在
 * RenderNode 的 scale 上、或冻结进背板录制纹理里，直到下一次开合碰巧冲掉。
 * ⇒ 这正是「迷你栏轻微内缩（约 1%）、上拉再回来才正常」，且幅度随历次修复逐渐变小
 *   却压不干净的根。R90 加写回、R91 改屏幕映射都只治了症状。
 *
 * ⇒ 本函数接收 **progress 的当前值**；调用方必须在**绘制期**读
 *   `playerOpenProgressState.value`（State）再传进来，订阅才建立得起来。
 * ⚠ 不要把结果缓存回普通变量、也不要在组合期求值后闭包进 lambda —— 那就退回旧病。
 * ⚠ `graphicsLayer` 的 lambda 内读 State 只让**本图层**更新（改变换），不重绘内容，
 *   与 2026-12-04 被否决的「drawWithContent 每帧读 State ⇒ 每帧整屏重绘」不是一回事。
 *
 * 数值逻辑逐字搬自 `MeloXApp.recedeMasterFraction`，一个数都没改。
 */
internal fun meloXRecedeFractionOf(progress: Float): Float {
    if (MeloXSettingsRuntime.reduceMotion) return 0f
    // `visualFraction` 目前恒为 NaN（`publishVisualFraction` 无调用点），保留原回退语义。
    val visual = MeloXShellGeom.visualFraction
    val base = if (visual.isNaN()) progress else visual
    val span = (MeloXPlayerRecede.ScaleEnd - MeloXPlayerRecede.ScaleStart).takeIf { it > 0f } ?: 1f
    // ⚠ 只裁上界：关闭过冲时 f<0（页面缩放 >1、被屏裁掉）必须放行，正是回弹来源。
    return ((base - MeloXPlayerRecede.ScaleStart) / span).coerceAtMost(1f)
}

internal fun Modifier.meloXChromeRecedeLayer(progress: State<Float>): Modifier =
    graphicsLayer {
        // 绘制期读 State（不是闭包捕获的普通 Float）：f 的任何变化——含归零——都必然让
        // 本图层更新一次 ⇒ 下面的「写回恒等」结构上跑得到，不依赖外部恰好重组。
        val f = meloXRecedeFractionOf(progress.value)
        if (f == 0f) {
            // 稳态：恒等变换。显式写回 1/0 是必需的 —— 不写回就会把最后一帧的非 1
            // 缩放留在 RenderNode 上（旧实现在这里长期残留过 0.969 / 0.99）。
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
            return@graphicsLayer
        }
        scaleX = meloXRecedeScaleX(f)
        scaleY = meloXRecedeScaleY(f, size.width, size.height)
        // ⚠ 与背景页同一条沉降公式（`meloXRecedeSinkPx`）。**别在这层单独加系数或位移。**
        translationY = meloXRecedeSinkPx(f, size.height, scaleY)
        // 🔬 2026-10-27 取证：本层拿到的**节点尺寸**是「缩放中心是否等于屏幕中心」的
        //   唯一判据 —— `graphicsLayer` 默认绕节点中心缩放，只有节点尺寸 = 屏幕尺寸时
        //   才与背景页那层同中心；一旦变成 wrap/matchParent 的其它值，底栏就会绕自己
        //   中心转、与背景页错开。（历史取证结论；诊断器已于 2026-10-30 移除。）
    }

