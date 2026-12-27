/*
 * 卡片展开（「点封面 -> 详情页」）的共享几何。
 *
 * 2026-12-16: 从 `ui/library/LibraryScreen.kt` 抽出，供 Apple Music（Sonify）外观的
 * 首页 / 资料库入口复用。语义与实现**逐字未改**：
 *   - [meloXCardExpandFrame]: 窗口 = lerp(源卡矩形 -> 整屏)，封面 = 整页等比缩放后的裁剪；
 *   - [drawMeloXCardExpandContent]: 只做「本帧画不画」的门控；
 *   - [MeloXCardExpandWindowShapeCache]: `graphicsLayer.shape` 的 6 维量化实例缓存。
 * 不要在绘制 / 图层更新阶段 new 对象（每帧 GC => 掉帧），一律复用可变实例。
 */
package com.lladlam.melox.ui.animation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.lladlam.melox.ui.player.MeloSmoothCornerShape
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * `0..1` 之外夹住，内部走 `3t² − 2t³`（smoothstep，两端一阶导为 0）。
 *
 * 用在圆角半径的补间上：线性插值在起手与交棒两处各有一个折点，肉眼读作
 * 「先顿一下 → 突然开始变圆 → 到一半又定住」。
 */
internal fun smoothStep01(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * 卡片展开的逐帧输出。
 *
 * ⚠ 可变实例复用、零分配：这段在绘制与图层更新阶段逐帧跑，在这里 new 对象
 *   等于每帧给 GC 喂垃圾，120Hz 上直接变成掉帧。
 */
internal class MeloXCardExpandFrame {
    /** 本帧画不画。false ⇒ 屏幕上原样留着源卡（尺寸未量到 / hero 未回报 / 位图未解码）。 */
    var visible = false
    /** 已铺平（`e ≥ 1` 或没有起点）⇒ 不裁剪、不变换。 */
    var settled = true
    var winLeft = 0f
    var winTop = 0f
    var winWidth = 0f
    var winHeight = 0f
    var cornerPx = 0f
    var smoothing = 1f
    var scale = 1f
    /** X/Y 两轴各自的缩放。常规路径 = scale（等比）；降级路径 = 窗口宽高比（往源卡形状变形）。 */
    var scaleX = 1f
    var scaleY = 1f
    var offsetX = 0f
    var offsetY = 0f
    /**
     * 本帧整页内容的不透明度（1 = 不透明）。
     *
     * 只有**降级路径**（封面不在可见区，见 [meloXCardExpandFrame] 的 `heroVisible`）会用到：
     * 那条路没有「封面 → 源卡」的几何对应物，只能靠交叉淡化收尾。
     */
    var contentAlpha = 1f
    /** 本帧走的是「整页缩小 + 交叉淡化」的降级路径（封面不在可见区）。 */
    var fallback = false
}

/**
 * 卡片展开的逐帧几何（**屏幕坐标系**，已减去本页 root 原点）。
 *
 * 由 [drawMeloXCardExpandContent]（只负责内容门控）和详情页根上的 `graphicsLayer`
 * （只负责内容的等比变换）**共用同一份计算**。⚠ 一旦写成两套公式，任何一次微调都会让
 * 「窗口」和「窗口里的内容」错开 —— 那正是「展开起点错位 172px」的旧病。
 *
 * ## 三条矩形，各自单调插值（2026-11-09 第三版）
 * 1. **窗口** `lerp(源卡矩形 → 整屏)`：**原地撑满**。尺寸 920×696 → 1260×2800（4 倍），
 *    位移只占其中一小段 ⇒ 观感是「卡片长大」，不是「方块平移」。
 * 2. **封面** `lerp(源卡封面 → hero)`：窗口里那张封面从卡片位置归位到 header。
 *    由整页等比缩放实现（`scale = max(宽比, 高比)`，与列表卡 `ContentScale.Crop` 同语义）。
 * 3. 页面内容**不单独做 alpha / 位移**：窗口边缘扫过去就是「页面被揭示」。
 *    淡入会把这段读成「页面边缩边透明、底下的卡再淡入」= 交叉淡化，那就不是一镜到底了。
 *
 * ### 为什么窗口不能绑成封面矩形（前两版的两个坑）
 * ① 窗口 `lerp(源卡 → 整屏)` + 内容按最终尺寸 ⇒ 源卡在首页偏下半屏，正好压在详情页
 *    「播放按钮 / 歌单名」那一带，小窗口里糊着一颗播放按钮 ⇒ 用户 11-09「露馅了」。
 * ② 于是把窗口钉成封面矩形 ⇒ 窗口随封面**向上平移 1141px** 而尺寸只涨 6%，
 *    看起来就是一个几乎不变大的方块在往上飘、到位后才「张窗」⇒ 用户 11-09「实现方法太差」。
 * 现在的解药是**让窗口自己长大**（尺寸涨 4 倍盖过位移），同时靠第 2 条的整页缩放
 * 保证早期窗口里仍然只有封面。
 *
 * ### 凸性保证「封面永远在窗口内」
 * 两条矩形起点相同（= 源卡封面），终点是「整屏 ⊇ hero」，且共用同一个 `e` ⇒
 * `封面(e) ⊆ 窗口(e)` 对任意 `e ∈ [0,1]` 恒成立（矩形分量线性插值的凸性）。
 * 所以封面永远不会被窗口裁掉一条边 —— 这是「窗口」和「封面」可以解耦的前提。
 *
 * `e = 0` 时窗口 920×696、封面缩放后 920×920 ⇒ 居中裁掉上下各 112px，**恰好等于源卡
 * 封面本来就裁掉的那部分**，所以首帧窗口里的画面是源卡封面本身（逐像素，不是「差不多」）。
 *
 * 圆角：前段保持源卡圆角（这时它还是卡片），`e > 0.16` 起才长到系统屏幕圆角；
 * 末 20% 把超椭圆平滑度收到 0，`e >= 1` 当帧掉裁剪 ⇒ 直角（可见的四角由硬件屏幕圆角遮罩
 * 负责），落定那一帧零跳变。
 *
 * ⚠ 可变实例复用、零分配：这段在绘制阶段逐帧跑，在绘制里 new 对象等于每帧给 GC 喂垃圾。
 */
internal fun meloXCardExpandFrame(
    out: MeloXCardExpandFrame,
    e: Float,
    start: Rect,
    rootOrigin: Offset,
    rootSize: IntSize,
    hero: Rect,
    heroArtworkReady: Boolean,
    startCornerPx: Float,
    midCornerPx: Float,
    /**
     * 封面此刻是否还在可见区里。
     *
     * 🔴 2026-12-16（用户定案）：详情页**上滑到封面已经滚走**时，返回动画不再假装
     *   「封面能收回到源卡」—— 那条路只能把窗口对准一个屏幕外的矩形，读起来是乱的。
     *   2026-12-17 起改为降级收回（用户第 4 版设计）：内容 **1:1 按窗口裁切**、窗口
     *   从整屏往源卡矩形收（**长宽等比缩、尾段纵向加速**，见 [MeloXFallbackTailE]）、
     *   圆角 屏幕圆角→封面圆角、页内容按歌单主题色渐隐，半途源卡贴着窗口顶边出现
     *   并归位（见 [meloXFallbackCardFrame]）。
     *   ⚠ 展开方向不受影响（详情页刚打开时列表在顶部，封面一定可见）。
     */
    heroVisible: Boolean = true,
): MeloXCardExpandFrame {
    out.visible = false
    out.settled = true
    out.scale = 1f
    out.scaleX = 1f
    out.scaleY = 1f
    out.offsetX = 0f
    out.offsetY = 0f
    out.cornerPx = 0f
    out.smoothing = 0f
    out.contentAlpha = 1f
    out.fallback = false
    val w = rootSize.width.toFloat()
    val h = rootSize.height.toFloat()
    out.winLeft = 0f
    out.winTop = 0f
    out.winWidth = w
    out.winHeight = h
    // 首帧还没量到本页尺寸 / 稳定态：整页直接画，不裁剪、不变换。
    if (w <= 0f || h <= 0f || e >= 1f || start.width <= 0f) return out
    out.settled = false

    // 源卡封面在本页局部坐标里的矩形（start 是 root 坐标）。
    val sL = start.left - rootOrigin.x
    val sT = start.top - rootOrigin.y

    // ── 降级路径：封面已滚出可见区（2026-12-17 用户新设计）───────────────────
    //   ① 歌单页**按内容裁切**：内容 1:1 不动（不缩放、不位移），圆角矩形窗口像取景框
    //      一样从整屏往源卡封面矩形收（e=1 → 整屏；e=0 → 源卡封面矩形）；
    //   ② 圆角：系统屏幕圆角（e=1）→ 源卡封面圆角（e=0），复用打开动画同一条曲线；
    //   ③ 页内容按歌单主题色渐隐淡化（遮罩 alpha 由 `meloXFallbackVeilAlpha` 给出，
    //      绘制在 `drawWithContent` 里，跟窗口一起被裁剪 / 淡出）；
    //   ④ 尾端（e ≤ 0.15）窗口整体淡出，交给「贴着窗口顶边出现并归位」的源卡
    //      （见 [meloXFallbackCardFrame] 与宿主侧的飞行卡层）。
    // ⚠ 这条路径**不依赖 hero / heroArtworkReady**：封面都看不见了，等它没有意义。
    if (!heroVisible) {
        out.fallback = true
        out.winLeft = lerp(sL, 0f, e)
        out.winWidth = lerp(start.width, w, e)
        // 🔴 2026-12-17 用户：窗口**长宽等比缩小**（不是内容等比）——
        //   前段宽高同比例缩（高 = 宽 × 屏幕高宽比，框保持屏幕形状一起收），
        //   尾段纵向收得比横向快，补齐到源卡高度，保证 e=0 时与源卡同时到位。
        //   （之前「上下先不动、最后才收」读作竖窄条，用户否掉。）
        val aspectH = out.winWidth * (h / w)
        val tail = smoothStep01(e / MeloXFallbackTailE)
        out.winHeight = lerp(start.height, aspectH, tail)
        // 顶边与横向同一条 e：窗口从整屏平滑缩向源卡位置，不抖。
        out.winTop = lerp(sT, 0f, e)
        // 内容 1:1：窗口只是裁剪框，不缩放、不位移。
        out.scale = 1f
        out.scaleX = 1f
        out.scaleY = 1f
        out.offsetX = 0f
        out.offsetY = 0f
        // 圆角与打开动画逐字同曲线：前段源卡圆角，后段长到屏幕圆角；
        // 末段平滑度收到 0，与「掉裁剪那一帧」零跳变同拍。
        val cornerT = smoothStep01((e - 0.10f) / 0.80f)
        out.cornerPx = lerp(startCornerPx, max(startCornerPx, midCornerPx), cornerT)
        out.smoothing = 1f - smoothStep01((e - 0.70f) / 0.30f)
        out.cornerPx = out.cornerPx.coerceIn(0f, minOf(out.winWidth, out.winHeight) * 0.5f)
        // 尾端渐隐：窗口缩到源卡封面矩形前整体淡出。
        out.contentAlpha = smoothStep01(e / 0.15f)
        out.visible = true
        return out
    }

    // hero 还没回报（Rect.Zero）或位图还没就绪：先不画，底下原样留着源卡。
    if (!heroArtworkReady || hero.width <= 1f || hero.height <= 1f) return out

    // 全部换到本页局部坐标（start / hero 都是 composition root 坐标系）。
    val hL = hero.left - rootOrigin.x
    val hT = hero.top - rootOrigin.y
    val hW = hero.width
    val hH = hero.height

    // `e` 已经由 host 的 `meloXPageCornerSpec()`（临界阻尼形状）缓动过，这里不再套曲线：
    //   再 smoothstep 一次 = 起步更慢、中段更冲，和整页推入也不同拍了。
    // 时间轴实测（350ms）：35ms→23%、100ms→62%、175ms→90%、350ms→100% —— 前段撑开、
    // 末端收尾，正是「卡片长大」该有的节奏。

    // ── ① 窗口：源卡矩形 → 整屏，**单调撑满**。
    // 与封面矩形解耦，是这一版和前两版唯一的、也是根本的区别：
    // 窗口的尺寸从 920×696 涨到 1260×2800（4 倍），位移只占其中一小段 ⇒ 读成「长大」。
    // 老版把窗口钉死成封面矩形，于是 4 倍的增长全被压成「平移 1141px」= 方块飞。
    out.winLeft = lerp(sL, 0f, e)
    out.winTop = lerp(sT, 0f, e)
    out.winWidth = lerp(start.width, w, e)
    out.winHeight = lerp(start.height, h, e)

    // ── ② 封面：源卡封面矩形 → header 里的 hero，整页等比缩放让它正好铺满这条矩形。
    val cL = lerp(sL, hL, e)
    val cT = lerp(sT, hT, e)
    val cW = lerp(start.width, hW, e)
    val cH = lerp(start.height, hH, e)

    // 等比倍数取 max ⇒ 封面盖满目标矩形且永不变形；多出来的一轴由窗口居中裁掉。
    // ⚠ 与列表卡 `ContentScale.Crop` 同一语义：`e = 0` 时窗口 920×696、封面缩放后
    //   920×920 ⇒ 裁掉上下各 112px，**恰好等于源卡封面本来就裁掉的那部分**，
    //   所以首帧窗口里的画面就是源卡封面本身（逐像素，不是「差不多」）。
    val scale = max(cW / hW, cH / hH).coerceIn(0.05f, 8f)
    // 封面在**页面局部坐标**里被居中裁到目标矩形后，左上角落在哪里。
    val cropL = hL + (hW - cW / scale) * 0.5f
    val cropT = hT + (hH - cH / scale) * 0.5f
    out.scale = scale
    out.scaleX = scale
    out.scaleY = scale
    // layer 以 (0,0) 为 pivot：p 画在 p*scale + offset ⇒ 让 crop 左上角落到 (cL, cT)。
    out.offsetX = cL - cropL * scale
    out.offsetY = cT - cropT * scale

    // ── ③ 圆角：前段保持源卡圆角（卡片还是卡片），后段才长到系统屏幕圆角。
    // 若一开始就跟着 e 长，中段「1400px 高的窗口配 30dp 圆角」会显得比首尾都生硬。
    // 激活窗口 [0.16,0.88] → [0.10,0.90]（2026-11-09 用户第 5 条诉求）：
    //   前 16% 完全静止，在 e 已被临界阻尼拉起时会被读成「窗口在动、圆角定住」的
    //   顿挫起步；提前到 10% —— 此刻窗口仅涨 ~10%（920→1012px），14dp 源卡圆角
    //   没有任何可感知差异，但两通道的起跑线对了。收尾延到 90%，与 ④ 的收尾错开
    //   不到一拍，末段不再单帧抢跑。
    val cornerT = smoothStep01((e - 0.10f) / 0.80f)
    out.cornerPx = lerp(startCornerPx, max(startCornerPx, midCornerPx), cornerT)
    // 末段把超椭圆平滑度收到 0：轮廓退化成与硬件屏幕圆角同族的正圆弧，
    // ⇒ `e = 1` 掉裁剪那一帧零跳变。
    // 窗口 [0.80,0.20] → [0.70,0.30]：0.2 宽 smoothstep 的收尾速率峰值（1.5/0.2=7.5/s）
    // 是圆角通道（1.5/0.72≈2/s）的 3.6 倍 —— 末尾「突然变了什么」的突兀感正来自这里；
    // 拉到 0.3（峰值 5/s）后，0.70 处先导段 smoothstep(0.157) 只走 ~6% 退化量，
    // 观感仍是「末段才退化成正圆弧」，但速率峰已与窗口末端减速同拍。
    out.smoothing = 1f - smoothStep01((e - 0.70f) / 0.30f)
    out.cornerPx = out.cornerPx.coerceIn(0f, minOf(out.winWidth, out.winHeight) * 0.5f)
    out.visible = true
    return out
}

/**
 * 降级收回（封面已滚出可见区）时页内容「化进歌单主题色」的遮罩强度。
 *
 * e = 1（整屏详情）→ 0；e ≥ 0.70 完全不遮；e ≤ 0.25 完全盖成歌单底色。
 * 与 [meloXCardExpandFrame] 的降级分支、以及页内 `drawWithContent` 里那层主题色
 * 遮罩是同一份公式的唯一来源 —— 不要在调用点另写一条。
 */
internal fun meloXFallbackVeilAlpha(e: Float): Float =
    1f - smoothStep01((e - 0.25f) / 0.45f)

/**
 * 降级收回时「源卡」出场的展开进度阈值：e 从 1 降到该值（约半途）时源卡出现，
 * 贴在收缩窗口的顶边上方 / 顶边处，随后跟着窗口继续缩小，最后归位到首页原格。
 */
internal const val MeloXFallbackCardRevealE = 0.55f

/**
 * 降级收回时**尾段纵向加速收拢**的展开进度阈值：e ≥ 该值时窗口高按「等比高度」走
 * （高 = 宽 × 屏幕高宽比，框保持屏幕形状一起缩）；e < 该值后纵向收得比横向快，
 * 补齐到源卡高度，保证 e=0 时与源卡同时到位。用户 2026-12-17：
 * 「保持当前长宽等比缩小，收尾时上下收得比两边快，不是一开始上下就慢缩」。
 */
internal const val MeloXFallbackTailE = 0.35f

/** 源卡刚出现时的放大倍数（之后插值缩回 1，读作「跟着继续缩小」）。 */
internal const val MeloXFallbackCardRevealScale = 1.28f

/** [meloXFallbackCardFrame] 的逐帧输出（零分配复用，同 [MeloXCardExpandFrame]）。 */
internal class MeloXFallbackCardFrame {
    /** 本帧是否画这张源卡（e 在 (0, RevealE] 内）。 */
    var active = false
    /** 源卡左上角（**root 坐标**）。 */
    var left = 0f
    var top = 0f
    /** 统一缩放（1 = 首页原位尺寸）。 */
    var scale = 1f
    /** 不透明度（刚出现那几帧淡入）。 */
    var alpha = 0f
}

/**
 * 降级收回（封面已滚走）时「源卡接回」的逐帧几何（**root 坐标**）。
 *
 * 用户定案（2026-12-17）：
 *   - 圆角矩形窗口从整屏往源卡位置收时，**半途**（e ≤ [MeloXFallbackCardRevealE]）
 *     源卡出现，**紧贴着窗口顶边**（卡顶边 = 窗口顶边、水平居中于窗口，初始放大
 *     [MeloXFallbackCardRevealScale]）；
 *   - 之后跟着窗口继续缩小，矩形位置 / 尺寸连续插值回**首页里它自己的整卡矩形**
 *     （[home]），e = 0 时精确落在原位（逐像素对齐，宿主同帧把真卡放回来）；
 *   - 全程屏幕上只允许一张源卡：首页列表里那张整卡由宿主隐藏，落定同帧交接。
 *
 * 窗口公式与 [meloXCardExpandFrame] 的降级分支**逐字同源**（内容 1:1 裁切）：
 * `winLeft = lerp(start.left, 0, e)`、`winTop = lerp(start.top, 0, e)`、
 * `winWidth = lerp(start.width, rootWidth, e)`。改了一边必须同步另一边。
 *
 * @param e 展开进度（1 = 整屏详情，0 = 已回到首页）
 * @param start 源卡**封面**矩形（root 坐标，点击时记录）
 * @param home 源卡**整卡**矩形（root 坐标，点击时记录）
 * @param rootWidth 根容器宽（px）
 */
internal fun meloXFallbackCardFrame(
    out: MeloXFallbackCardFrame,
    e: Float,
    start: Rect,
    home: Rect,
    rootWidth: Float,
): MeloXFallbackCardFrame {
    out.active = false
    out.alpha = 0f
    out.scale = 1f
    // e == 0 也保持 active：这一帧飞卡与真卡矩形精确重合，交给同帧切回。
    if (e < 0f || e > MeloXFallbackCardRevealE) return out
    if (start.width <= 1f || home.width <= 1f || home.height <= 1f || rootWidth <= 1f) return out
    val p = ((MeloXFallbackCardRevealE - e) / MeloXFallbackCardRevealE).coerceIn(0f, 1f)
    val t = smoothStep01(p)
    val s0 = MeloXFallbackCardRevealScale
    // 窗口公式与 [meloXCardExpandFrame] 的降级分支**逐字同源**（横向 / 顶边都按 e）。
    val winLeft = lerp(start.left, 0f, e)
    val winTop = lerp(start.top, 0f, e)
    val winWidth = lerp(start.width, rootWidth, e)
    // 🔴 2026-12-17 用户：「源卡上边要死死贴着窗口上边、距离窗口左右两边等距」。
    //   飞行卡画的是**整卡**（CollectionCard 带 8dp 内边距 / Sonify 无内边距），
    //   而窗口对齐的是**封面**矩形 ⇒ 直接让整卡 left/top 贴窗口会差一个内边距，
    //   途中因两条插值不同源也不居中。正确做法：先把「封面」钉到窗口
    //   （顶边贴齐 + 水平居中），再按封面在整卡内的固定偏移反推整卡 left/top ——
    //   全程逐帧严格贴合；e = 0 时封面 = 窗口 = start，整卡自动落回 home，不再需要尾端修正。
    val s = lerp(s0, 1f, t)
    val coverOffsetX = start.left - home.left   // 封面在整卡内的左偏移（px，> 0）
    val coverOffsetY = start.top - home.top     // 封面在整卡内的上偏移（px，> 0）
    val coverW = start.width * s
    val coverLeft = winLeft + (winWidth - coverW) * 0.5f   // 封面水平居中于窗口 ⇒ 左右等距
    val coverTop = winTop                                   // 封面顶边贴窗口顶边
    out.left = coverLeft - coverOffsetX * s
    out.top = coverTop - coverOffsetY * s
    out.scale = s
    // 2026-12-17 用户：「源卡也要渐显」。原来只在 p < 0.12（≈30ms）里淡入，肉眼读作突然出现。
    //   延到 p < 0.55（e 0.55→0.25，≈136ms），与歌单页主题色渐隐（veil 到 e=0.25 盖满）同步。
    //   ⚠ 渐显期间（alpha < 1）首页原卡封面必须保持隐藏：宿主侧 `sourceArtworkHiddenKey`
    //     用 `expandWindowAway = e > 0.001` 判，覆盖 e∈(0, 0.55] 整段飞行，直到 e=0 落定
    //     同帧才恢复 ⇒ 不会出现「半透明飞卡 + 实心原卡封面」两张同图。
    out.alpha = smoothStep01(p / 0.55f)
    out.active = true
    return out
}

/**
 * 「首页歌单卡 → 全屏详情」的展开 / 收回绘制。语义只有一条（2026-11-08 用户定稿）：
 *
 * **从源卡那个矩形长出来，又收回到同一个矩形去。**
 *
 * - **窗口**：`lerp(源卡矩形 → 整屏)`，**原地撑满**（见 [meloXCardExpandFrame]）。
 *   前两版把窗口钉成封面矩形，等于把一个 4 倍的增长压成一次 1141px 的平移 ——
 *   看上去是「小方块往上飘」，用户 11-09 直接否掉。
 *   **轮廓用平滑圆角**（[MeloSmoothCornerShape]，Lamé n=2.5 + 尺寸补偿）——与迷你栏
 *   / 播放页外壳**同一套圆角系统、同一曲率**（2026-11-08 用户要求「参考迷你栏打开动画
 *   中使用的圆角系统，保持一致的曲率与比例」）。⚠ 不能用 `RoundRect`：正圆弧的曲率
 *   在切点处从 0 跳到 1/R，是「直线突然开始拐」那道硬边；超椭圆 n=2.5 的切点曲率 → 0，
 *   且补偿后对角切深 = 同半径正圆弧（见 [MeloXSmoothCorner.spanFactor]）。
 *   ⚠ `start` 是**未裁剪**的封面矩形（见 `boundsInRootUnclipped`），所以它完全可能
 *   **伸出屏幕外**：首页横向列表里第二张卡本来就只露一半。这时窗口的右/下边一开始就在
 *   屏幕外，右边的圆角自然也看不见 —— 这是对的，卡片本来就延伸到屏幕外，不该在屏幕
 *   边缘凭空画出一条圆角边。⚠ 不要为此把窗口 clamp 到屏幕内：那会在屏幕边缘切出一条
 *   一段圆弧的缺口（卡片本体并没有在那里结束）。
 * - **内容**：整页按封面锚点等比缩放 + 位移，让封面正好铺满「lerp(源卡封面 → hero)」
 *   那条矩形（窗口比它大，多出来的部分就是页面背景 / 之后露出的标题与按钮）。
 *   `e = 0` 首帧窗口正好等于源卡封面矩形、里面正好是同一块裁切，`e = 1` 精确落回整页。
 * - **封面**：就是本页自己的 hero（**不要**再加根浮层飞行卡）。它随整页缩放一起动，
 *   窗口边缘裁掉的就是 `ContentScale.Crop` 该裁的部分；独立飞行卡会和页面里真实的
 *   hero 同时可见 ⇒ 两张封面叠着滑（2026-11-09 第二版就是这么穿帮的）。
 * - **稳定态**（`e ≥ 1` 或还没量到尺寸）不裁剪、不变换，直接画（零额外开销）。
 *
 * ⚠ 整页**不做 alpha 淡入淡出**：淡出会让返回的最后一段变成「页面边缩边变透明、
 *   底下的卡片再淡入」，本质是一次交叉淡化，看上去就不是「收回那张卡」。
 *
 * 裁剪在**屏幕坐标系**里做（先裁后变换），所以圆角半径就是屏幕上的可见半径；
 * 旧实现把半径除以平均缩放，非等比时会被拉成椭圆角（用户报「圆角顶出屏幕 / 漏缝」）。
 *
 * ## 这里的职责边界
 * 只做**窗口裁剪**；等比缩放 / 位移由详情页根上的 `graphicsLayer` 施加
 * （同一份 [meloXCardExpandFrame]，见调用处）。
 *
 * ⚠⚠ **不要把 `withTransform { translate + scale }` 加回这里**（2026-11-08 撤掉）。
 *   那是 canvas 矩阵：`drawContent()` 每帧都要把整页 Compose 绘制逻辑重跑一遍
 *   （状态读取、`Brush`/shader 构建、`TextBlob` 查找，全在 RenderThread 上），
 *   120Hz 的 8.33ms 预算直接被顶穿 —— 实测掉帧尖峰 17 / 32 / 41ms（掉 1 / 4 / 5 个 vsync），
 *   用户口径「怎么卡卡的」。搬到 `graphicsLayer` 之后，内容的 display list 只在自身
 *   变化时重录一次，动画期间只更新 `scaleX/scaleY/translationX/translationY` 四个属性。
 *
 * ## 2026-11-10 迁移：canvas `clipPath` → `graphicsLayer.shape`
 * 裁剪迁到外层 `graphicsLayer`：`shape = 窗口轮廓`（RenderNode 硬件 outline，经
 * [MeloXCardExpandWindowShapeCache] 6 维量化缓存），`clip = true`。RenderNode 会在
 * 裁剪结果上应用 scale/translate —— 与旧 `clipPath`（先裁后变换）**逐像素一致**。
 * 底层不再跑软件路径蒙版，gfxinfo 的 `Slow issue draw` / `SW Path Mask` 消失。
 */
internal fun ContentDrawScope.drawMeloXCardExpandContent(frame: MeloXCardExpandFrame) {
    // settled：直接画整页；!visible：不画（屏幕原样保留源卡）。中间态照常画，
    // 由外层 graphicsLayer 的 shape 裁剪成窗口。
    if (frame.settled || frame.visible) drawContent()
}

/**
 * 展开窗口的裁剪轮廓（`graphicsLayer.shape` 用，2026-11-10 迁移）。
 *
 * 一个真正的 [Shape]：`createOutline` 返回**带位移**的窗口轮廓
 * （本地坐标 `(left, top, left+width, top+height)`，由 [meloXCardExpandFrame] 直接给出），
 * 而不是铺满整个 layer 的圆角矩形 —— 这正是「窗口在页面中间长大」的裁剪。
 *
 * ⚠ 与 `clipPath` 顺序一致性：同一 `graphicsLayer` 的变换矩阵 M 是仿射双射，
 * `M(内容 ∩ 窗口) = M(内容) ∩ M(窗口)` ⇒ 先裁后变换 ≡ 变换后裁，逐像素一致；
 * 不需要也**不应当**对窗口坐标 / 半径除 scale（除过就错位了）。
 */
internal class MeloXCardExpandWindowShape(
    private val cornerPx: Float,
    private val smoothing: Float,
    private val left: Float,
    private val top: Float,
    private val width: Float,
    private val height: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): Outline {
        val rect = Rect(left, top, left + width, top + height)
        // 直角（corner 尚未激活 / 尺寸过小）：矩形 outline —— RenderNode 硬件快路径。
        if (cornerPx <= 0.5f || width <= 0.5f || height <= 0.5f) {
            return Outline.Rectangle(rect)
        }
        // 平滑圆角：复用 MeloSmoothCornerShape（Lamé n=2.5，与迷你栏/播放页同一套
        // 圆角系统），把轮廓平移到窗口位移（outline 在路径对象里，addPath 叠位移）。
        val base = MeloSmoothCornerShape(
            radiusPx = cornerPx,
            smoothing = smoothing,
        ).outline(Size(width, height), layoutDirection)
        if (base is Outline.Generic) {
            val path = Path()
            path.addPath(base.path, Offset(left, top))
            return Outline.Generic(path)
        }
        return Outline.Rectangle(rect)
    }
}

