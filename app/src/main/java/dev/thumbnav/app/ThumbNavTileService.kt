package dev.thumbnav.app

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.SystemServiceSetting
import dev.thumbnav.app.platform.AccessibilityConnection
import dev.thumbnav.app.platform.AccessibilityStatusMonitor
import dev.thumbnav.app.platform.PrefsStore
import dev.thumbnav.app.platform.message
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ThumbNavTileService : TileService() {
    private val prefsStore by lazy { PrefsStore(this) }
    private val accessibility by lazy { AccessibilityStatusMonitor(this) }
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        if (listening != null) return
        accessibility.start()
        qsTile?.apply {
            state = Tile.STATE_UNAVAILABLE
            subtitle = null
            updateTile()
        }
        listening = scope.launch {
            accessibility.status.combine(prefsStore.prefs) { status, prefs ->
                status to prefs.enabled
            }.collect { (status, displayRequested) -> renderTile(status, displayRequested) }
        }
    }

    override fun onStopListening() {
        stopObserving()
        super.onStopListening()
    }

    override fun onDestroy() {
        stopObserving()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (AccessibilityConnection.current.value == null) {
            val settings = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, settings, PendingIntent.FLAG_IMMUTABLE),
            )
            return
        }
        scope.launch {
            try {
                prefsStore.toggleEnabled()
            } catch (_: IOException) {
                message(R.string.preferences_unavailable)
            }
        }
    }

    private fun stopObserving() {
        accessibility.stop()
        listening?.cancel()
        listening = null
    }

    private fun renderTile(status: AccessibilityStatus, displayRequested: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (status.connected && displayRequested) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val subtitle = when {
            status.connected -> if (displayRequested) R.string.tile_enabled else R.string.tile_disabled
            status.systemSetting == SystemServiceSetting.NOT_ENABLED -> R.string.tile_needs_accessibility
            status.systemSetting == SystemServiceSetting.ENABLED -> R.string.tile_waiting_connection
            else -> R.string.tile_accessibility_unknown
        }
        tile.subtitle = getString(subtitle)
        tile.updateTile()
    }

    private companion object {
        // The panel can unbind the service while a user-initiated write is in flight.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
