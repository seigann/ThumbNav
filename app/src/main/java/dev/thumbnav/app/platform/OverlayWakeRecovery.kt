package dev.thumbnav.app.platform

internal enum class WakeSignal { SCREEN_OFF, SCREEN_ON, USER_PRESENT, DISPLAY_CHANGED, RECHECK, OTHER }

internal enum class ScreenGate { OFF, KEYGUARD_SHOWING, READY, UNKNOWN }

internal enum class OverlayMode {
    HIDDEN, ARTWORK_ONLY, INTERACTIVE;

    fun permitsInteraction(currentScreen: ScreenGate): Boolean =
        this == INTERACTIVE && currentScreen == ScreenGate.READY
}

internal fun ScreenGate.overlayMode(displayRequested: Boolean): OverlayMode = when {
    !displayRequested -> OverlayMode.HIDDEN
    this == ScreenGate.READY -> OverlayMode.INTERACTIVE
    this == ScreenGate.KEYGUARD_SHOWING -> OverlayMode.ARTWORK_ONLY
    else -> OverlayMode.HIDDEN
}

internal fun screenGate(displayOn: Boolean, interactive: Boolean, keyguardShowing: Boolean?) = when {
    !displayOn || !interactive -> ScreenGate.OFF
    keyguardShowing == null -> ScreenGate.UNKNOWN
    keyguardShowing -> ScreenGate.KEYGUARD_SHOWING
    else -> ScreenGate.READY
}

internal data class WakeDecision(val gate: ScreenGate, val nextCheckMs: Long?)

/** Reconcile a single wake transition against current display and keyguard state. */
internal class OverlayWakeRecovery {
    private var displayWasOn = false
    private var checkUntilMs: Long? = null

    fun update(
        signal: WakeSignal,
        nowMs: Long,
        displayOn: Boolean,
        interactive: Boolean,
        keyguardShowing: Boolean?,
        displayRequested: Boolean,
    ): WakeDecision {
        val displayWoke = signal == WakeSignal.DISPLAY_CHANGED && displayOn && !displayWasOn
        displayWasOn = displayOn
        val gate = screenGate(displayOn, interactive, keyguardShowing)
        if (!displayRequested || gate == ScreenGate.READY) {
            checkUntilMs = null
            return WakeDecision(gate, null)
        }

        when {
            signal == WakeSignal.USER_PRESENT ->
                checkUntilMs = maxOf(checkUntilMs ?: nowMs, nowMs + UNLOCK_SETTLE_MS)
            signal == WakeSignal.SCREEN_OFF && !interactive -> checkUntilMs = null
            signal == WakeSignal.DISPLAY_CHANGED && !displayOn && !interactive -> checkUntilMs = null
            (signal == WakeSignal.SCREEN_ON || displayWoke) && checkUntilMs == null ->
                checkUntilMs = nowMs + WAKE_RECOVERY_MS
        }

        val until = checkUntilMs
        if (until == null || nowMs >= until) {
            checkUntilMs = null
            return WakeDecision(gate, null)
        }
        return WakeDecision(gate, minOf(nowMs + RECHECK_INTERVAL_MS, until))
    }

    private companion object {
        const val RECHECK_INTERVAL_MS = 750L
        const val WAKE_RECOVERY_MS = 15_000L
        const val UNLOCK_SETTLE_MS = 1_500L
    }
}
