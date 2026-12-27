package dev.thumbnav.app.platform

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

internal class OverlayWindows(
    private val context: Context,
    private val diagnostics: OverlayDiagnostics,
) : SavedStateRegistryOwner {
    private val manager = context.getSystemService(WindowManager::class.java)
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry get() = savedState.savedStateRegistry

    private var artwork: ComposeView? = null
    private var input: InputView? = null
    private var menu: ComposeView? = null
    private var preview: ComposeView? = null

    init {
        savedState.performAttach()
        savedState.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun geometry(): OverlayGeometry {
        val metrics = manager.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val safe = Rect(
            bounds.left + insets.left,
            bounds.top + insets.top,
            bounds.right - insets.right,
            bounds.bottom - insets.bottom,
        )
        return OverlayGeometry(bounds, safe, metrics.density)
    }

    fun showBall(
        artworkRect: Rect,
        inputRect: Rect?,
        onTouch: (MotionEvent) -> Boolean,
        onCaptureLost: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        if (inputRect == null) hideInput()
        try {
            if (artwork == null) {
                artwork = compose(content).also {
                    it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    addComposeWindow(it, artworkRect, ART_FLAGS, "Artwork")
                }
            }
            if (inputRect != null && input == null) {
                input = InputView(context, onTouch, onCaptureLost, diagnostics).also {
                    manager.addView(it, params(inputRect, INPUT_FLAGS, "Touch"))
                }
            }
            artwork?.let { updateRect(it, artworkRect) }
            if (inputRect != null) input?.let { updateRect(it, inputRect) }
        } catch (failure: RuntimeException) {
            removeBall()
            throw failure
        }
    }

    fun moveBall(artworkRect: Rect, inputRect: Rect) {
        artwork?.let { updateRect(it, artworkRect) }
        input?.let { updateRect(it, inputRect) }
    }

    fun showMenu(
        rect: Rect,
        onBack: () -> Unit,
        onFocusLost: () -> Unit,
        allowInteraction: () -> Boolean,
        content: @Composable () -> Unit,
    ) {
        if (menu != null) return
        // ComposeView is final. Use a containing Android view to track focus and back.
        val root = MenuFrame(context, onBack, onFocusLost, allowInteraction)
        val child = compose(content)
        root.addView(child, android.widget.FrameLayout.LayoutParams(-1, -1))
        try {
            addComposeWindow(root, rect, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, "Menu")
            menu = child
            diagnostics.event("menu-window-added")
            artwork?.visibility = View.INVISIBLE
            input?.visibility = View.INVISIBLE
        } catch (failure: RuntimeException) {
            child.disposeComposition()
            throw failure
        }
    }

    fun hideMenu() {
        val current = menu ?: return
        menu = null
        val root = current.parent as? MenuFrame ?: return
        root.forgetFocus()
        manager.removeViewImmediate(root)
        diagnostics.event("menu-window-removed")
        current.disposeComposition()
        artwork?.visibility = View.VISIBLE
        input?.visibility = View.VISIBLE
    }

    fun clear() {
        hideMenu()
        hidePreview()
        removeBall()
    }

    fun hideInput() {
        val current = input ?: return
        input = null
        manager.removeViewImmediate(current)
    }

    fun showPreview(rect: Rect, content: @Composable () -> Unit) {
        if (preview != null) return
        val view = compose(content)
        addComposeWindow(view, rect, ART_FLAGS, "Preview")
        preview = view
    }

    fun hidePreview() {
        val view = preview ?: return
        preview = null
        manager.removeViewImmediate(view)
        view.disposeComposition()
    }

    fun destroy() {
        clear()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }

    private fun removeBall() {
        val artworkView = artwork
        hideInput()
        artwork = null
        if (artworkView != null) manager.removeViewImmediate(artworkView)
        artworkView?.disposeComposition()
    }

    private fun compose(content: @Composable () -> Unit) = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent(content)
    }

    private fun addComposeWindow(root: View, rect: Rect, flags: Int, title: String) {
        // Compose starts the window recomposer at the attached root, including MenuFrame
        // when the ComposeView is nested inside it.
        root.setViewTreeLifecycleOwner(this)
        root.setViewTreeSavedStateRegistryOwner(this)
        manager.addView(root, params(rect, flags, title))
    }

    private fun updateRect(view: View, rect: Rect) {
        val layout = view.layoutParams as WindowManager.LayoutParams
        if (layout.x == rect.left && layout.y == rect.top &&
            layout.width == rect.width() && layout.height == rect.height()
        ) return
        layout.x = rect.left
        layout.y = rect.top
        layout.width = rect.width()
        layout.height = rect.height()
        manager.updateViewLayout(view, layout)
    }

    @SuppressLint("RtlHardcoded") // Coordinates are relative to the visual left of the display.
    private fun params(rect: Rect, flags: Int, title: String) = WindowManager.LayoutParams(
        rect.width(),
        rect.height(),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        x = rect.left
        y = rect.top
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setTitle("ThumbNav:$title")
    }

    private class InputView(
        context: Context,
        private val receive: (MotionEvent) -> Boolean,
        private val onCaptureLost: () -> Unit,
        private val diagnostics: OverlayDiagnostics,
    ) : View(context) {
        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        @SuppressLint("ClickableViewAccessibility") // Raw pointer surface; settings use native controls.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val accepted = receive(event)
            if (accepted && event.actionMasked == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(event)
            return accepted
        }

        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            diagnostics.event(if (visibility == VISIBLE) "touch-window-visible" else "touch-window-hidden")
            if (visibility != VISIBLE) onCaptureLost()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            diagnostics.event("touch-window-attached")
        }

        override fun onDetachedFromWindow() {
            diagnostics.event("touch-window-detached")
            super.onDetachedFromWindow()
        }
    }

    private class MenuFrame(
        context: Context,
        dismiss: () -> Unit,
        private val onFocusLost: () -> Unit,
        private val allowInteraction: () -> Boolean,
    ) : android.widget.FrameLayout(context) {
        private val back = android.window.OnBackInvokedCallback { dismiss() }
        private var hadFocus = false

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                back,
            )
        }

        override fun onDetachedFromWindow() {
            findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(back)
            super.onDetachedFromWindow()
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus && hadFocus) post {
                if (isAttachedToWindow && !hasWindowFocus()) onFocusLost()
            }
            hadFocus = hasWindowFocus
        }

        fun forgetFocus() {
            hadFocus = false
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
            allowInteraction() && super.dispatchTouchEvent(event)

        override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
            allowInteraction() && super.dispatchKeyEvent(event)

        // Keep touches in the menu window during both expansion and contraction.
        @SuppressLint("ClickableViewAccessibility") // The Compose menu supplies the clickable controls.
        override fun onTouchEvent(event: MotionEvent): Boolean = true
    }

    private companion object {
        const val INPUT_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH
        const val ART_FLAGS = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }
}

internal data class OverlayGeometry(val bounds: Rect, val safe: Rect, val density: Float) {
    val widthDp: Float get() = safe.width() / density
    val heightDp: Float get() = safe.height() / density

    fun centeredRect(centerXDp: Float, centerYDp: Float, sizeDp: Int): Rect {
        val size = (sizeDp * density).roundToInt().coerceAtLeast(1)
        val left = safe.left - bounds.left + (centerXDp * density).roundToInt() - size / 2
        val top = safe.top - bounds.top + (centerYDp * density).roundToInt() - size / 2
        return Rect(left, top, left + size, top + size)
    }
}
