package com.lladlam.melox.core.music.provider

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException

/**
 * 搜索链路**唯一**的「异常 → 用户可见文案」出口（2026-12-18）。
 *
 * ## 为什么要这一层
 * 搜索页此前把 `Throwable.message` 直接当错误文案渲染，于是两类垃圾都会上屏：
 *   1. 协程取消的 `LeftCompositionCancellationException`
 *      （message = "The coroutine scope left the composition"）—— 搜索 effect 以 `query` 为 key，
 *      每敲一个字都会取消上一轮，只要有人用 `runCatching` 吞掉取消，这句英文就成了「搜索失败」；
 *   2. 英文技术串：`Failed to connect to /10.0.0.1:443`、`timeout`、`unexpected end of stream`。
 *
 * 规则（顺序有意义）：
 *   · **已本地化的业务文案原样保留**（含 CJK 就认为是给用户看的，例如「音源状态已变化」）；
 *   · 网络类异常给固定中文；
 *   · 其余一律收敛到调用方给的 fallback —— **绝不把英文技术文本回显**。
 *
 * ⚠ 取消**不在这里处理**：调用方必须在进入这里之前把 `CancellationException` 原样抛出
 *   （UI 侧统一走 `com.lladlam.melox.ui.search.searchCatch`）。
 */
object SearchErrorText {

    fun of(failure: Throwable, fallback: String): String {
        val raw = failure.message?.trim().orEmpty()
        if (raw.isNotEmpty() && isLocalized(raw)) return raw
        return when (failure) {
            is SocketTimeoutException, is TimeoutException -> "连接超时，请稍后重试"
            is UnknownHostException, is ConnectException, is NoRouteToHostException ->
                "网络不可用，请检查网络后重试"
            is SSLException -> "安全连接失败，请检查系统时间或网络代理"
            is IOException -> "网络请求失败，请检查网络后重试"
            else -> fallback
        }
    }

    /** 至少含一个 CJK 字符 ⇒ 认定是给人看的文案。 */
    private fun isLocalized(text: String): Boolean = text.any { c ->
        val code = c.code
        code in 0x3000..0x303F || code in 0x3400..0x9FFF || code in 0xF900..0xFAFF || code in 0xFF00..0xFFEF
    }
}
