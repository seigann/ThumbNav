package dev.thumbnav.app.gesture

import kotlin.math.abs
import kotlin.math.hypot

data class DpOffset(val x: Float, val y: Float) {
    companion object {
        val Zero = DpOffset(0f, 0f)
    }
}

enum class Direction { LEFT, RIGHT, UP, DOWN }

enum class GesturePhase { IDLE, PRESSED, SWIPING, DRAGGING, COMMITTED }

data class GestureState(
    val phase: GesturePhase,
    val direction: Direction?,
    val offsetDp: DpOffset,
    val nextDeadlineMs: Long?,
)

sealed interface GestureEvent {
    object OpenMenu : GestureEvent
    data class Swipe(val direction: Direction) : GestureEvent
    object HoldUp : GestureEvent
    data class Place(val offsetDp: DpOffset) : GestureEvent
}

data class GestureUpdate(val state: GestureState, val event: GestureEvent? = null)

/**
 * Tracks one captured pointer on a single thread. All times use the same monotonic clock.
 * Every move and up carries the pointer displacement from down in screen-aligned dp.
 * Deliver samples in order, including the final up coordinates, and schedule tick at
 * state.nextDeadlineMs. Cancel the scheduled callback when the deadline changes or is cleared.
 * Only tick can unlock dragging or commit a hold. Dispatch each returned event once.
 * Call cancel on capture loss, focus loss, rotation, or overlay teardown.
 */
class GestureTracker {
    private var phase = GesturePhase.IDLE
    private var direction: Direction? = null
    private var deadlineMs: Long? = null
    private var lastTimeMs = Long.MIN_VALUE
    private var pointer = DpOffset.Zero
    private var holdAnchor = DpOffset.Zero
    private var dragOrigin = DpOffset.Zero
    private var enabledSwipes = emptySet<Direction>()
    private var holdUpEnabled = false

    /** Pass enabled bindings for this touch. An empty swipe set still allows tap and drag. */
    fun down(timeMs: Long, enabledSwipes: Set<Direction>, holdUpEnabled: Boolean): GestureUpdate {
        if (phase != GesturePhase.IDLE || timeMs < lastTimeMs) return update()
        lastTimeMs = timeMs
        this.enabledSwipes = enabledSwipes.toSet()
        this.holdUpEnabled = holdUpEnabled
        phase = GesturePhase.PRESSED
        pointer = DpOffset.Zero
        deadlineMs = timeMs + DRAG_DELAY_MS
        return update()
    }

    fun move(timeMs: Long, dxDp: Float, dyDp: Float): GestureUpdate {
        if (acceptTime(timeMs)) trackPosition(timeMs, DpOffset(dxDp, dyDp))
        return update()
    }

    fun up(timeMs: Long, dxDp: Float, dyDp: Float): GestureUpdate {
        if (!acceptTime(timeMs)) return update()
        trackPosition(timeMs, DpOffset(dxDp, dyDp))
        val event = when (phase) {
            GesturePhase.PRESSED -> GestureEvent.OpenMenu
            GesturePhase.SWIPING -> direction?.takeIf { it in enabledSwipes }?.let { GestureEvent.Swipe(it) }
            GesturePhase.DRAGGING -> GestureEvent.Place(dragOffset())
            GesturePhase.COMMITTED, GesturePhase.IDLE -> null
        }
        reset()
        return update(event)
    }

    fun tick(timeMs: Long): GestureUpdate {
        val deadline = deadlineMs ?: return update()
        if (timeMs < deadline || !acceptTime(timeMs)) return update()

        deadlineMs = null
        if (phase == GesturePhase.PRESSED) {
            dragOrigin = pointer
            phase = GesturePhase.DRAGGING
            return update()
        }
        phase = GesturePhase.COMMITTED
        direction = null
        return update(GestureEvent.HoldUp)
    }

    fun cancel(): GestureUpdate {
        reset()
        return update()
    }

    private fun acceptTime(timeMs: Long): Boolean {
        if (phase == GesturePhase.IDLE || timeMs < lastTimeMs) return false
        lastTimeMs = timeMs
        return true
    }

    private fun trackPosition(timeMs: Long, next: DpOffset) {
        if (phase == GesturePhase.COMMITTED) return
        pointer = next
        if (phase == GesturePhase.DRAGGING) return
        if (phase == GesturePhase.PRESSED) {
            if (hypot(next.x, next.y) < TAP_SLOP_DP) return
            phase = GesturePhase.SWIPING
            deadlineMs = null
        }

        direction = classify(next)
        if (direction != Direction.UP || !holdUpEnabled) {
            deadlineMs = null
        } else if (deadlineMs == null || hypot(next.x - holdAnchor.x, next.y - holdAnchor.y) > HOLD_SLOP_DP) {
            holdAnchor = next
            deadlineMs = timeMs + HOLD_DELAY_MS
        }
    }

    private fun classify(offset: DpOffset): Direction? {
        val x = abs(offset.x)
        val y = abs(offset.y)
        return when {
            x >= HORIZONTAL_THRESHOLD_DP && x > AXIS_RATIO * y ->
                if (offset.x < 0f) Direction.LEFT else Direction.RIGHT
            y >= VERTICAL_THRESHOLD_DP && y > AXIS_RATIO * x ->
                if (offset.y < 0f) Direction.UP else Direction.DOWN
            else -> null
        }
    }

    private fun reset() {
        phase = GesturePhase.IDLE
        direction = null
        deadlineMs = null
    }

    private fun dragOffset() = DpOffset(pointer.x - dragOrigin.x, pointer.y - dragOrigin.y)

    private fun update(event: GestureEvent? = null): GestureUpdate {
        val offset = when (phase) {
            GesturePhase.SWIPING -> {
                val scale = 32f / (hypot(pointer.x, pointer.y) + 34f)
                DpOffset(pointer.x * scale, pointer.y * scale)
            }
            GesturePhase.DRAGGING -> dragOffset()
            else -> DpOffset.Zero
        }
        return GestureUpdate(GestureState(phase, direction, offset, deadlineMs), event)
    }

    private companion object {
        const val TAP_SLOP_DP = 8f
        const val HORIZONTAL_THRESHOLD_DP = 28f
        const val VERTICAL_THRESHOLD_DP = 30f
        const val AXIS_RATIO = 1.15f
        const val HOLD_SLOP_DP = 2f
        const val HOLD_DELAY_MS = 350L
        const val DRAG_DELAY_MS = 500L
    }
}
