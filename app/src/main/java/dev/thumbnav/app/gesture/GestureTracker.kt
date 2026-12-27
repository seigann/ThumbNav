package dev.thumbnav.app.gesture

import kotlin.math.abs
import kotlin.math.hypot

data class DpOffset(val x: Float, val y: Float) {
    companion object {
        val Zero = DpOffset(0f, 0f)
    }
}

enum class Direction { LEFT, RIGHT, UP, DOWN }

enum class GesturePhase { IDLE, PRESSED, SWIPING, DRAGGING }

data class GestureState(
    val phase: GesturePhase,
    val direction: Direction?,
    val offsetDp: DpOffset,
    val nextDeadlineMs: Long?,
)

sealed interface GestureEvent {
    object OpenMenu : GestureEvent
    data class Swipe(val direction: Direction) : GestureEvent
    object DoubleTap : GestureEvent
    data class Place(val offsetDp: DpOffset) : GestureEvent
}

data class GestureUpdate(val state: GestureState, val event: GestureEvent? = null)

/**
 * Tracks one captured pointer on a single thread. All times use the same monotonic clock.
 * Every move and up carries the pointer displacement from down in screen-aligned dp.
 * Deliver samples in order, including the final up coordinates, and schedule tick at
 * state.nextDeadlineMs, even in IDLE with no captured pointer. Replace or remove the
 * callback when the deadline changes. Dispatch each returned event once.
 * Call cancel on capture loss, focus loss, rotation, binding changes, or overlay teardown.
 */
class GestureTracker {
    private var phase = GesturePhase.IDLE
    private var direction: Direction? = null
    private var dragDeadlineMs: Long? = null
    private var firstTapDeadlineMs: Long? = null
    private var secondTap = false
    private var lastTimeMs = Long.MIN_VALUE
    private var pointer = DpOffset.Zero
    private var dragOrigin = DpOffset.Zero
    private var enabledSwipes = emptySet<Direction>()

    /**
     * Pass only available bindings. A second down at the deadline qualifies if processed
     * before a due tick. A late down commits the pending menu and leaves the tracker idle.
     */
    fun down(timeMs: Long, enabledSwipes: Set<Direction>, doubleTapEnabled: Boolean): GestureUpdate {
        if (phase != GesturePhase.IDLE || timeMs < lastTimeMs) return update()
        lastTimeMs = timeMs
        val pending = if (doubleTapEnabled) firstTapDeadlineMs else null
        if (pending != null && timeMs > pending) {
            reset()
            return update(GestureEvent.OpenMenu)
        }
        secondTap = pending != null
        firstTapDeadlineMs = if (doubleTapEnabled && !secondTap) timeMs + DOUBLE_TAP_WINDOW_MS else null
        this.enabledSwipes = enabledSwipes.toSet()
        phase = GesturePhase.PRESSED
        pointer = DpOffset.Zero
        dragDeadlineMs = timeMs + DRAG_DELAY_MS
        return update()
    }

    fun move(timeMs: Long, dxDp: Float, dyDp: Float): GestureUpdate {
        if (acceptPointerTime(timeMs)) {
            unlockDragIfDue(timeMs)
            trackPosition(DpOffset(dxDp, dyDp))
        }
        return update()
    }

    fun up(timeMs: Long, dxDp: Float, dyDp: Float): GestureUpdate {
        if (!acceptPointerTime(timeMs)) return update()
        unlockDragIfDue(timeMs)
        trackPosition(DpOffset(dxDp, dyDp))
        val pending = firstTapDeadlineMs?.takeIf { phase == GesturePhase.PRESSED && timeMs < it }
        val event = when (phase) {
            GesturePhase.PRESSED -> when {
                secondTap -> GestureEvent.DoubleTap
                pending == null -> GestureEvent.OpenMenu
                else -> null
            }
            GesturePhase.SWIPING -> direction?.takeIf { it in enabledSwipes }?.let { GestureEvent.Swipe(it) }
            GesturePhase.DRAGGING -> GestureEvent.Place(dragOffset())
            GesturePhase.IDLE -> null
        }
        reset()
        firstTapDeadlineMs = pending
        return update(event)
    }

    fun tick(timeMs: Long): GestureUpdate {
        val deadline = nextDeadlineMs() ?: return update()
        if (timeMs < deadline || timeMs < lastTimeMs) return update()
        lastTimeMs = timeMs
        if (phase == GesturePhase.IDLE) {
            reset()
            return update(GestureEvent.OpenMenu)
        }
        unlockDragIfDue(timeMs)
        return update()
    }

    fun cancel(): GestureUpdate {
        reset()
        return update()
    }

    private fun acceptPointerTime(timeMs: Long): Boolean {
        if (phase == GesturePhase.IDLE || timeMs < lastTimeMs) return false
        lastTimeMs = timeMs
        return true
    }

    private fun unlockDragIfDue(timeMs: Long) {
        val deadline = dragDeadlineMs ?: return
        if (timeMs < deadline) return
        // If input arrives before the timer callback, unlock from the last known pointer.
        dragOrigin = pointer
        phase = GesturePhase.DRAGGING
        dragDeadlineMs = null
        firstTapDeadlineMs = null
    }

    private fun trackPosition(next: DpOffset) {
        pointer = next
        if (phase == GesturePhase.DRAGGING) return
        if (phase == GesturePhase.PRESSED) {
            if (hypot(next.x, next.y) < TAP_SLOP_DP) return
            phase = GesturePhase.SWIPING
            dragDeadlineMs = null
            firstTapDeadlineMs = null
        }

        direction = classify(next)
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
        dragDeadlineMs = null
        firstTapDeadlineMs = null
        secondTap = false
    }

    private fun nextDeadlineMs() = if (phase == GesturePhase.IDLE) firstTapDeadlineMs else dragDeadlineMs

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
        return GestureUpdate(GestureState(phase, direction, offset, nextDeadlineMs()), event)
    }

    private companion object {
        const val TAP_SLOP_DP = 8f
        const val HORIZONTAL_THRESHOLD_DP = 28f
        const val VERTICAL_THRESHOLD_DP = 30f
        const val AXIS_RATIO = 1.15f
        const val DOUBLE_TAP_WINDOW_MS = 250L
        const val DRAG_DELAY_MS = 500L
    }
}
