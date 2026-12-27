package dev.thumbnav.app

import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.platform.BoundsPreviewRequest
import dev.thumbnav.app.platform.PrefsStore
import dev.thumbnav.app.platform.isThumbNavEnabled
import dev.thumbnav.app.platform.launchableApps
import dev.thumbnav.app.platform.message
import dev.thumbnav.app.platform.openAccessibilitySettings
import dev.thumbnav.app.platform.requestThumbNavTile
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
    private val accessibility by lazy { getSystemService(AccessibilityManager::class.java) }
    private val enabled = MutableStateFlow(false)
    private val apps = MutableStateFlow(emptyList<AppChoice>())
    private var appsQuery: Job? = null
    private val authorizationListener = AccessibilityManager.AccessibilityServicesStateChangeListener {
        refreshAuthorization()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshAuthorization()
        setContent {
            val prefs = store.prefs.collectAsStateWithLifecycle(initialValue = null).value
            val serviceEnabled = enabled.collectAsStateWithLifecycle().value
            val availableApps = apps.collectAsStateWithLifecycle().value
            val landscape = LocalConfiguration.current.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (prefs != null) {
                MaterialTheme {
                    SettingsScreen(
                        prefs, serviceEnabled, landscape, availableApps,
                        { next -> saveSettings(prefs, next) },
                        { openAccessibilitySettings() },
                        { requestThumbNavTile() },
                        { placement -> BoundsPreviewRequest.placement.value = placement },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        accessibility.addAccessibilityServicesStateChangeListener(mainExecutor, authorizationListener)
        refreshAuthorization()
    }

    override fun onResume() {
        super.onResume()
        refreshAuthorization()
        val context = applicationContext
        appsQuery?.cancel()
        appsQuery = lifecycleScope.launch {
            apps.value = withContext(Dispatchers.IO) { context.launchableApps() }
        }
    }

    override fun onStop() {
        accessibility.removeAccessibilityServicesStateChangeListener(authorizationListener)
        appsQuery?.cancel()
        BoundsPreviewRequest.placement.value = null
        super.onStop()
    }

    private fun refreshAuthorization() {
        enabled.value = accessibility.isThumbNavEnabled(this)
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
