package dev.thumbnav.app

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.accessibility.AccessibilityManager
import dev.thumbnav.app.platform.PrefsStore
import dev.thumbnav.app.platform.isThumbNavEnabled
import dev.thumbnav.app.platform.message
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ThumbNavTileService : TileService() {
    private val prefsStore by lazy { PrefsStore(this) }
    private val accessibility by lazy { getSystemService(AccessibilityManager::class.java) }
    private val authorizationListener = AccessibilityManager.AccessibilityServicesStateChangeListener {
        renderTile()
    }

    private var latestEnabled: Boolean? = null
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        if (listening != null) return
        accessibility.addAccessibilityServicesStateChangeListener(mainExecutor, authorizationListener)
        renderTile()
        listening = scope.launch {
            prefsStore.prefs.collect { prefs ->
                latestEnabled = prefs.enabled
                renderTile()
            }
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
        if (!accessibility.isThumbNavEnabled(this)) {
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
        accessibility.removeAccessibilityServicesStateChangeListener(authorizationListener)
        listening?.cancel()
        listening = null
        latestEnabled = null
    }

    private fun renderTile() {
        val tile = qsTile ?: return
        val authorized = accessibility.isThumbNavEnabled(this)
        val enabled = latestEnabled
        tile.state = when {
            !authorized -> Tile.STATE_INACTIVE
            enabled == null -> Tile.STATE_UNAVAILABLE
            enabled -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = when {
            !authorized -> getString(R.string.tile_needs_accessibility)
            enabled == true -> getString(R.string.tile_enabled)
            enabled == false -> getString(R.string.tile_disabled)
            else -> null
        }
        tile.updateTile()
    }

    private companion object {
        // The panel can unbind the service while a user-initiated write is in flight.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
