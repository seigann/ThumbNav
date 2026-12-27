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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.thumbnav.app.R
import dev.thumbnav.app.gesture.Direction
import dev.thumbnav.app.gesture.DockingBounds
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
import dev.thumbnav.app.model.StashEdge
import dev.thumbnav.app.search.SearchPanelSession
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
    private val actions = SystemActions(service, diagnostics)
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
    private var feedbackResetKey by mutableIntStateOf(0)
    private var idle by mutableStateOf(false)
    private var deadlineMs: Long? = null
    private var stashAnimator: ValueAnimator? = null
    private var menuSession: Any? = null
    private val menuVisible get() = menuSession != null
    private var menuExpanded by mutableStateOf(false)
    private var menuApps by mutableStateOf(emptyList<AppChoice>())
    private var menuQuery: Job? = null
    private var menuAction: Binding? = null
    private var appIcons by mutableStateOf(emptyMap<String, ImageBitmap>())
    private var iconPackages = emptySet<String>()
    private var iconQuery: Job? = null
    private var previewBounds by mutableStateOf(ComposeRect.Zero)

    private fun placementFor(landscape: Boolean) = if (landscape) prefs.landscape else prefs.portrait

    private val tick = Runnable {
        deadlineMs = null
        if (requireInteraction()) {
            accept(tracker.tick(SystemClock.uptimeMillis()))
        }
    }
    private val dim = Runnable {
        if (requireInteraction() && !menuVisible && pointerId == MotionEvent.INVALID_POINTER_ID) {
            idle = true
            refreshIdlePosition()
        }
    }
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
                val bindingsChanged = prefs.bindings != it.bindings
                val ballSizeChanged = prefs.ballDp != it.ballDp
                prefs = it
                loaded = true
                synchronize()
                if (bindingsChanged) cancelCapture()
                updateBindingIcons()
                if (ballSizeChanged && idle && mode == OverlayMode.INTERACTIVE) refreshIdlePosition()
            }
        }
        scope.launch { BoundsPreviewRequest.placement.collect(::updatePreview) }
        scope.launch {
            SearchPanelSession.state.collect { session ->
                windows.setBallVisible(session == null)
                if (session != null) {
                    stopStashAnimation()
                    handler.removeCallbacks(dim)
                    windows.hidePreview()
                } else {
                    touchActivityEnded()
                }
            }
        }
    }

    fun configurationChanged() {
        SearchPanelSession.close()
        synchronize()
    }

    fun interrupt() {
        resetInteraction()
        placeVisual(restingCenter)
        idle = false
        synchronize()
        touchActivityEnded()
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
        val landscapeNow = isLandscape()
        val rotationNow = display?.rotation ?: -1
        val placement = placementFor(landscapeNow)
        val sameViewport = geometryNow == geometry && landscapeNow == landscape && rotationNow == rotation
        val previousPlacement = lastPlacement
        val sameLayout = sameViewport && prefs.touchDp == layoutTouchDp &&
            previousPlacement != null && placement.hasSameAnchorLayout(previousPlacement)

        val saved = pendingPosition
        // DataStore can emit the previous drop while a newer one is still being written.
        val dragWrite = isDragPositionWriteback(
            sameViewport && prefs.touchDp == layoutTouchDp, saved, previousPlacement, placement,
        )
        if (dragWrite) {
            if (saved != null && placement.x == saved.x && placement.y == saved.y) {
                pendingPosition = null
            }
        }
        lastPlacement = placement
        if (!modeChanged && (sameLayout || dragWrite)) {
            if (idle && mode == OverlayMode.INTERACTIVE &&
                (placement.pinned != previousPlacement?.pinned || placement.stashEdge != previousPlacement?.stashEdge)
            ) refreshIdlePosition()
            return
        }

        val restoringWindows = geometry == null
        if (!sameLayout && !dragWrite) {
            resetInteraction()
            pendingPosition = null
            geometry = geometryNow
            landscape = landscapeNow
            rotation = rotationNow
            layoutTouchDp = prefs.touchDp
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
                        feedbackResetKey = feedbackResetKey,
                        menuExpanded = menuExpanded,
                        appIcons = appIcons,
                    )
                }
            }
            if (restoringWindows) diagnostics.event("overlay-restored-${signal.name.lowercase(Locale.ROOT)}")
            if (nextMode == OverlayMode.INTERACTIVE) {
                idle = false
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
        if (SearchPanelSession.state.value != null) return false
        if (destroyed || !loaded || !prefs.enabled || mode != OverlayMode.INTERACTIVE) return false
        val display = displays.getDisplay(Display.DEFAULT_DISPLAY) ?: return false
        if (display.rotation != rotation || isLandscape() != landscape) return false
        return mode.permitsInteraction(screenGate(display.state == Display.STATE_ON, power.isInteractive, readKeyguard()))
    }

    private fun isLandscape() =
        service.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun requireInteraction(): Boolean {
        if (canInteract()) return true
        if (!destroyed && mode == OverlayMode.INTERACTIVE) synchronize()
        return false
    }

    private fun layout(viewport: OverlayGeometry, placement: Placement): DockingLayout {
        val bounds = viewport.bounds
        val safe = viewport.safe
        return DockingLayout(
            viewport.widthDp, viewport.heightDp, prefs.touchDp.toFloat(),
            placement.left, placement.right, placement.top, placement.bottom,
            screenBoundsDp = DockingBounds(
                left = (bounds.left - safe.left) / viewport.density,
                right = (bounds.right - safe.left) / viewport.density,
                top = (bounds.top - safe.top) / viewport.density,
                bottom = (bounds.bottom - safe.top) / viewport.density,
            ),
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
                if (pointerId != MotionEvent.INVALID_POINTER_ID) cancelCapture()
                feedbackResetKey++
                touchBindings = prefs.bindings
                val update = tracker.down(
                    event.eventTime,
                    Direction.entries.filterTo(mutableSetOf()) { isBound(it.slot) },
                    doubleTapEnabled = isBound(Slot.DOUBLE_TAP),
                )
                if (update.state.phase == GesturePhase.IDLE) {
                    // A late second down can dispatch the pending menu without taking a pointer.
                    accept(update)
                    return true
                }
                stopStashAnimation()
                downCenter = restingCenter
                pointerId = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                placeVisual(restingCenter)
                rawOffset = DpOffset.Zero
                handler.removeCallbacks(dim)
                idle = false
                accept(update)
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
    }

    private fun accept(update: GestureUpdate) {
        val next = update.state
        val previousPhase = phase
        val previousDirection = direction
        phase = next.phase
        direction = next.direction?.slot
        pull = if (next.phase == GesturePhase.SWIPING) rawOffset else DpOffset.Zero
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
            GestureEvent.DoubleTap -> {
                haptic(HapticPulse.COMMIT)
                executeTouch(Slot.DOUBLE_TAP)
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
        // Release the captured input anchor synchronously, including a same-side drop.
        placeVisual(restingCenter)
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

    private fun animateStash(target: DpOffset) {
        stopStashAnimation()
        if (visualCenter == target) return
        val slide = BallTravel(visualCenter, target)
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (!requireInteraction()) return@addUpdateListener
                placeVisual(slide.at(it.animatedFraction))
            }
        }
        stashAnimator = animator
        animator.start()
    }

    private fun refreshIdlePosition() {
        val placement = placementFor(landscape)
        val edge = when (placement.stashEdge) {
            StashEdge.PHYSICAL -> DockingLayout.StashEdge.PHYSICAL
            StashEdge.VIRTUAL -> DockingLayout.StashEdge.VIRTUAL
        }
        val position = docking?.stash(restingCenter, placement.pinned, edge, prefs.ballDp.toFloat()) ?: return
        if (placement.pinned) {
            stopStashAnimation()
            placeVisual(position.idleCenterDp)
        } else {
            animateStash(position.idleCenterDp)
        }
    }

    private fun stopStashAnimation() {
        stashAnimator?.cancel()
        stashAnimator = null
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
        viewport.bounds.width(),
    )

    private fun executeTouch(slot: Slot) {
        if (requireInteraction()) touchBindings[slot]?.let(actions::execute)
    }

    private fun haptic(pulse: HapticPulse) {
        if (prefs.haptics && canInteract()) service.pulse(pulse)
    }

    private fun cancelCapture() {
        val wasDragging = phase == GesturePhase.DRAGGING
        val hadGesture = pointerId != MotionEvent.INVALID_POINTER_ID || deadlineMs != null
        pointerId = MotionEvent.INVALID_POINTER_ID
        feedbackResetKey++
        accept(tracker.cancel())
        if (wasDragging) placeVisual(restingCenter)
        if (hadGesture) touchActivityEnded()
    }

    private fun captureLost() {
        cancelCapture()
        if (mode == OverlayMode.INTERACTIVE && !canInteract()) synchronize()
    }

    private fun touchActivityEnded() {
        handler.removeCallbacks(dim)
        if (!menuVisible && SearchPanelSession.state.value == null &&
            pointerId == MotionEvent.INVALID_POINTER_ID && mode == OverlayMode.INTERACTIVE
        ) {
            handler.postDelayed(dim, 2400L)
        }
    }

    private fun openMenu() {
        if (!requireInteraction()) return
        val viewport = geometry ?: return
        val safe = viewport.safe
        val bounds = viewport.bounds
        val session = Any()
        cancelCapture()
        handler.removeCallbacks(dim)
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
                            prefs, restingCenter.x * viewport.density, restingCenter.y * viewport.density,
                            menuExpanded,
                            { slot -> if (menuSession === session) beginMenuClose(prefs.bindings[slot]) },
                            { if (menuSession === session) beginMenuClose() },
                            menuApps,
                            { if (menuSession === session) completeMenu() },
                            pinned = placementFor(landscape).pinned,
                            onTogglePinned = {
                                if (menuSession === session && menuExpanded && requireInteraction()) togglePinned()
                            },
                            appIcons = appIcons,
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

    private fun updateBindingIcons() {
        val packages = prefs.bindings.values.asSequence()
            .filter { it.kind == ActionKind.APP }
            .map { it.packageName }
            .toSet()
        if (packages == iconPackages) return
        iconPackages = packages
        iconQuery?.cancel()
        appIcons = appIcons.filterKeys { it in packages }
        val missing = packages - appIcons.keys
        if (missing.isEmpty()) return
        iconQuery = scope.launch {
            val icons = withContext(Dispatchers.IO) { service.launchableIcons(missing) }
            appIcons = appIcons + icons
        }
    }

    private fun togglePinned() {
        val orientation = landscape
        scope.launch {
            try {
                store.togglePinned(orientation)
            } catch (_: IOException) {
                service.message(R.string.preferences_unavailable)
            }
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
        SearchPanelSession.close()
        stopStashAnimation()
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

private fun BallWindowFrame.toRect() = Rect(left, top, right, bottom)
