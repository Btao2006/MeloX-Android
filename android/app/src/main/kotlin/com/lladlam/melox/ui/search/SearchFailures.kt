package com.lladlam.melox.ui.search

import com.lladlam.melox.core.music.provider.SearchErrorText
import kotlinx.coroutines.CancellationException

/**
 * 搜索请求的**唯一**执行入口（2026-12-18）。
 *
 * 取代散落的 `runCatching { ... }`：`runCatching` 会把 `CancellationException` 也收进
 * `Result.failure`，于是「上一轮被取消」会被当成「搜索失败」渲染出来 —— 这正是
 * `The coroutine scope left the composition` 出现在搜索页红字里的原因
 * （搜索 effect 以 `query` 为 key，每敲一个字都会取消上一轮）。
 *
 * 这里立两条不可绕过的规则：
 *   1. **取消原样抛出**（`CancellationException` 一律 `throw`，绝不当失败）；
 *   2. 其它异常的 `message` 已经过 [SearchErrorText] 分类，调用方**不需要**再判断类型，
 *      直接 `error = it.message` 就是给用户看的中文。
 *
 * ⚠ `Error`（OOM / StackOverflow）不捕获，照旧向上抛。
 */
internal suspend fun <T> searchCatch(fallback: String, block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(SearchRequestFailure(fallback, failure))
    }

/** [searchCatch] 的失败载体：`message` 已是可上屏文案，`cause` 保留原始异常供日志/诊断。 */
internal class SearchRequestFailure(
    fallback: String,
    override val cause: Throwable,
) : Exception(SearchErrorText.of(cause, fallback), cause)
