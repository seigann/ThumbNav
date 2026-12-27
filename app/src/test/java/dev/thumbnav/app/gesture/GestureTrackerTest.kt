package dev.thumbnav.app.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureTrackerTest {
    private val tracker = GestureTracker()
    private val allDirections = Direction.entries.toSet()

    @Test
    fun tapBelowSlopOpensMenuAndExactSlopCancelsTap() {
        assertEquals(500L, tracker.down(0, allDirections, true).state.nextDeadlineMs)
        val jitter = tracker.move(20, 7.99f, 0f)
        assertEquals(GesturePhase.PRESSED, jitter.state.phase)
        assertEquals(DpOffset.Zero, jitter.state.offsetDp)
        assertEquals(GestureEvent.OpenMenu, tracker.up(30, 7.99f, 0f).event)

        tracker.down(100, allDirections, true)
        val exactSlop = tracker.move(120, 8f, 0f)
        assertEquals(GesturePhase.SWIPING, exactSlop.state.phase)
        assertNull(exactSlop.state.nextDeadlineMs)
        assertNull(tracker.up(130, 0f, 0f).event)
    }

    @Test
    fun leftThenReturnToDownOriginNeverBecomesTapOrLongPress() {
        tracker.down(0, allDirections, true)
        assertEquals(Direction.LEFT, tracker.move(25, -28f, 0f).state.direction)
        val returned = tracker.move(50, 0f, 0f)
        assertNull(returned.state.direction)
        assertEquals(DpOffset.Zero, returned.state.offsetDp)
        assertNull(tracker.tick(900).event)
        assertEquals(GesturePhase.SWIPING, tracker.tick(910).state.phase)
        assertNull(tracker.up(920, 0f, 0f).event)
    }

    @Test
    fun changesDirectionFromOriginalDownAndUsesFinalUpCoordinates() {
        tracker.down(0, allDirections, true)
        tracker.move(10, -40f, 0f)
        tracker.move(20, 0f, 0f)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(30, 0f, -30f).event)
        assertNull(tracker.up(30, 0f, -30f).event)
    }

    @Test
    fun directionalThresholdsAreInclusiveAndDominantRatioIsStrict() {
        tracker.down(0, allDirections, true)
        assertNull(tracker.move(10, 27.99f, 0f).state.direction)
        assertEquals(Direction.RIGHT, tracker.move(20, 28f, 0f).state.direction)
        assertNull(tracker.move(30, 0f, 29.99f).state.direction)
        assertEquals(Direction.DOWN, tracker.move(40, 0f, 30f).state.direction)
        assertNull(tracker.move(50, 46f, 40f).state.direction)
        assertEquals(Direction.RIGHT, tracker.move(60, 46.01f, 40f).state.direction)
        assertNull(tracker.move(70, 40f, -46f).state.direction)
        assertEquals(Direction.UP, tracker.move(80, 40f, -46.01f).state.direction)
        assertNull(tracker.up(90, 45f, -45f).event)
    }

    @Test
    fun unboundDirectionIsRecognizedWithoutExecuting() {
        tracker.down(0, setOf(Direction.LEFT), true)
        val moving = tracker.move(100, 60f, 0f)
        assertEquals(Direction.RIGHT, moving.state.direction)
        assertTrue(moving.state.offsetDp.x in 0f..32f)
        assertNull(moving.event)
        assertNull(tracker.up(110, 60f, 0f).event)
    }

    @Test
    fun holdFiresAt350MsBeforeUpAndLocksThroughPullbackAndRedirection() {
        tracker.down(0, allDirections, true)
        val up = tracker.move(100, 0f, -30f)
        assertEquals(450L, up.state.nextDeadlineMs)
        assertNull(up.event)
        assertNull(tracker.tick(449).event)

        val commit = tracker.tick(450)
        assertEquals(GestureEvent.HoldUp, commit.event)
        assertEquals(GesturePhase.COMMITTED, commit.state.phase)
        assertEquals(DpOffset.Zero, commit.state.offsetDp)
        assertNull(commit.state.direction)
        assertNull(commit.state.nextDeadlineMs)
        assertNull(tracker.tick(450).event)
        assertEquals(GesturePhase.COMMITTED, tracker.move(460, 0f, 0f).state.phase)
        assertNull(tracker.move(470, -60f, 0f).event)
        assertNull(tracker.up(480, -60f, 0f).event)
        assertEquals(GesturePhase.IDLE, tracker.tick(900).state.phase)
    }

    @Test
    fun jitterIsMeasuredFromStableAnchorAndResetsOnlyBeyondTwoDp() {
        tracker.down(0, allDirections, true)
        assertEquals(450L, tracker.move(100, 0f, -40f).state.nextDeadlineMs)
        assertEquals(450L, tracker.move(180, 0.6f, -40.8f).state.nextDeadlineMs)
        assertEquals(450L, tracker.move(200, 0f, -42f).state.nextDeadlineMs)
        assertEquals(550L, tracker.move(200, 1f, -42f).state.nextDeadlineMs)
        assertEquals(550L, tracker.move(300, 1f, -42f).state.nextDeadlineMs)
        assertNull(tracker.tick(450).event)
        assertNull(tracker.tick(549).event)
        assertEquals(GestureEvent.HoldUp, tracker.tick(550).event)
    }

    @Test
    fun leavingUpRegionCancelsDeadlineAndReentryStartsNewHold() {
        tracker.down(0, allDirections, true)
        tracker.move(50, 0f, -30f)
        assertNull(tracker.move(390, 0f, -29.99f).state.nextDeadlineMs)
        assertNull(tracker.tick(400).event)
        assertEquals(760L, tracker.move(410, 0f, -30f).state.nextDeadlineMs)
        assertNull(tracker.tick(759).event)
        assertEquals(GestureEvent.HoldUp, tracker.tick(760).event)
    }

    @Test
    fun holdAndUpSwipeCanBeBoundIndependently() {
        tracker.down(0, setOf(Direction.UP), false)
        assertNull(tracker.move(50, 0f, -40f).state.nextDeadlineMs)
        assertNull(tracker.tick(900).event)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(950, 0f, -40f).event)

        tracker.down(1000, emptySet(), true)
        tracker.move(1050, 0f, -40f)
        assertEquals(GestureEvent.HoldUp, tracker.tick(1400).event)
        assertNull(tracker.up(1500, 0f, -40f).event)
    }

    @Test
    fun continuousSlowSwipeDoesNotUseTimeSinceFirstEnteringUp() {
        tracker.down(0, allDirections, true)
        tracker.move(200, 0f, -8f)
        assertNull(tracker.tick(500).event)
        for (sample in 0..8) {
            val time = 600L + sample * 100L
            val moved = tracker.move(time, 0f, -30f - sample)
            assertEquals(Direction.UP, moved.state.direction)
            assertNull(moved.event)
            assertNull(tracker.tick(time + 90).event)
        }
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(1500, 0f, -39f).event)
    }

    @Test
    fun dragUnlocksAt500MsAndUsesUnlockPositionAsOffsetOrigin() {
        tracker.down(100, allDirections, true)
        tracker.move(450, 3f, -4f)
        assertEquals(GesturePhase.PRESSED, tracker.tick(599).state.phase)
        val unlocked = tracker.tick(600)
        assertEquals(GesturePhase.DRAGGING, unlocked.state.phase)
        assertEquals(DpOffset.Zero, unlocked.state.offsetDp)
        assertNull(unlocked.state.nextDeadlineMs)
        assertNull(unlocked.event)

        val moved = tracker.move(650, 40f, -84f)
        assertEquals(DpOffset(37f, -80f), moved.state.offsetDp)
        assertNull(moved.state.direction)
        assertNull(tracker.tick(1100).event)
        val released = tracker.up(1200, 50f, -94f)
        assertEquals(GestureEvent.Place(DpOffset(47f, -90f)), released.event)
        assertEquals(GesturePhase.IDLE, released.state.phase)
        assertNull(tracker.up(1200, 50f, -94f).event)
    }

    @Test
    fun cancelDiscardsPendingOrDraggingTouchesAndNeverReplaysCommittedAction() {
        tracker.down(0, allDirections, true)
        tracker.move(50, 0f, -45f)
        assertEquals(GesturePhase.IDLE, tracker.cancel().state.phase)
        assertNull(tracker.tick(400).event)
        assertNull(tracker.up(500, 0f, -45f).event)

        tracker.down(600, allDirections, true)
        tracker.tick(1100)
        tracker.move(1200, 10f, -70f)
        val lostFocus = tracker.cancel()
        assertEquals(DpOffset.Zero, lostFocus.state.offsetDp)
        assertNull(lostFocus.event)
        assertNull(tracker.up(1300, 10f, -70f).event)

        tracker.down(1400, allDirections, true)
        tracker.move(1450, 0f, -45f)
        assertEquals(GestureEvent.HoldUp, tracker.tick(1800).event)
        assertNull(tracker.cancel().event)
        assertNull(tracker.cancel().event)
        assertNull(tracker.up(1900, 0f, -45f).event)
    }

    @Test
    fun freshTapAfterLostWindowCaptureOpensMenuWithoutReplayingOldTouch() {
        tracker.down(0, allDirections, true)
        tracker.move(80, 0f, -45f)
        tracker.cancel()
        assertNull(tracker.tick(430).event)
        assertNull(tracker.up(510, 0f, -45f).event)

        tracker.down(520, allDirections, true)
        assertEquals(GestureEvent.OpenMenu, tracker.up(575, 0f, 0f).event)
        assertNull(tracker.up(580, 0f, 0f).event)
    }

    @Test
    fun duplicateDownAndOutdatedSamplesDoNotChangeActiveTouch() {
        tracker.down(10, allDirections, true)
        val started = tracker.move(100, 0f, -35f)
        assertEquals(started, tracker.down(120, emptySet(), false))
        assertEquals(started, tracker.move(90, -80f, 0f))
        assertEquals(started, tracker.up(99, -80f, 0f))
        assertEquals(GestureEvent.HoldUp, tracker.tick(450).event)
    }

    @Test
    fun upDoesNotSynthesizeAnUndeliveredTimer() {
        tracker.down(0, allDirections, true)
        tracker.move(50, 0f, -40f)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(400, 0f, -40f).event)
        assertNull(tracker.tick(400).event)
    }
}
