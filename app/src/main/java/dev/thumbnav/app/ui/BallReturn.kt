package dev.thumbnav.app.ui

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

internal const val BallReturnMillis = 300f

/** Positive pull extends the lobe. Negative pull compresses the ball along the swipe axis. */
internal fun ballReturnPull(initial: Float, elapsedMs: Float): Float {
    val time = elapsedMs.coerceIn(0f, BallReturnMillis)
    val phase = time * .031f
    val tail = ((BallReturnMillis - time) / 52f).coerceAtMost(1f)
    return initial * exp(-time * .015f) * (cos(phase) + (.015f / .031f) * sin(phase)) * tail
}
