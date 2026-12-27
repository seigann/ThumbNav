package dev.thumbnav.app.platform

import dev.thumbnav.app.gesture.DpOffset
import dev.thumbnav.app.model.Placement
import kotlin.math.roundToInt

internal data class BallWindowFrame(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right get() = left + width
    val bottom get() = top + height

    fun clippedToDisplayRightAndLeft(displayWidthPx: Int): BallWindowFrame {
        val clippedLeft = left.coerceAtLeast(0)
        val clippedRight = right.coerceAtMost(displayWidthPx)
        return copy(left = clippedLeft, width = clippedRight - clippedLeft)
    }
}

internal data class BallWindowFrames(val artwork: BallWindowFrame, val touch: BallWindowFrame)

internal fun ballWindowFrames(
    center: DpOffset,
    capturedDragOrigin: DpOffset?,
    density: Float,
    safeOffsetX: Int,
    safeOffsetY: Int,
    touchDp: Int,
    displayWidthPx: Int,
): BallWindowFrames {
    val touchSize = (touchDp * density).roundToInt().coerceAtLeast(1)
    // Equal pixel padding on both sides preserves the same center after rounding.
    val artworkSize = touchSize + 2 * (40 * density).roundToInt()
    fun frame(position: DpOffset, size: Int) = BallWindowFrame(
        safeOffsetX + (position.x * density).roundToInt() - size / 2,
        safeOffsetY + (position.y * density).roundToInt() - size / 2,
        size,
        size,
    )
    val touch = frame(capturedDragOrigin ?: center, touchSize)
    // Keep the art centered for physical-edge stash. Clip only the touch window so Android
    // cannot fit the entire original touch rectangle back into the display.
    return BallWindowFrames(frame(center, artworkSize), touch.clippedToDisplayRightAndLeft(displayWidthPx))
}

internal data class BallTravel(val start: DpOffset, val target: DpOffset) {
    fun at(fraction: Float): DpOffset {
        if (fraction >= 1f) return target
        return DpOffset(
            start.x + (target.x - start.x) * fraction,
            start.y + (target.y - start.y) * fraction,
        )
    }
}

internal fun isDragPositionWriteback(
    sameViewportAndTouchSize: Boolean,
    pendingPosition: DpOffset?,
    previous: Placement?,
    incoming: Placement,
): Boolean = sameViewportAndTouchSize && pendingPosition != null &&
    previous != null && incoming.copy(x = previous.x, y = previous.y).hasSameAnchorLayout(previous)

internal fun Placement.hasSameAnchorLayout(other: Placement): Boolean =
    copy(pinned = other.pinned, stashEdge = other.stashEdge) == other
