package com.evertrail.gymcoach.capture

/** Total time the user gets to step back and get into position before capture starts. */
const val SCAN_COUNTDOWN_MS = 3000L

/**
 * Big number to show during the pre-capture countdown: 3, then 2, then 1.
 * Returns null once the countdown has finished (capture should start),
 * so callers never render a 0 or negative number.
 */
fun scanCountdownNumber(elapsedMs: Long, totalMs: Long = SCAN_COUNTDOWN_MS): Int? {
    if (elapsedMs >= totalMs) return null
    val remainingMs = totalMs - elapsedMs.coerceAtLeast(0L)
    return ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, 3)
}

/** 0f..1f progress through the countdown, for the progress bar. */
fun scanCountdownProgress(elapsedMs: Long, totalMs: Long = SCAN_COUNTDOWN_MS): Float =
    (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
