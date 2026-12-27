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
        assertEquals(500L, tracker.down(0, allDirections, false).state.nextDeadlineMs)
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
    fun shortTapWaitsOnlyForRemainderOfWindowMeasuredFromDown() {
        tracker.down(100, allDirections, true)
        val released = tracker.up(200, 0f, 0f)
        assertEquals(GesturePhase.IDLE, released.state.phase)
        assertEquals(350L, released.state.nextDeadlineMs)
        assertNull(released.event)
        assertNull(tracker.tick(349).event)
        val committed = tracker.tick(350)
        assertEquals(GestureEvent.OpenMenu, committed.event)
        assertNull(committed.state.nextDeadlineMs)
        assertNull(tracker.tick(350).event)
    }

    @Test
    fun firstPressPastWindowOpensOnlyOnRelease() {
        tracker.down(100, allDirections, true)
        assertNull(tracker.tick(350).event)
        assertEquals(GesturePhase.PRESSED, tracker.tick(399).state.phase)
        assertEquals(GestureEvent.OpenMenu, tracker.up(400, 0f, 0f).event)
        assertNull(tracker.tick(601).event)
    }

    @Test
    fun firstReleaseAtDeadlineOpensMenuImmediately() {
        tracker.down(0, allDirections, true)
        assertEquals(GestureEvent.OpenMenu, tracker.up(250, 0f, 0f).event)
        assertNull(tracker.tick(250).event)
    }

    @Test
    fun secondDownAtDeadlineWinsIfTimerHasNotCommittedAndReleaseCanBeLater() {
        tracker.down(100, allDirections, true)
        tracker.up(200, 0f, 0f)
        assertEquals(850L, tracker.down(350, allDirections, true).state.nextDeadlineMs)
        assertNull(tracker.tick(350).event)
        assertNull(tracker.tick(499).event)
        assertEquals(GestureEvent.DoubleTap, tracker.up(550, 0f, 0f).event)
        assertNull(tracker.tick(850).event)
        assertNull(tracker.up(860, 0f, 0f).event)
    }

    @Test
    fun timerAtDeadlineCommitsIfProcessedFirst() {
        tracker.down(0, allDirections, true)
        tracker.up(100, 0f, 0f)
        assertEquals(GestureEvent.OpenMenu, tracker.tick(250).event)
        tracker.down(250, allDirections, true)
        assertNull(tracker.up(300, 0f, 0f).event)
        assertEquals(GestureEvent.OpenMenu, tracker.tick(500).event)
    }

    @Test
    fun lateDownBeforeTimerDeliveryOpensMenuWithoutCapturingAnotherTouch() {
        tracker.down(100, allDirections, true)
        tracker.up(200, 0f, 0f)
        val late = tracker.down(351, allDirections, true)
        assertEquals(GestureEvent.OpenMenu, late.event)
        assertEquals(GesturePhase.IDLE, late.state.phase)
        assertNull(late.state.nextDeadlineMs)
        assertNull(tracker.tick(352).event)
        assertNull(tracker.up(360, -40f, 0f).event)
    }

    @Test
    fun secondDownThenSwipeCommitsOnlyTheFinalDirection() {
        tracker.down(0, allDirections, true)
        tracker.up(100, 0f, 0f)
        tracker.down(249, allDirections, true)
        assertNull(tracker.tick(250).event)
        val up = tracker.move(270, 0f, -60f)
        assertEquals(Direction.UP, up.state.direction)
        assertNull(up.state.nextDeadlineMs)
        assertNull(tracker.tick(1200).event)
        assertEquals(GestureEvent.Swipe(Direction.LEFT), tracker.up(1300, -60f, 0f).event)
        assertNull(tracker.tick(1301).event)
    }

    @Test
    fun secondDownThenDragNeverFallsBackToMenuOrDoubleTap() {
        tracker.down(0, allDirections, true)
        tracker.up(100, 0f, 0f)
        tracker.down(200, allDirections, true)
        assertNull(tracker.tick(250).event)
        assertEquals(GesturePhase.PRESSED, tracker.tick(699).state.phase)
        assertEquals(GesturePhase.DRAGGING, tracker.tick(700).state.phase)
        assertEquals(GestureEvent.Place(DpOffset(15f, -65f)), tracker.up(710, 15f, -65f).event)
        assertNull(tracker.tick(1000).event)
    }

    @Test
    fun secondSwipeReturningToOriginOrEndingUnboundCannotOpenTheMenu() {
        for (dx in listOf(0f, 60f)) {
            val tracker = GestureTracker()
            tracker.down(0, setOf(Direction.LEFT), true)
            tracker.up(50, 0f, 0f)
            tracker.down(100, setOf(Direction.LEFT), true)
            tracker.move(150, -60f, 0f)
            assertNull(tracker.up(300, dx, 0f).event)
            assertNull(tracker.tick(600).event)
        }
    }

    @Test
    fun disabledOrUnboundDoubleTapOpensOnEachTapWithoutWaiting() {
        tracker.down(0, emptySet(), false)
        assertEquals(GestureEvent.OpenMenu, tracker.up(100, 0f, 0f).event)
        tracker.down(150, emptySet(), false)
        assertEquals(GestureEvent.OpenMenu, tracker.up(200, 0f, 0f).event)
        assertNull(tracker.tick(250).state.nextDeadlineMs)
    }

    @Test
    fun disablingDoubleTapBetweenTapsClearsPriorWait() {
        tracker.down(0, allDirections, true)
        tracker.up(50, 0f, 0f)
        tracker.down(100, allDirections, false)
        assertEquals(GestureEvent.OpenMenu, tracker.up(140, 0f, 0f).event)
        assertNull(tracker.tick(250).event)
    }

    @Test
    fun waitingForUpNeverCommitsAnUpSwipeBeforeRelease() {
        tracker.down(0, allDirections, true)
        val up = tracker.move(100, 0f, -40f)
        assertEquals(Direction.UP, up.state.direction)
        assertNull(up.state.nextDeadlineMs)
        assertNull(tracker.tick(450).event)
        assertNull(tracker.tick(1100).event)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(1200, 0f, -40f).event)
        assertNull(tracker.up(1201, 0f, -40f).event)
    }

    @Test
    fun longUpSwipeCanReturnToOriginWithoutOpeningMenu() {
        tracker.down(0, allDirections, true)
        tracker.move(50, 0f, -40f)
        assertNull(tracker.tick(1100).event)
        assertNull(tracker.up(1200, 0f, 0f).event)
        assertNull(tracker.tick(1500).event)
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
    fun cancelDiscardsPendingAndDraggingTouches() {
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
        assertEquals(1650L, tracker.up(1450, 0f, 0f).state.nextDeadlineMs)
        assertNull(tracker.cancel().state.nextDeadlineMs)
        assertNull(tracker.cancel().event)
        assertNull(tracker.tick(1650).event)
    }

    @Test
    fun freshTapAfterLostWindowCaptureOpensMenuWithoutReplayingOldTouch() {
        tracker.down(0, allDirections, true)
        tracker.move(80, 0f, -45f)
        tracker.cancel()
        assertNull(tracker.tick(430).event)
        assertNull(tracker.up(510, 0f, -45f).event)

        tracker.down(520, allDirections, true)
        assertNull(tracker.up(575, 0f, 0f).event)
        assertEquals(GestureEvent.OpenMenu, tracker.tick(770).event)
        assertNull(tracker.up(580, 0f, 0f).event)
    }

    @Test
    fun duplicateDownAndOutdatedSamplesDoNotChangeActiveTouch() {
        tracker.down(10, allDirections, true)
        val started = tracker.move(100, 0f, -35f)
        assertEquals(started, tracker.down(120, emptySet(), false))
        assertEquals(started, tracker.move(90, -80f, 0f))
        assertEquals(started, tracker.up(99, -80f, 0f))
        assertNull(tracker.tick(450).event)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(460, 0f, -35f).event)
    }

    @Test
    fun swipeStaysCommittedOnlyOnReleaseEvenWhenNoTimerWasDelivered() {
        tracker.down(0, allDirections, true)
        tracker.move(50, 0f, -40f)
        assertEquals(GestureEvent.Swipe(Direction.UP), tracker.up(400, 0f, -40f).event)
        assertNull(tracker.tick(400).event)
    }

    @Test
    fun inputAtDragDeadlineStillUnlocksIfTimerDeliveryIsLate() {
        tracker.down(20, allDirections, true)
        tracker.move(100, 2f, 1f)
        val moved = tracker.move(520, 40f, 25f)
        assertEquals(GesturePhase.DRAGGING, moved.state.phase)
        assertEquals(DpOffset(38f, 24f), moved.state.offsetDp)
        assertNull(tracker.tick(520).event)
        assertEquals(GestureEvent.Place(DpOffset(48f, 49f)), tracker.up(530, 50f, 50f).event)

        tracker.down(600, allDirections, true)
        assertEquals(GestureEvent.Place(DpOffset.Zero), tracker.up(1100, 0f, 0f).event)
    }

    @Test
    fun cancelledSecondPressAndStaleCallbacksLeaveNextGestureIndependent() {
        tracker.down(0, allDirections, true)
        tracker.up(30, 0f, 0f)
        tracker.down(100, allDirections, true)
        tracker.cancel()
        tracker.down(200, allDirections, true)
        assertNull(tracker.tick(250).event)
        assertNull(tracker.up(260, 0f, 0f).event)
        tracker.down(320, allDirections, true)
        assertNull(tracker.tick(450).event)
        assertEquals(GestureEvent.DoubleTap, tracker.up(600, 0f, 0f).event)
        assertNull(tracker.tick(700).event)

        tracker.down(710, allDirections, true)
        assertEquals(960L, tracker.up(750, 0f, 0f).state.nextDeadlineMs)
        assertNull(tracker.tick(820).event)
        assertEquals(GestureEvent.OpenMenu, tracker.tick(960).event)
    }
}
