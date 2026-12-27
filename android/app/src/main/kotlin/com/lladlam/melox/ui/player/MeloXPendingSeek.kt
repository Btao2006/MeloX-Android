package com.lladlam.melox.ui.player

internal data class MeloXPendingSeek(
    val mediaId: String?,
    val targetMs: Long,
    val requestedRealtimeMs: Long,
)

internal data class MeloXResolvedPosition(val positionMs: Long, val settled: Boolean)

internal const val MeloXSeekSettleTimeoutMs = 2_500L
private const val MeloXSeekToleranceMs = 800L

/**
 * Reconciles a polled controller position with the last UI seek. While the
 * controller still reports a position far from the seek target, the target is
 * kept; once the reported clock lands near it (or the timeout passes, or the
 * track changes) the reported value wins again.
 */
internal fun resolveSeekAwarePositionMs(
    seek: MeloXPendingSeek?,
    mediaId: String?,
    reportedMs: Long,
    nowRealtimeMs: Long,
): MeloXResolvedPosition {
    val reported = reportedMs.coerceAtLeast(0L)
    if (seek == null || seek.mediaId != mediaId) return MeloXResolvedPosition(reported, settled = true)
    val elapsed = (nowRealtimeMs - seek.requestedRealtimeMs).coerceAtLeast(0L)
    val nearTarget = reported >= seek.targetMs - MeloXSeekToleranceMs &&
        reported <= seek.targetMs + elapsed + MeloXSeekToleranceMs
    if (nearTarget || elapsed >= MeloXSeekSettleTimeoutMs) return MeloXResolvedPosition(reported, settled = true)
    return MeloXResolvedPosition(seek.targetMs, settled = false)
}

// An unknown timeline duration must not erase a known duration, or borrow one
// from another song. The deck and controller can change items a callback apart.
internal fun stableSongDuration(deck: Long?, controller: Long, previous: Long, metadata: Long): Long =
    deck?.takeIf { it > 0L } ?: controller.takeIf { it > 0L }
    ?: previous.takeIf { it > 0L } ?: metadata.coerceAtLeast(0L)
