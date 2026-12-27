package dev.thumbnav.app.platform

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/** Debug APKs record only overlay transitions and whether their own input arrived. */
internal class OverlayDiagnostics(context: Context) {
    private val enabled = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private var lastGate: String? = null

    fun gate(state: String) {
        if (lastGate == state) return
        lastGate = state
        event(state)
    }

    fun event(name: String) {
        if (enabled) Log.d("ThumbNavOverlay", name)
    }
}
