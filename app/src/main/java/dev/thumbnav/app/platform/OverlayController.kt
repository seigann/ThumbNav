package dev.thumbnav.app.platform

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.thumbnav.app.R
import dev.thumbnav.app.gesture.Direction
import dev.thumbnav.app.gesture.DockingLayout
import dev.thumbnav.app.gesture.DpOffset
import dev.thumbnav.app.gesture.GestureEvent
import dev.thumbnav.app.gesture.GesturePhase
import dev.thumbnav.app.gesture.GestureTracker
import dev.thumbnav.app.gesture.GestureUpdate
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.DefaultPrefs
import dev.thumbnav.app.model.Placement
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import dev.thumbnav.app.ui.FloatingBall
import dev.thumbnav.app.ui.QuickMenu
import dev.thumbnav.app.ui.VirtualBoundsPreview
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Only settings in the same process can request a temporary preview.
internal object BoundsPreviewRequest {
    val placement = kotlinx.coroutines.flow.MutableStateFlow<Placement?>(null)
}

internal class OverlayController(
    private val service: AccessibilityService,
    private val diagnostics: OverlayDiagnostics,
) {
    private val windows = OverlayWindows(service, diagnostics)
    private val tracker = GestureTracker()
    private val actions = SystemActions(service)
    private val store = PrefsStore(service)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val displays = service.getSystemService(DisplayManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard: KeyguardManager? = service.getSystemService(KeyguardManager::class.java)
    private val wakeRecovery = OverlayWakeRecovery()

    private var prefs by mutableStateOf(DefaultPrefs)
    private var loaded = false
    private var destroyed = false
    private var mode by mutableStateOf(OverlayMode.HIDDEN)
    private var geometry: OverlayGeometry? = null
    private var docking: DockingLayout? = null
    private var landscape = false
    private var rotation = -1
    private var lastPlacement: Placement? = null
    private var layoutTouchDp = 0
    private var pendingPosition: DpOffset? = null
    private var restingCenter = DpOffset.Zero
    private var visualCenter = DpOffset.Zero
    private var downCenter = DpOffset.Zero
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var rawOffset = DpOffset.Zero
    private var touchBindings = emptyMap<Slot, Binding>()
    private var phase by mutableStateOf(GesturePhase.IDLE)
    private var direction by mutableStateOf<Slot?>(null)
    private var pull by mutableStateOf(DpOffset.Zero)
    private var idle by mutableStateOf(false)
    private var deadlineMs: Long? = null
    private var settleAnimator: ValueAnimator? = null
    private var menuSession: Any? = null
    private val menuVisible get() = menuSession != null
    private var menuExpanded by mutableStateOf(false)
    private var menuApps by mutableStateOf(emptyList<AppChoice>())
    private var menuQuery: Job? = null
    private var menuAction: Binding? = null
    private var previewBounds by mutableStateOf(ComposeRect.Zero)

    private val tick = Runnable {
        deadlineMs = null
        if (pointerId != MotionEvent.INVALID_POINTER_ID && requireInteraction()) {
            accept(tracker.tick(SystemClock.uptimeMillis()))
        }
    }
    private val dim = Runnable { if (requireInteraction()) idle = true }
    private val menuFallback = Runnable { completeMenu() }
    private val wakeCheck = Runnable { synchronize(WakeSignal.RECHECK) }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) synchronize(WakeSignal.DISPLAY_CHANGED)
        }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    diagnostics.event("screen-off")
                    synchronize(WakeSignal.SCREEN_OFF)
                }
                Intent.ACTION_SCREEN_ON -> {
                    diagnostics.event("screen-on")
                    synchronize(WakeSignal.SCREEN_ON)
                }
            }
        }
    }
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            diagnostics.event("user-present")
            synchronize(WakeSignal.USER_PRESENT)
        }
    }

    init {
        displays.registerDisplayListener(
            service.mainExecutor,
            DisplayManager.EVENT_TYPE_DISPLAY_CHANGED or DisplayManager.EVENT_TYPE_DISPLAY_STATE,
            displayListener,
        )
        service.registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            Context.RECEIVER_NOT_EXPORTED,
        )
        // USER_PRESENT is protected. Keep it separate so privileged System UI senders can reach it.
        service.registerReceiver(
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            Context.RECEIVER_EXPORTED,
        )
        scope.launch {
            store.prefs.collect {
                prefs = it
                loaded = true
                synchronize()
            }
        }
        scope.launch { BoundsPreviewRequest.placement.collect(::updatePreview) }
    }

    fun configurationChanged() = synchronize()

    fun interrupt() {
        resetInteraction()
        synchronize()
    }

    fun destroy() {
        destroyed = true
        scope.cancel()
        displays.unregisterDisplayListener(displayListener)
        service.unregisterReceiver(screenReceiver)
        service.unregisterReceiver(unlockReceiver)
        handler.removeCallbacks(wakeCheck)
        clearWindows()
        windows.destroy()
    }

    private fun synchronize(signal: WakeSignal = WakeSignal.OTHER) {
        if (destroyed) return
        val display = displays.getDisplay(Display.DEFAULT_DISPLAY)
        val wake = wakeRecovery.update(
            signal = signal,
            nowMs = SystemClock.uptimeMillis(),
            displayOn = display?.state == Display.STATE_ON,
            interactive = power.isInteractive,
            keyguardShowing = readKeyguard(),
            displayRequested = loaded && prefs.enabled,
        )
        handler.removeCallbacks(wakeCheck)
        wake.nextCheckMs?.let { handler.postAtTime(wakeCheck, it) }

        val nextMode = wake.gate.overlayMode(loaded && prefs.enabled)
        val modeChanged = mode != nextMode
        mode = nextMode
        val unavailable = when {
            !loaded -> "overlay-preferences-loading"
            !prefs.enabled -> "overlay-disabled"
            wake.gate == ScreenGate.OFF -> "overlay-screen-off"
            wake.gate == ScreenGate.UNKNOWN -> "overlay-keyguard-unknown"
            else -> null
        }
        if (unavailable != null) {
            diagnostics.gate(unavailable)
            clearWindows()
            return
        }
        if (nextMode == OverlayMode.ARTWORK_ONLY) {
            windows.hideInput()
            if (modeChanged) {
                resetInteraction()
                placeVisual(restingCenter)
                idle = true
            }
        } else if (signal == WakeSignal.SCREEN_OFF && !modeChanged) {
            // A delayed screen-off delivery still invalidates the previous touch/menu session.
            resetInteraction()
            placeVisual(restingCenter)
        }
        val geometryNow = windows.geometry()
        if (geometryNow.widthDp < prefs.touchDp || geometryNow.heightDp < prefs.touchDp) {
            diagnostics.gate("overlay-viewport-too-small")
            clearWindows()
            return
        }
        diagnostics.gate(if (nextMode == OverlayMode.ARTWORK_ONLY) "overlay-keyguard-artwork" else "overlay-eligible")
        val landscapeNow = service.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rotationNow = display?.rotation ?: -1
        val placement = if (landscapeNow) prefs.landscape else prefs.portrait
        val sameViewport = geometryNow == geometry && landscapeNow == landscape && rotationNow == rotation
        val sameLayout = sameViewport && placement == lastPlacement && prefs.touchDp == layoutTouchDp

        val saved = pendingPosition
        // DataStore can emit the previous drop while a newer one is still being written.
        val dragWrite = isDragPositionWriteback(
            sameViewport && prefs.touchDp == layoutTouchDp, saved, lastPlacement, placement,
        )
        if (dragWrite) {
            lastPlacement = placement
            if (saved != null && placement.x == saved.x && placement.y == saved.y) {
                pendingPosition = null
            }
        }
        if (!modeChanged && (sameLayout || dragWrite)) return

        val restoringWindows = geometry == null
        if (!sameLayout && !dragWrite) {
            resetInteraction()
            pendingPosition = null
            geometry = geometryNow
            landscape = landscapeNow
            rotation = rotationNow
            layoutTouchDp = prefs.touchDp
            lastPlacement = placement
            val updatedLayout = layout(geometryNow, placement)
            docking = updatedLayout
            restingCenter = updatedLayout.restore(
                (placement.x * geometryNow.bounds.width() + geometryNow.bounds.left - geometryNow.safe.left) /
                    geometryNow.safe.width(),
                (placement.y * geometryNow.bounds.height() + geometryNow.bounds.top - geometryNow.safe.top) /
                    geometryNow.safe.height(),
            )
            visualCenter = restingCenter
        }

        try {
            val (artwork, touch) = windowFrames(geometryNow)
            windows.showBall(
                artwork.toRect(),
                if (nextMode == OverlayMode.INTERACTIVE) touch.toRect() else null,
                ::receive,
                ::captureLost,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FloatingBall(
                        prefs, direction, phase == GesturePhase.DRAGGING, idle, pull.x, pull.y,
                        passive = mode == OverlayMode.ARTWORK_ONLY,
                    )
                }
            }
            if (restoringWindows) diagnostics.event("overlay-restored-${signal.name.lowercase(Locale.ROOT)}")
            if (nextMode == OverlayMode.INTERACTIVE) {
                touchActivityEnded()
                updatePreview(BoundsPreviewRequest.placement.value)
            }
        } catch (_: WindowManager.BadTokenException) {
            diagnostics.event("ball-window-bad-token")
            geometry = null
            if (nextMode == OverlayMode.INTERACTIVE) service.message(R.string.overlay_unavailable)
        } catch (_: WindowManager.InvalidDisplayException) {
            diagnostics.event("ball-window-invalid-display")
            geometry = null
            if (nextMode == OverlayMode.INTERACTIVE) service.message(R.string.overlay_unavailable)
        }
    }

    private fun readKeyguard(): Boolean? {
        val manager = keyguard ?: return null
        return try {
            manager.isKeyguardLocked || manager.isDeviceLocked
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun canInteract(): Boolean {
        if (destroyed || !loaded || !prefs.enabled || mode != OverlayMode.INTERACTIVE) return false
        val displayOn = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON
        return mode.permitsInteraction(screenGate(displayOn, power.isInteractive, readKeyguard()))
    }

    private fun requireInteraction(): Boolean {
        if (canInteract()) return true
        if (!destroyed && mode == OverlayMode.INTERACTIVE) synchronize()
        return false
    }

    private fun layout(viewport: OverlayGeometry, placement: Placement): DockingLayout {
        val bounds = viewport.bounds
        val safe = viewport.safe
        // Saved distances use the full display. Convert them to the inset-safe viewport.
        return DockingLayout(
            viewport.widthDp, viewport.heightDp, prefs.touchDp.toFloat(),
            (placement.left * bounds.width() - (safe.left - bounds.left)) / safe.width(),
            (placement.right * bounds.width() - (bounds.right - safe.right)) / safe.width(),
            (placement.top * bounds.height() - (safe.top - bounds.top)) / safe.height(),
            (placement.bottom * bounds.height() - (bounds.bottom - safe.bottom)) / safe.height(),
            placement.snap,
        )
    }

    private fun receive(event: MotionEvent): Boolean {
        if (!requireInteraction()) return false
        val viewport = geometry ?: run {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) diagnostics.event("touch-down-no-viewport")
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (menuVisible) {
                    diagnostics.event("touch-down-menu-open")
                    return false
                }
                diagnostics.event("touch-down")
                cancelCapture()
                settleAnimator?.end()
                settleAnimator = null
                downCenter = visualCenter
                restingCenter = visualCenter
                pointerId = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                rawOffset = DpOffset.Zero
                touchBindings = prefs.bindings
                handler.removeCallbacks(dim)
                idle = false
                accept(
                    tracker.down(
                        event.eventTime,
                        Direction.entries.filterTo(mutableSetOf()) { isBound(it.slot) },
                        isBound(Slot.HOLD_UP),
                    ),
                )
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val index = event.findPointerIndex(pointerId)
                if (index < 0) {
                    if (event.actionMasked == MotionEvent.ACTION_UP) diagnostics.event("touch-up-no-capture")
                    cancelCapture()
                    return true
                }
                val shiftX = event.getRawX(index) - event.getX(index)
                val shiftY = event.getRawY(index) - event.getY(index)
                for (sample in 0 until event.historySize) {
                    val offset = DpOffset(
                        (event.getHistoricalX(index, sample) + shiftX - downX) / viewport.density,
                        (event.getHistoricalY(index, sample) + shiftY - downY) / viewport.density,
                    )
                    track(event.getHistoricalEventTime(sample), offset)
                }
                val offset = DpOffset(
                    (event.getRawX(index) - downX) / viewport.density,
                    (event.getRawY(index) - downY) / viewport.density,
                )
                track(event.eventTime, offset)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    diagnostics.event("touch-up")
                    pointerId = MotionEvent.INVALID_POINTER_ID
                    accept(tracker.up(event.eventTime, offset.x, offset.y))
                    touchActivityEnded()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    diagnostics.event("touch-primary-pointer-lifted")
                    cancelCapture()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                diagnostics.event("touch-cancel")
                cancelCapture()
            }
        }
        return true
    }

    private fun isBound(slot: Slot) = (touchBindings[slot]?.kind ?: ActionKind.NONE) != ActionKind.NONE

    private fun track(time: Long, offset: DpOffset) {
        rawOffset = offset
        accept(tracker.move(time, offset.x, offset.y))
        // An older move can reset a hold before a late main-thread timer runs.
        val deadline = deadlineMs
        if (deadline != null && time >= deadline) accept(tracker.tick(time))
    }

    private fun accept(update: GestureUpdate) {
        val next = update.state
        val previousPhase = phase
        val previousDirection = direction
        phase = next.phase
        direction = next.direction?.slot
        pull = if (next.phase == GesturePhase.SWIPING && next.direction != null) rawOffset else DpOffset.Zero
        if (next.phase == GesturePhase.DRAGGING) {
            if (!requireInteraction()) return
            if (previousPhase != GesturePhase.DRAGGING) haptic(HapticPulse.UNLOCK)
            docking?.let { placeVisual(it.drag(downCenter, next.offsetDp)) }
        } else if (direction != previousDirection && direction?.let(::isBound) == true) {
            haptic(HapticPulse.DIRECTION)
        }
        scheduleTick(next.nextDeadlineMs)
        when (val event = update.event) {
            GestureEvent.OpenMenu -> {
                haptic(HapticPulse.TAP)
                openMenu()
            }
            is GestureEvent.Swipe -> {
                if (touchBindings[event.direction.slot]?.kind == ActionKind.RECENTS) {
                    haptic(HapticPulse.COMMIT)
                }
                executeTouch(event.direction.slot)
            }
            GestureEvent.HoldUp -> {
                haptic(HapticPulse.COMMIT)
                executeTouch(Slot.HOLD_UP)
            }
            is GestureEvent.Place -> settle(event.offsetDp)
            null -> Unit
        }
    }

    private fun scheduleTick(next: Long?) {
        if (deadlineMs == next) return
        handler.removeCallbacks(tick)
        deadlineMs = next
        if (next != null) handler.postAtTime(tick, next)
    }

    private fun settle(offset: DpOffset) {
        if (!requireInteraction()) return
        val layout = docking ?: return
        val viewport = geometry ?: return
        val endpoint = layout.drag(downCenter, offset)
        val settled = layout.settle(endpoint)
        restingCenter = settled.centerDp
        animateTo(restingCenter)
        val saved = DpOffset(
            (viewport.safe.left - viewport.bounds.left + settled.xFraction * viewport.safe.width()) /
                viewport.bounds.width(),
            (viewport.safe.top - viewport.bounds.top + settled.yFraction * viewport.safe.height()) /
                viewport.bounds.height(),
        )
        if (pendingPosition == null && lastPlacement?.let { it.x == saved.x && it.y == saved.y } == true) return
        pendingPosition = saved
        val orientation = landscape
        scope.launch {
            try {
                store.savePosition(orientation, saved.x, saved.y)
            } catch (_: IOException) {
                if (pendingPosition === saved) {
                    pendingPosition = null
                    lastPlacement = null
                    synchronize()
                    service.message(R.string.preferences_unavailable)
                }
            }
        }
    }

    private fun animateTo(target: DpOffset) {
        settleAnimator?.cancel()
        settleAnimator = null
        val slide = beginBallSnap(visualCenter, target, ::placeVisual) ?: return
        settleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 255L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (!requireInteraction()) return@addUpdateListener
                placeVisual(slide.at(it.animatedFraction))
            }
            start()
        }
    }

    private fun placeVisual(center: DpOffset) {
        visualCenter = center
        geometry?.let {
            val (artwork, touch) = windowFrames(it)
            windows.moveBall(artwork.toRect(), touch.toRect())
        }
    }

    private fun windowFrames(viewport: OverlayGeometry): BallWindowFrames = ballWindowFrames(
        visualCenter,
        downCenter.takeIf { phase == GesturePhase.DRAGGING && pointerId != MotionEvent.INVALID_POINTER_ID },
        viewport.density,
        viewport.safe.left - viewport.bounds.left,
        viewport.safe.top - viewport.bounds.top,
        prefs.touchDp,
    )

    private fun executeTouch(slot: Slot) {
        if (requireInteraction()) touchBindings[slot]?.let(actions::execute)
    }

    private fun haptic(pulse: HapticPulse) {
        if (prefs.haptics && canInteract()) service.pulse(pulse)
    }

    private fun cancelCapture() {
        val wasDragging = phase == GesturePhase.DRAGGING
        val shouldDim = pointerId != MotionEvent.INVALID_POINTER_ID
        pointerId = MotionEvent.INVALID_POINTER_ID
        accept(tracker.cancel())
        if (wasDragging) placeVisual(restingCenter)
        if (shouldDim) touchActivityEnded()
    }

    private fun captureLost() {
        cancelCapture()
        if (mode == OverlayMode.INTERACTIVE && !canInteract()) synchronize()
    }

    private fun touchActivityEnded() {
        handler.removeCallbacks(dim)
        if (!menuVisible && mode == OverlayMode.INTERACTIVE) handler.postDelayed(dim, 2400L)
    }

    private fun openMenu() {
        if (!requireInteraction()) return
        val viewport = geometry ?: return
        val safe = viewport.safe
        val bounds = viewport.bounds
        val session = Any()
        menuSession = session
        menuExpanded = true
        idle = false
        windows.hidePreview()
        if (prefs.bindings.any { (slot, binding) -> slot.name.startsWith("MENU_") && binding.kind == ActionKind.APP }) {
            menuQuery = scope.launch {
                val apps = withContext(Dispatchers.IO) { service.launchableApps() }
                if (menuSession === session && requireInteraction()) menuApps = apps
            }
        }
        try {
            windows.showMenu(
                Rect(0, 0, bounds.width(), bounds.height()),
                { if (menuSession === session) beginMenuClose() },
                { if (menuSession === session) completeMenu() },
                { menuSession === session && requireInteraction() },
            ) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { if (menuSession === session) beginMenuClose() }
                }) {
                    Box(
                        Modifier.fillMaxSize().absolutePadding(
                            left = ((safe.left - bounds.left) / viewport.density).dp,
                            top = ((safe.top - bounds.top) / viewport.density).dp,
                            right = ((bounds.right - safe.right) / viewport.density).dp,
                            bottom = ((bounds.bottom - safe.bottom) / viewport.density).dp,
                        ),
                    ) {
                        QuickMenu(
                            prefs, visualCenter.x * viewport.density, visualCenter.y * viewport.density,
                            menuExpanded,
                            { slot -> if (menuSession === session) beginMenuClose(prefs.bindings[slot]) },
                            { if (menuSession === session) beginMenuClose() },
                            menuApps,
                            { if (menuSession === session) completeMenu() },
                        )
                    }
                }
            }
        } catch (_: WindowManager.BadTokenException) {
            diagnostics.event("menu-window-bad-token")
            completeMenu(runAction = false)
            service.message(R.string.overlay_unavailable)
        } catch (_: WindowManager.InvalidDisplayException) {
            diagnostics.event("menu-window-invalid-display")
            completeMenu(runAction = false)
            service.message(R.string.overlay_unavailable)
        }
    }

    private fun beginMenuClose(binding: Binding? = null) {
        if (!menuExpanded || !requireInteraction()) return
        if (binding != null) haptic(HapticPulse.TAP)
        menuAction = binding
        menuExpanded = false
        // Also cover a dismissal before Compose displays the first frame.
        handler.postDelayed(menuFallback, 500L)
    }

    private fun completeMenu(runAction: Boolean = true) {
        if (!menuVisible) return
        val binding = menuAction
        menuAction = null
        menuSession = null
        menuExpanded = false
        handler.removeCallbacks(menuFallback)
        menuQuery?.cancel()
        menuQuery = null
        menuApps = emptyList()
        if (runAction && !canInteract()) windows.hideInput()
        windows.hideMenu()
        touchActivityEnded()
        if (runAction && requireInteraction() && binding != null) actions.execute(binding)
    }

    private fun updatePreview(placement: Placement?) {
        val viewport = geometry
        if (placement == null || viewport == null || menuVisible || !canInteract()) {
            windows.hidePreview()
            return
        }
        val allowed = layout(viewport, placement).bounds
        val safeLeft = viewport.safe.left - viewport.bounds.left
        val safeTop = viewport.safe.top - viewport.bounds.top
        previewBounds = ComposeRect(
            safeLeft + allowed.left * viewport.density,
            safeTop + allowed.top * viewport.density,
            safeLeft + allowed.right * viewport.density,
            safeTop + allowed.bottom * viewport.density,
        )
        try {
            windows.showPreview(Rect(0, 0, viewport.bounds.width(), viewport.bounds.height())) {
                VirtualBoundsPreview(previewBounds)
            }
        } catch (_: WindowManager.BadTokenException) {
            service.message(R.string.overlay_unavailable)
        } catch (_: WindowManager.InvalidDisplayException) {
            service.message(R.string.overlay_unavailable)
        }
    }

    private fun resetInteraction() {
        settleAnimator?.cancel()
        settleAnimator = null
        cancelCapture()
        completeMenu(runAction = false)
        windows.hidePreview()
        handler.removeCallbacks(dim)
    }

    private fun clearWindows() {
        mode = OverlayMode.HIDDEN
        windows.hideInput()
        resetInteraction()
        windows.clear()
        geometry = null
        docking = null
    }
}

private val Direction.slot: Slot
    get() = when (this) {
        Direction.LEFT -> Slot.SWIPE_LEFT
        Direction.RIGHT -> Slot.SWIPE_RIGHT
        Direction.UP -> Slot.SWIPE_UP
        Direction.DOWN -> Slot.SWIPE_DOWN
    }

private fun BallWindowFrame.toRect() = Rect(left, top, left + size, top + size)
