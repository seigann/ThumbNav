package dev.thumbnav.app.search

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.thumbnav.app.R
import dev.thumbnav.app.platform.OverlayDiagnostics
import dev.thumbnav.app.platform.message
import dev.thumbnav.app.platform.openLaunchableApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class AppSearchActivity : ComponentActivity() {
    private val repository by lazy { SearchRepository(applicationContext) }
    private val diagnostics by lazy { OverlayDiagnostics(applicationContext) }
    private val directory = MutableStateFlow<SearchDirectory?>(null)
    private val allowed = MutableStateFlow(false)
    private val pins by lazy { repository.preferences.map { it.pins() } }
    private var refreshJob: Job? = null
    private var token = 0L
    private var exiting = false
    private var visitingUsageSettings = false
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }
    private val appOps by lazy { getSystemService(android.app.AppOpsManager::class.java) }
    private val usagePermission = android.app.AppOpsManager.OnOpChangedListener { _, _ ->
        runOnUiThread { if (!exiting) refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = intent.getLongExtra(SearchPanelSession.Token, 0L)
        if (!permitted()) {
            close()
            return
        }
        SearchPanelSession.attach(token)
        enableEdgeToEdge()
        diagnostics.event("local-search-opened")
        lifecycleScope.launch {
            SearchPanelSession.state.collect {
                if (it != token) close()
            }
        }
        setContent {
            AppSearchSheet(
                directory.collectAsStateWithLifecycle().value,
                allowed.collectAsStateWithLifecycle().value,
                pins.collectAsStateWithLifecycle(initialValue = emptySet()).value,
                onDismiss = ::close,
                onUsage = {
                    visitingUsageSettings = true
                    if (!openUsageAccess()) {
                        visitingUsageSettings = false
                        message(R.string.settings_unavailable)
                    }
                },
                onLaunch = ::launchApp,
                onPin = { packageName ->
                    lifecycleScope.launch {
                        try {
                            repository.togglePin(packageName)
                        } catch (_: IOException) {
                            message(R.string.preferences_unavailable)
                        }
                    }
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, Context.RECEIVER_EXPORTED)
        appOps.startWatchingMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, packageName, usagePermission)
    }

    override fun onResume() {
        super.onResume()
        visitingUsageSettings = false
        if (permitted()) refresh() else close()
    }

    override fun onStop() {
        unregisterReceiver(packages)
        appOps.stopWatchingMode(usagePermission)
        refreshJob?.cancel()
        if (!visitingUsageSettings) close()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        close()
    }

    override fun onDestroy() {
        SearchPanelSession.close(token)
        super.onDestroy()
    }

    private fun permitted(): Boolean =
        !exiting && token != 0L && SearchPanelSession.state.value == token &&
            getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun refresh() {
        if (!permitted()) return
        val accessible = hasUsageAccess()
        allowed.value = accessible
        if (!accessible) directory.value = directory.value?.copy(used = emptyMap())
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            try {
                directory.value = withContext(Dispatchers.IO) { repository.snapshot(accessible) }
            } catch (_: IOException) {
                message(R.string.preferences_unavailable)
            }
        }
    }

    private fun launchApp(packageName: String) {
        if (!permitted()) return
        if (openLaunchableApp(packageName)) {
            diagnostics.event("local-search-launch-accepted")
        } else {
            message(R.string.app_unavailable)
        }
        close()
    }

    private fun close() {
        if (exiting) return
        exiting = true
        val decor = window.decorView
        decor.findFocus()?.clearFocus()
        WindowInsetsControllerCompat(window, decor).hide(WindowInsetsCompat.Type.ime())
        finish()
        SearchPanelSession.close(token)
    }
}
