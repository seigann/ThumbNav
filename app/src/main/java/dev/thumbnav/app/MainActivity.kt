package dev.thumbnav.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.SystemServiceSetting
import dev.thumbnav.app.platform.AccessibilityStatusMonitor
import dev.thumbnav.app.platform.BoundsPreviewRequest
import dev.thumbnav.app.platform.PrefsStore
import dev.thumbnav.app.platform.launchableApps
import dev.thumbnav.app.platform.message
import dev.thumbnav.app.platform.openAccessibilitySettings
import dev.thumbnav.app.platform.requestThumbNavTile
import dev.thumbnav.app.search.hasUsageAccess
import dev.thumbnav.app.search.openUsageAccess
import dev.thumbnav.app.ui.SettingsScreen
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val store by lazy { PrefsStore(this) }
    private val accessibility by lazy { AccessibilityStatusMonitor(this) }
    private val apps = MutableStateFlow(emptyList<AppChoice>())
    private var appsQuery: Job? = null
    private val usageAllowed = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = store.prefs.collectAsStateWithLifecycle(initialValue = null).value
            val serviceStatus = accessibility.status.collectAsStateWithLifecycle(
                initialValue = AccessibilityStatus(SystemServiceSetting.UNKNOWN, connected = false),
            ).value
            val availableApps = apps.collectAsStateWithLifecycle().value
            val landscape = LocalConfiguration.current.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (prefs != null) {
                MaterialTheme {
                    SettingsScreen(
                        prefs, serviceStatus, landscape, availableApps,
                        { next -> saveSettings(prefs, next) },
                        { openAccessibilitySettings() },
                        { requestThumbNavTile() },
                        { placement -> BoundsPreviewRequest.placement.value = placement },
                        usageAllowed = usageAllowed.collectAsStateWithLifecycle().value,
                        onUsageAccess = { if (!openUsageAccess()) message(R.string.settings_unavailable) },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        accessibility.start()
    }

    override fun onResume() {
        super.onResume()
        accessibility.refresh()
        usageAllowed.value = hasUsageAccess()
        val context = applicationContext
        appsQuery?.cancel()
        appsQuery = lifecycleScope.launch {
            apps.value = withContext(Dispatchers.IO) { context.launchableApps() }
        }
    }

    override fun onStop() {
        accessibility.stop()
        appsQuery?.cancel()
        BoundsPreviewRequest.placement.value = null
        super.onStop()
    }

    private fun saveSettings(before: Prefs, after: Prefs) {
        val context = applicationContext
        val prefsStore = store
        writes.launch {
            try {
                prefsStore.applyChanges(before, after)
            } catch (_: IOException) {
                context.message(R.string.preferences_unavailable)
            }
        }
    }

    private companion object {
        val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
