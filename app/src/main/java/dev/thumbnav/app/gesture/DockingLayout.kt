package dev.thumbnav.app.gesture

data class DockingBounds(val left: Float, val right: Float, val top: Float, val bottom: Float) {
    fun clamp(center: DpOffset) = DpOffset(
        center.x.coerceIn(left, right),
        center.y.coerceIn(top, bottom),
    )
}

data class DockedPosition(val centerDp: DpOffset, val xFraction: Float, val yFraction: Float)

/**
 * Geometry for the current overlay rectangle, in dp from its top-left corner.
 * Use the matching orientation's saved fractions and recreate this layout when
 * the rectangle, touch size, or settings change. Margins are center distances,
 * limited to 0–35% along each axis before enforcing touch clearance.
 */
class DockingLayout(
    private val widthDp: Float,
    private val heightDp: Float,
    touchDiameterDp: Float,
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
    private val snap: Boolean,
    extraClearanceDp: Float = 2f,
) {
    init {
        require(widthDp.isFinite() && widthDp > 0f)
        require(heightDp.isFinite() && heightDp > 0f)
        require(touchDiameterDp.isFinite() && touchDiameterDp > 0f)
        require(extraClearanceDp.isFinite() && extraClearanceDp >= 0f)
    }

    private val clearanceDp = touchDiameterDp / 2f + extraClearanceDp

    val bounds = DockingBounds(
        left = inset(widthDp, left),
        right = widthDp - inset(widthDp, right),
        top = inset(heightDp, top),
        bottom = heightDp - inset(heightDp, bottom),
    )

    fun restore(xFraction: Float, yFraction: Float): DpOffset =
        settle(DpOffset(xFraction * widthDp, yFraction * heightDp)).centerDp

    /** Keep the ball inside the allowed rectangle while the pointer is captured. */
    fun drag(anchor: DpOffset, offsetDp: DpOffset): DpOffset =
        bounds.clamp(DpOffset(anchor.x + offsetDp.x, anchor.y + offsetDp.y))

    /** Apply horizontal snap on release, then return the center and fractions to save. */
    fun settle(center: DpOffset): DockedPosition {
        val clamped = bounds.clamp(center)
        val x = if (!snap) {
            clamped.x
        } else if (clamped.x < bounds.left + (bounds.right - bounds.left) / 2f) {
            bounds.left
        } else {
            bounds.right
        }
        return DockedPosition(DpOffset(x, clamped.y), x / widthDp, clamped.y / heightDp)
    }

    private fun inset(sizeDp: Float, fraction: Float): Float {
        require(fraction.isFinite())
        // If the viewport is too small for the requested clearance, center on this axis.
        return maxOf(clearanceDp, sizeDp * fraction.coerceIn(0f, 0.35f)).coerceAtMost(sizeDp / 2f)
    }
}
