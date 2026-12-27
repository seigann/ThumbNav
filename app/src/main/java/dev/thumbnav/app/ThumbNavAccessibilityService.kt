package dev.thumbnav.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import dev.thumbnav.app.platform.AccessibilityConnection
import dev.thumbnav.app.platform.OverlayController

class ThumbNavAccessibilityService : AccessibilityService() {
    private var overlay: OverlayController? = null
    private val connectionSession = Any()

    override fun onServiceConnected() {
        super.onServiceConnected()
        finishSession()
        overlay = OverlayController(this)
        AccessibilityConnection.connected(connectionSession)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        overlay?.interrupt()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.configurationChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityConnection.disconnected(connectionSession)
        finishSession()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityConnection.disconnected(connectionSession)
        finishSession()
        super.onDestroy()
    }

    private fun finishSession() {
        overlay?.destroy()
        overlay = null
    }
}
