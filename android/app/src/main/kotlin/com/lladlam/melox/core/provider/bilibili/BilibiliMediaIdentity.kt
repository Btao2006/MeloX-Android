package com.lladlam.melox.core.provider.bilibili

internal fun parseBilibiliMediaIdentity(value: String): Pair<String, Long>? {
    val separator = value.lastIndexOf(':')
    if (separator <= 0) return null
    return value.substring(0, separator) to (value.substring(separator + 1).toLongOrNull() ?: return null)
}
