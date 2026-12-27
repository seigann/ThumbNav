package dev.thumbnav.app.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayWakeRecoveryTest {
    private val recovery = OverlayWakeRecovery()

    @Test
    fun repeatedLockUnlockKeepsArtworkOnlyUntilKeyguardActuallyClears() {
        repeat(3) { cycle ->
            val time = cycle * 2_000L
            assertEquals(OverlayMode.HIDDEN, sample(WakeSignal.SCREEN_OFF, time, on = false).gate.overlayMode(true))
            val locked = sample(WakeSignal.SCREEN_ON, time + 20)
            assertEquals(OverlayMode.ARTWORK_ONLY, locked.gate.overlayMode(true))
            val early = sample(WakeSignal.USER_PRESENT, time + 60)
            assertEquals(OverlayMode.ARTWORK_ONLY, early.gate.overlayMode(true))
            val unlocked = sample(WakeSignal.RECHECK, time + 810, locked = false)
            assertEquals(OverlayMode.INTERACTIVE, unlocked.gate.overlayMode(true))
            assertNull(unlocked.nextCheckMs)
        }
    }

    @Test
    fun staleInteractiveModeCannotCommitMenuOrGestureWhenKeyguardIsShowing() {
        val previouslyInteractive = OverlayMode.INTERACTIVE
        val locked = screenGate(displayOn = true, interactive = true, keyguardShowing = true)
        assertFalse(previouslyInteractive.permitsInteraction(locked))
        assertFalse(OverlayMode.ARTWORK_ONLY.permitsInteraction(locked))
        assertFalse(OverlayMode.ARTWORK_ONLY.permitsInteraction(ScreenGate.READY))
        assertTrue(OverlayMode.INTERACTIVE.permitsInteraction(ScreenGate.READY))
    }

    @Test
    fun dozeDisplayPreferenceAndUnknownKeyguardFailClosed() {
        val doze = screenGate(displayOn = false, interactive = false, keyguardShowing = false)
        assertEquals(OverlayMode.HIDDEN, doze.overlayMode(true))
        assertEquals(OverlayMode.HIDDEN, ScreenGate.KEYGUARD_SHOWING.overlayMode(false))
        assertEquals(OverlayMode.HIDDEN, ScreenGate.READY.overlayMode(false))
        val unknown = screenGate(displayOn = true, interactive = true, keyguardShowing = null)
        assertEquals(OverlayMode.HIDDEN, unknown.overlayMode(true))
        assertFalse(OverlayMode.INTERACTIVE.permitsInteraction(unknown))
    }

    @Test
    fun wakeWithMissingUserPresentRechecksUntilKeyguardClears() {
        assertEquals(ScreenGate.READY, sample(WakeSignal.OTHER, 0, on = true, locked = false).gate)
        assertEquals(ScreenGate.OFF, sample(WakeSignal.SCREEN_OFF, 1_000, on = false).gate)

        val displayOn = sample(WakeSignal.DISPLAY_CHANGED, 1_700)
        val screenOn = sample(WakeSignal.SCREEN_ON, 1_717)
        assertEquals(ScreenGate.KEYGUARD_SHOWING, displayOn.gate)
        assertEquals(ScreenGate.KEYGUARD_SHOWING, screenOn.gate)

        var decision = screenOn
        while (decision.gate != ScreenGate.READY) {
            val time = requireNotNull(decision.nextCheckMs)
            decision = sample(WakeSignal.RECHECK, time, locked = time < 14_500)
        }
        assertNull(decision.nextCheckMs)
    }

    @Test
    fun aLateScreenOffDoesNotHideAnAlreadyUnlockedInteractiveDisplay() {
        sample(WakeSignal.DISPLAY_CHANGED, 100, on = false)
        assertEquals(ScreenGate.READY, sample(WakeSignal.USER_PRESENT, 200, locked = false).gate)

        val lateOff = sample(WakeSignal.SCREEN_OFF, 220, locked = false)
        assertEquals(ScreenGate.READY, lateOff.gate)
        assertNull(lateOff.nextCheckMs)
    }

    @Test
    fun displayWakeWorksWithoutScreenOnAndKeepsSwipeLockScreenHidden() {
        sample(WakeSignal.DISPLAY_CHANGED, 100, on = false)
        val awakeWithSwipeLock = sample(WakeSignal.DISPLAY_CHANGED, 200)
        assertEquals(ScreenGate.KEYGUARD_SHOWING, awakeWithSwipeLock.gate)
        val time = requireNotNull(awakeWithSwipeLock.nextCheckMs)
        assertEquals(ScreenGate.READY, sample(WakeSignal.RECHECK, time, locked = false).gate)
    }

    @Test
    fun earlyUserPresentDoesNotOverrideKeyguardAndRechecksUntilSystemIsReady() {
        val early = sample(WakeSignal.USER_PRESENT, 20_000, on = false)
        assertEquals(ScreenGate.OFF, early.gate)
        val nextWhileLocked = sample(WakeSignal.RECHECK, requireNotNull(early.nextCheckMs))
        assertEquals(ScreenGate.KEYGUARD_SHOWING, nextWhileLocked.gate)
        val ready = sample(WakeSignal.RECHECK, requireNotNull(nextWhileLocked.nextCheckMs), locked = false)
        assertEquals(ScreenGate.READY, ready.gate)
        assertNull(ready.nextCheckMs)
    }

    @Test
    fun withoutAWakeOrUnlockEventTheRechecksEndAtABoundedDeadline() {
        var next = sample(WakeSignal.SCREEN_ON, 100).nextCheckMs
        var samples = 0
        while (next != null) {
            assertTrue(next <= 15_100)
            assertTrue(++samples <= 20)
            val decision = sample(WakeSignal.RECHECK, next)
            assertEquals(ScreenGate.KEYGUARD_SHOWING, decision.gate)
            next = decision.nextCheckMs
        }
        assertNull(sample(WakeSignal.OTHER, 16_000).nextCheckMs)
        assertNull(sample(WakeSignal.DISPLAY_CHANGED, 16_100).nextCheckMs)
        assertEquals(ScreenGate.READY, sample(WakeSignal.USER_PRESENT, 21_000, locked = false).gate)
    }

    @Test
    fun sleepOrTurningDisplayOffCancelsPendingChecks() {
        sample(WakeSignal.SCREEN_ON, 100)
        assertNull(sample(WakeSignal.SCREEN_OFF, 200, interactive = false).nextCheckMs)
        assertNull(sample(WakeSignal.RECHECK, 850, on = false).nextCheckMs)

        sample(WakeSignal.SCREEN_ON, 1_000)
        assertNull(sample(WakeSignal.OTHER, 1_100, displayRequested = false).nextCheckMs)
        assertNull(sample(WakeSignal.RECHECK, 1_750, displayRequested = false).nextCheckMs)
    }

    private fun sample(
        signal: WakeSignal,
        time: Long,
        on: Boolean = true,
        interactive: Boolean = on,
        locked: Boolean = true,
        displayRequested: Boolean = true,
    ) = recovery.update(signal, time, on, interactive, locked, displayRequested)
}
