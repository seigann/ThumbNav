package dev.thumbnav.app.platform

import dev.thumbnav.app.gesture.DockingLayout
import dev.thumbnav.app.gesture.DpOffset
import dev.thumbnav.app.gesture.GestureEvent
import dev.thumbnav.app.gesture.GestureTracker
import dev.thumbnav.app.model.DefaultPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BallWindowLayoutTest {
    @Test
    fun sameSideDropRecentersTouchEvenWithoutAnAnimation() {
        val layout = docking(snap = true)
        val anchor = layout.restore(0.9f, 0.75f)
        val tracker = GestureTracker()
        tracker.down(0, emptySet(), false)
        tracker.tick(500)
        val move = tracker.move(580, 0f, -136f)
        val endpoint = layout.drag(anchor, move.state.offsetDp)
        val dragging = frames(endpoint, anchor)
        assertEquals(374, dragging.touch.centerY2() / 2 - dragging.artwork.centerY2() / 2)

        val event = tracker.up(600, 0f, -136f).event as GestureEvent.Place
        val target = layout.settle(layout.drag(anchor, event.offsetDp)).centerDp
        var released = dragging
        assertNull(beginBallSnap(endpoint, target) { released = frames(it) })
        assertAligned(released)
        assertEquals(dragging.artwork, released.artwork)
        assertEquals(dragging.touch.size, released.touch.size)
    }

    @Test
    fun crossingScreenAlignsBothWindowsBeforeAndThroughoutSnapAndNextDrag() {
        val layout = docking(snap = true)
        val anchor = layout.restore(0.9f, 0.75f)
        val endpoint = layout.drag(anchor, DpOffset(-390f, -260f))
        val target = layout.settle(endpoint).centerDp
        val snap = requireNotNull(beginBallSnap(endpoint, target) { assertAligned(frames(it)) })
        for (fraction in listOf(0f, 0.3f, 0.65f, 1f)) assertAligned(frames(snap.at(fraction)))
        assertEquals(target, snap.at(1f))

        val nextAnchor = snap.at(1f)
        val next = layout.drag(nextAnchor, DpOffset(0f, 175f))
        val nextTarget = layout.settle(next).centerDp
        assertNull(beginBallSnap(next, nextTarget) { assertAligned(frames(it)) })
    }

    @Test
    fun freePlacementAndCancelledDragReturnInputToTheEffectiveCenter() {
        val layout = docking(snap = false)
        val home = layout.restore(0.6f, 0.7f)
        val tracker = GestureTracker()
        tracker.down(0, emptySet(), false)
        tracker.tick(500)
        val move = tracker.move(550, -130f, -260f)
        val endpoint = layout.drag(home, move.state.offsetDp)
        assertFalse(frames(endpoint, home).touch.centerY2() == frames(endpoint, home).artwork.centerY2())
        assertNull(tracker.cancel().event)
        assertNull(tracker.up(570, -130f, -260f).event)
        assertAligned(frames(home))

        val freeTarget = layout.settle(endpoint).centerDp
        assertNull(beginBallSnap(endpoint, freeTarget) { assertAligned(frames(it)) })
    }

    @Test
    fun viewportAndOrientationChangesKeepCentersAlignedWithDifferentInsets() {
        val point = docking(snap = true).restore(0.9f, 0.57f)
        val differentInsets = ballWindowFrames(point, null, 2.6875f, 19, 47, 60)
        assertAligned(differentInsets)
        val landscape = DockingLayout(1080f, 670f, 60f, 0.1f, 0.1f, 0.08f, 0.08f, true)
            .restore(0.9f, 0.62f)
        assertAligned(ballWindowFrames(landscape, null, 2.6875f, 42, 3, 60))
    }

    @Test
    fun previousDropWritebackDoesNotTakeOverASecondDropOrOverrideNewLayout() {
        val baseline = DefaultPrefs.portrait
        val earlierDrop = baseline.copy(y = 0.55f)
        val newerDrop = DpOffset(baseline.x, 0.36f)
        assertTrue(isDragPositionWriteback(true, newerDrop, baseline, earlierDrop))
        assertTrue(isDragPositionWriteback(true, newerDrop, earlierDrop, baseline.copy(y = newerDrop.y)))
        assertFalse(isDragPositionWriteback(false, newerDrop, baseline, earlierDrop))
        assertFalse(isDragPositionWriteback(true, newerDrop, baseline, earlierDrop.copy(snap = false)))
        assertFalse(isDragPositionWriteback(true, null, baseline, earlierDrop))
    }

    private fun docking(snap: Boolean) = DockingLayout(690f, 1050f, 60f, 0.1f, 0.1f, 0.06f, 0.06f, snap)

    private fun frames(center: DpOffset, anchor: DpOffset? = null) =
        ballWindowFrames(center, anchor, 2.75f, 0, 0, 60)

    private fun assertAligned(frames: BallWindowFrames) {
        assertEquals(frames.artwork.left * 2 + frames.artwork.size, frames.touch.left * 2 + frames.touch.size)
        assertEquals(frames.artwork.centerY2(), frames.touch.centerY2())
    }

    private fun BallWindowFrame.centerY2() = top * 2 + size
}
