package dev.thumbnav.app.platform

import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.thumbnav.app.ThumbNavAccessibilityService
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.SystemServiceSetting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

// Activity, tile and accessibility service all run in the same app process.
internal object AccessibilityConnection {
    private val connection = MutableStateFlow<Any?>(null)
    val current = connection.asStateFlow()

    fun connected(session: Any) {
        connection.value = session
    }

    fun disconnected(session: Any) {
        connection.compareAndSet(session, null)
    }
}

internal class AccessibilityStatusMonitor(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val component = ComponentName(context, ThumbNavAccessibilityService::class.java)
    private val changes = MutableStateFlow(0)
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    val status = combine(changes, AccessibilityConnection.current) { _, connection ->
        AccessibilityStatus(readOwnSetting(), connected = connection != null)
    }

    fun start() {
        if (!observing) {
            try {
                resolver.registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                    false,
                    observer,
                )
                observing = true
            } catch (_: SecurityException) {
                // Some devices can restrict observation. Resume and own service callbacks still refresh.
            }
        }
        refresh()
    }

    fun stop() {
        if (!observing) return
        resolver.unregisterContentObserver(observer)
        observing = false
    }

    fun refresh() {
        changes.update { it + 1 }
    }

    private fun readOwnSetting(): SystemServiceSetting {
        val enabledComponents = try {
            Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        return ownServiceSetting(enabledComponents, component.flattenToString(), component.flattenToShortString())
    }
}

internal fun ownServiceSetting(
    enabledComponents: String?,
    ownFullName: String,
    ownShortName: String,
): SystemServiceSetting {
    if (enabledComponents == null) return SystemServiceSetting.UNKNOWN
    val entries = enabledComponents.splitToSequence(':').filter { it.isNotEmpty() }
    if (entries.any { it == ownFullName || it == ownShortName }) return SystemServiceSetting.ENABLED
    return if (entries.all { '/' in it && !it.startsWith('/') && !it.endsWith('/') }) {
        SystemServiceSetting.NOT_ENABLED
    } else {
        SystemServiceSetting.UNKNOWN
    }
}
