package com.lladlam.melox.core.music.provider

import kotlinx.coroutines.CancellationException

/** Null is a valid selected value; only NotSelected allows a compatibility reader to run. */
internal sealed interface SelectedCatalogRead<out T> {
    object NotSelected : SelectedCatalogRead<Nothing>
    object Stale : SelectedCatalogRead<Nothing>
    object Failed : SelectedCatalogRead<Nothing>
    class Value<T>(val value: T) : SelectedCatalogRead<T>
}

internal suspend fun <T> selectedCatalogRead(current: () -> Boolean, call: suspend () -> T): SelectedCatalogRead<T> {
    if (!current()) return SelectedCatalogRead.Stale
    return try {
        val result = call()
        if (current()) SelectedCatalogRead.Value(result) else SelectedCatalogRead.Stale
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (current()) SelectedCatalogRead.Failed else SelectedCatalogRead.Stale
    }
}

internal suspend fun <T> SelectedCatalogRead<T>.orCompatibility(read: suspend () -> T): T = when (this) {
    SelectedCatalogRead.NotSelected -> read()
    SelectedCatalogRead.Stale -> error("音源或账号已切换，请刷新")
    SelectedCatalogRead.Failed -> error("已选择的音源插件不可用或读取失败")
    is SelectedCatalogRead.Value -> value
}
