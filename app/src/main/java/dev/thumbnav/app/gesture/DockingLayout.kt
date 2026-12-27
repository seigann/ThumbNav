package dev.thumbnav.app.gesture

data class DockingBounds(val left: Float, val right: Float, val top: Float, val bottom: Float) {
    fun clamp(center: DpOffset) = DpOffset(
        center.x.coerceIn(left, right),
        center.y.coerceIn(top, bottom),
    )
}

data class DockedPosition(val centerDp: DpOffset, val xFraction: Float, val yFraction: Float)

data class StashPosition(val operationCenterDp: DpOffset, val idleCenterDp: DpOffset)

/**
 * Geometry in dp from the overlay's safe top-left corner. Supply the full screen
 * bounds in the same coordinates when the safe rectangle is inset. Margin fractions
 * refer to the full screen. Saved center fractions used by restore and settle refer
 * to the safe rectangle. Recreate this layout when the viewport, touch size or
 * orientation-specific margins change.
 */
class DockingLayout(
    private val widthDp: Float,
    private val heightDp: Float,
    touchDiameterDp: Float,
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
    extraClearanceDp: Float = 2f,
    private val screenBoundsDp: DockingBounds = DockingBounds(0f, widthDp, 0f, heightDp),
) {
    enum class StashEdge { PHYSICAL, VIRTUAL }

    init {
        require(widthDp.isFinite() && widthDp > 0f)
        require(heightDp.isFinite() && heightDp > 0f)
        require(touchDiameterDp.isFinite() && touchDiameterDp > 0f)
        require(extraClearanceDp.isFinite() && extraClearanceDp >= 0f)
        require(screenBoundsDp.left.isFinite() && screenBoundsDp.left <= 0f)
        require(screenBoundsDp.right.isFinite() && screenBoundsDp.right >= widthDp)
        require(screenBoundsDp.top.isFinite() && screenBoundsDp.top <= 0f)
        require(screenBoundsDp.bottom.isFinite() && screenBoundsDp.bottom >= heightDp)
    }

    private val clearanceDp = touchDiameterDp / 2f + extraClearanceDp

    val bounds = DockingBounds(
        left = safeCenter(widthDp, marginCenter(screenBoundsDp.left, screenBoundsDp.right, left)),
        right = safeCenter(widthDp, marginCenter(screenBoundsDp.right, screenBoundsDp.left, right)),
        top = safeCenter(heightDp, marginCenter(screenBoundsDp.top, screenBoundsDp.bottom, top)),
        bottom = safeCenter(heightDp, marginCenter(screenBoundsDp.bottom, screenBoundsDp.top, bottom)),
    )

    fun restore(xFraction: Float, yFraction: Float): DpOffset =
        bounds.clamp(DpOffset(xFraction * widthDp, yFraction * heightDp))

    /** Keep the ball inside the allowed rectangle while the pointer is captured. */
    fun drag(anchor: DpOffset, offsetDp: DpOffset): DpOffset =
        bounds.clamp(DpOffset(anchor.x + offsetDp.x, anchor.y + offsetDp.y))

    /** Return the clamped operation center and fractions to save after a drag. */
    fun settle(center: DpOffset): DockedPosition {
        val clamped = bounds.clamp(center)
        return DockedPosition(clamped, clamped.x / widthDp, clamped.y / heightDp)
    }

    /**
     * Resolve the idle display/touch center and the operation center to restore on down.
     * Physical stashing uses the screen bounds supplied to this layout.
     * Keep the operation center for drag and persistence. Use raw-pointer deltas from the
     * captured down so restoring the center does not add displacement to that touch.
     */
    fun stash(
        operationCenter: DpOffset,
        pinned: Boolean,
        stashEdge: StashEdge,
        visualDiameterDp: Float,
    ): StashPosition {
        val anchor = bounds.clamp(operationCenter)
        if (pinned) return StashPosition(anchor, anchor)
        val idleX = when (stashEdge) {
            StashEdge.VIRTUAL -> nearSide(anchor.x, bounds.left, bounds.right)
            StashEdge.PHYSICAL -> {
                require(visualDiameterDp.isFinite() && visualDiameterDp > 0f)
                val left = screenBoundsDp.left
                val right = screenBoundsDp.right
                val inset = (visualDiameterDp * 0.18f).coerceAtMost((right - left) / 2f)
                if (nearSide(anchor.x, left, right) == left) {
                    left + inset
                } else {
                    right - inset
                }
            }
        }
        return StashPosition(anchor, DpOffset(idleX, anchor.y))
    }

    private fun nearSide(x: Float, left: Float, right: Float) =
        if (x < left + (right - left) / 2f) left else right

    private fun marginCenter(edge: Float, opposite: Float, fraction: Float): Float {
        require(fraction.isFinite())
        return edge + (opposite - edge) * fraction.coerceIn(0f, 0.35f)
    }

    private fun safeCenter(sizeDp: Float, center: Float): Float {
        val clearance = clearanceDp.coerceAtMost(sizeDp / 2f)
        return center.coerceIn(clearance, sizeDp - clearance)
    }
}
