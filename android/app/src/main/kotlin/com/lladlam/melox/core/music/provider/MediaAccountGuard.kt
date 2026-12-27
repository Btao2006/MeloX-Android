package com.lladlam.melox.core.music.provider

/** Two distinct modes. A linked selection without an eligible/current lease never tries guest. */
internal fun <L> bindMediaAccountGuard(
    hasSelection: Boolean, unlinked: (() -> () -> Boolean)?,
    lease: () -> L?, current: (L) -> Boolean, matches: ((L) -> Boolean)?,
): (() -> Boolean)? {
    if (!hasSelection) return unlinked?.invoke()
    if (matches == null) return null
    val bound = lease() ?: return null
    return { current(bound) && matches(bound) }
}
