package dev.thumbnav.app.platform

import dev.thumbnav.app.gesture.DpOffset
import dev.thumbnav.app.model.Placement
import kotlin.math.roundToInt

internal data class BallWindowFrame(val left: Int, val top: Int, val size: Int)

internal data class BallWindowFrames(val artwork: BallWindowFrame, val touch: BallWindowFrame)

internal fun ballWindowFrames(
    center: DpOffset,
    capturedDragOrigin: DpOffset?,
    density: Float,
    safeOffsetX: Int,
    safeOffsetY: Int,
    touchDp: Int,
): BallWindowFrames {
    val touchSize = (touchDp * density).roundToInt().coerceAtLeast(1)
    // Equal pixel padding on both sides preserves the same center after rounding.
    val artworkSize = touchSize + 2 * (40 * density).roundToInt()
    fun frame(position: DpOffset, size: Int) = BallWindowFrame(
        safeOffsetX + (position.x * density).roundToInt() - size / 2,
        safeOffsetY + (position.y * density).roundToInt() - size / 2,
        size,
    )
    return BallWindowFrames(frame(center, artworkSize), frame(capturedDragOrigin ?: center, touchSize))
}

internal data class BallSnap(val start: DpOffset, val target: DpOffset) {
    fun at(fraction: Float): DpOffset {
        if (fraction >= 1f) return target
        return DpOffset(
            start.x + (target.x - start.x) * fraction,
            start.y + (target.y - start.y) * fraction,
        )
    }
}

/** Release the input anchor in the current frame, even when no animation is needed. */
internal fun beginBallSnap(
    current: DpOffset,
    target: DpOffset,
    place: (DpOffset) -> Unit,
): BallSnap? {
    place(current)
    return if (current == target) null else BallSnap(current, target)
}

internal fun isDragPositionWriteback(
    sameViewportAndTouchSize: Boolean,
    pendingPosition: DpOffset?,
    previous: Placement?,
    incoming: Placement,
): Boolean = sameViewportAndTouchSize && pendingPosition != null &&
    incoming.copy(x = 0f, y = 0f) == previous?.copy(x = 0f, y = 0f)