/**
 * 展开窗口裁剪 Shape 的**逐帧缓存**（2026-11-10 迁移：canvas `clipPath` → `graphicsLayer.shape`）。
 *
 * 2026-11-09 的初版缓存只量化 corner / smoothing / 尺寸，但轮廓仍被
 * `path.addPath(outline.path, Offset(winLeft, winTop))` 叠上逐帧位移 ⇒
 * 完整裁剪路径（含位置）每帧都是新对象，Skia / RenderNode 的 clip 身份每帧变化，
 * 遮罩缓存永远 miss —— gfxinfo 实测 Slow issue draw 仍 44。
 *
 * 本版把**位移也量化进缓存键**（6 维，0.5px / 1/32 步长），量化值未变时返回**同一个
 * [Shape] 实例** ⇒ `graphicsLayer.shape` 赋值同一对象，RenderNode 判定 outline 未变、
 * 复用已有 mask / 硬件裁剪状态。动画首尾的「准静止拍」与中段缓速帧命中率高。
 */
internal class MeloXCardExpandWindowShapeCache {
    private var lastCorner = Float.NaN
    private var lastSmoothing = Float.NaN
    private var lastLeft = Float.NaN
    private var lastTop = Float.NaN
    private var lastWidth = Float.NaN
    private var lastHeight = Float.NaN
    private var cached: Shape? = null

    /**
     * @param left/top/width/height 窗口在**页面局部坐标**（= 层本地坐标），直接用
     *    [meloXCardExpandFrame] 的输出，零换算。
     */
    fun shapeFor(
        cornerPx: Float,
        smoothing: Float,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ): Shape {
        val qc = (cornerPx * 2f).roundToInt() * 0.5f
        val qs = (smoothing * 32f).roundToInt() / 32f
        val ql = (left * 2f).roundToInt() * 0.5f
        val qt = (top * 2f).roundToInt() * 0.5f
        val qw = (width * 2f).roundToInt() * 0.5f
        val qh = (height * 2f).roundToInt() * 0.5f
        val hit = cached
        if (hit != null &&
            lastCorner == qc && lastSmoothing == qs && lastLeft == ql && lastTop == qt &&
            lastWidth == qw && lastHeight == qh
        ) {
            return hit
        }
        lastCorner = qc
        lastSmoothing = qs
        lastLeft = ql
        lastTop = qt
        lastWidth = qw
        lastHeight = qh
        val created = MeloXCardExpandWindowShape(qc, qs, ql, qt, qw, qh)
        cached = created
        return created
    }
}
