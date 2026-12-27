package com.lladlam.melox.core.download

import kotlinx.coroutines.CancellationException

/**
 * Retry once from zero only after losing a selected plugin route while the original
 * legacy Jellyfin session still exists. Ordinary transport errors keep their original result.
 */
internal fun shouldRestartJellyfinDownload(
    failure: Exception,
    alreadyNative: Boolean,
    selectedPluginCurrent: (() -> Boolean)?,
    sameSession: () -> Boolean,
): Boolean = failure !is CancellationException && !alreadyNative && selectedPluginCurrent != null &&
    sameSession() && !selectedPluginCurrent()
