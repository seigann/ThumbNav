package dev.thumbnav.app.platform

import dev.thumbnav.app.gesture.Direction
import dev.thumbnav.app.gesture.DockingBounds
import dev.thumbnav.app.gesture.DockingLayout
import dev.thumbnav.app.gesture.DpOffset
import dev.thumbnav.app.gesture.GestureEvent
import dev.thumbnav.app.gesture.GestureTracker
import dev.thumbnav.app.model.DefaultPrefs
import dev.thumbnav.app.model.StashEdge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BallWindowLayoutTest {
    @Test
    fun sameSideDropRecentersTouchEvenWithoutAnAnimation() {
        val layout = docking()
        val anchor = layout.restore(0.9f, 0.75f)
        val tracker = GestureTracker()
        tracker.down(0, emptySet(), false)
        tracker.tick(500)
        val move = tracker.move(580, 0f, -136f)
        val endpoint = layout.drag(anchor, move.state.offsetDp)
        val dragging = frames(endpoint, anchor)
        assertEquals(374, dragging.touch.centerY2() / 2 - dragging.artwork.centerY2() / 2)

        val event = tracker.up(600, 0f, -136f).event as GestureEvent.Place
        val released = frames(layout.settle(layout.drag(anchor, event.offsetDp)).centerDp)
        assertAligned(released)
        assertEquals(dragging.artwork, released.artwork)
        assertEquals(dragging.touch.width, released.touch.width)
    }

    @Test
    fun crossSideDropAndVirtualStashKeepBothWindowsAligned() {
        val layout = docking()
        val home = layout.restore(0.9f, 0.75f)
        val target = layout.settle(layout.drag(home, DpOffset(-390f, -260f))).centerDp
        assertAligned(frames(target))
        val stash = layout.stash(target, false, DockingLayout.StashEdge.VIRTUAL, 46f)
        assertEquals(target, stash.operationCenterDp)
        assertEquals(layout.bounds.left, stash.idleCenterDp.x, 0f)
        val travel = BallTravel(target, stash.idleCenterDp)
        for (fraction in listOf(0f, 0.3f, 0.65f, 1f)) assertAligned(frames(travel.at(fraction)))
        assertAligned(frames(stash.operationCenterDp))
    }

    @Test
    fun cancelledDragReturnsInputToTheOperationCenter() {
        val layout = docking()
        val home = layout.restore(0.9f, 0.75f)
        val tracker = GestureTracker()
        tracker.down(0, emptySet(), false)
        tracker.tick(500)
        val move = tracker.move(550, -390f, -260f)
        val endpoint = layout.drag(home, move.state.offsetDp)
        assertFalse(frames(endpoint, home).touch.centerY2() == frames(endpoint, home).artwork.centerY2())
        assertNull(tracker.cancel().event)
        assertNull(tracker.up(570, -390f, -260f).event)
        assertAligned(frames(home))
    }

    @Test
    fun physicalEdgeClipsTouchWithoutRecenteringArtworkForAllTouchSizes() {
        val density = 2.75f
        val screenWidth = 1900
        val inset = 38
        for (touchDp in listOf(52, 60, 80)) {
            val widthDp = (screenWidth - 2 * inset) / density
            val layout = DockingLayout(
                widthDp, 1050f, touchDp.toFloat(), 0.1f, 0.1f, 0.06f, 0.06f,
                screenBoundsDp = DockingBounds(-inset / density, (screenWidth - inset) / density, 0f, 1050f),
            )
            for ((fractionX, physicalCenter) in listOf(0.3f to 20, 0.7f to screenWidth - 20)) {
                val home = layout.restore(fractionX, 0.45f)
                val stash = layout.stash(home, false, DockingLayout.StashEdge.PHYSICAL, 40f)
                val edge = stash.idleCenterDp
                val slide = BallTravel(home, edge)
                for (fraction in listOf(0f, 0.3f, 0.65f, 0.95f, 1f)) {
                    val frames = ballWindowFrames(
                        slide.at(fraction), null, density, inset, 47, touchDp, screenWidth,
                    )
                    val art = frames.artwork
                    val touch = frames.touch
                    val x = art.left + art.width / 2
                    val unclippedLeft = x - touch.height / 2
                    assertEquals(unclippedLeft.coerceAtLeast(0), touch.left)
                    assertEquals((unclippedLeft + touch.height).coerceAtMost(screenWidth), touch.right)
                    assertEquals(art.centerY2(), touch.centerY2())
                    assertTrue(x in touch.left until touch.right)
                }
                val stashed = ballWindowFrames(edge, null, density, inset, 47, touchDp, screenWidth)
                assertTrue(stashed.touch.width < stashed.touch.height)
                assertEquals(physicalCenter, stashed.artwork.left + stashed.artwork.width / 2)
                val restored = ballWindowFrames(home, null, density, inset, 47, touchDp, screenWidth)
                assertAligned(restored)
            }
        }
    }

    @Test
    fun restoringStashedArtworkKeepsTheOriginalScreenPointerForTheFirstSwipe() {
        val layout = docking()
        val home = layout.restore(0.65f, 0.55f)
        val stash = layout.stash(home, false, DockingLayout.StashEdge.PHYSICAL, 46f)
        val rawDown = frames(stash.idleCenterDp).touch.right - 6f
        val tracker = GestureTracker()
        tracker.down(0, setOf(Direction.LEFT, Direction.RIGHT), true)
        val relocated = frames(stash.operationCenterDp)
        assertAligned(relocated)
        assertTrue(relocated.touch.right < rawDown)
        val rawUp = rawDown - 100f
        assertEquals(GestureEvent.Swipe(Direction.LEFT), tracker.up(120, (rawUp - rawDown) / 2.75f, 0f).event)
    }

    @Test
    fun viewportAndOrientationChangesKeepCentersAlignedWithDifferentInsets() {
        assertAligned(ballWindowFrames(DpOffset(500f, 550f), null, 2.6875f, 19, 47, 60, 1800))
        assertAligned(ballWindowFrames(DpOffset(950f, 370f), null, 2.6875f, 42, 3, 60, 2900))
    }

    @Test
    fun previousDropWritebackDoesNotTakeOverASecondDropOrOverrideNewMargins() {
        val baseline = DefaultPrefs.portrait
        val earlierDrop = baseline.copy(y = 0.55f)
        val newerDrop = DpOffset(baseline.x, 0.36f)
        assertTrue(isDragPositionWriteback(true, newerDrop, baseline, earlierDrop))
        assertTrue(isDragPositionWriteback(true, newerDrop, earlierDrop, baseline.copy(y = newerDrop.y)))
        assertFalse(isDragPositionWriteback(false, newerDrop, baseline, earlierDrop))
        assertFalse(isDragPositionWriteback(true, newerDrop, baseline, earlierDrop.copy(left = 0.09f)))
        assertFalse(isDragPositionWriteback(true, null, baseline, earlierDrop))
    }

    @Test
    fun pinAndStashPreferenceChangesDoNotInvalidateAnAnchorOrPendingDrop() {
        val baseline = DefaultPrefs.portrait
        val pinChanged = baseline.copy(pinned = true, stashEdge = StashEdge.VIRTUAL)
        assertTrue(baseline.hasSameAnchorLayout(pinChanged))
        assertTrue(isDragPositionWriteback(true, DpOffset(0.64f, 0.36f), baseline, pinChanged))
        assertFalse(baseline.hasSameAnchorLayout(pinChanged.copy(x = 0.64f)))
    }

    private fun frames(center: DpOffset, anchor: DpOffset? = null) =
        ballWindowFrames(center, anchor, 2.75f, 0, 0, 60, 1900)

    private fun docking() = DockingLayout(690f, 1050f, 60f, 0.1f, 0.1f, 0.06f, 0.06f)

    private fun assertAligned(frames: BallWindowFrames) {
        assertEquals(frames.artwork.left * 2 + frames.artwork.width, frames.touch.left * 2 + frames.touch.width)
        assertEquals(frames.artwork.centerY2(), frames.touch.centerY2())
    }

    private fun BallWindowFrame.centerY2() = top * 2 + height
}
