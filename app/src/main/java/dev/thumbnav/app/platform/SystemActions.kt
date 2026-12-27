package dev.thumbnav.app.platform

import android.accessibilityservice.AccessibilityService
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.thumbnav.app.R
import dev.thumbnav.app.ThumbNavTileService
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.search.SearchPanelSession
import java.text.Collator

internal fun Context.message(resource: Int) {
    Toast.makeText(applicationContext, resource, Toast.LENGTH_SHORT).show()
}

internal fun Context.launchableApps(): List<AppChoice> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0L))
        .asSequence()
        .filter { it.activityInfo.exported && it.activityInfo.packageName != packageName }
        .map { AppChoice(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
        .distinctBy(AppChoice::packageName)
        .sortedWith(compareBy(Collator.getInstance(), AppChoice::label))
        .toList()
}

internal fun Context.launchableIcons(packages: Set<String>): Map<String, ImageBitmap> {
    val size = (48 * resources.displayMetrics.density + 0.5f).toInt().coerceAtLeast(1)
    return buildMap {
        for (packageName in packages) {
            val launcher = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
            val activity = packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0L))
                .firstOrNull { it.activityInfo.exported } ?: continue
            val icon = activity.loadIcon(packageManager)
            put(packageName, icon.toBitmap(size, size).asImageBitmap())
        }
    }
}

internal class SystemActions(
    private val service: AccessibilityService,
    private val diagnostics: OverlayDiagnostics,
) {
    fun execute(binding: Binding) {
        val global = when (binding.kind) {
            ActionKind.NONE -> return
            ActionKind.APP -> {
                if (!service.openLaunchableApp(binding.packageName)) service.message(R.string.app_unavailable)
                return
            }
            ActionKind.LOCAL_APP_SEARCH -> {
                if (!SearchPanelSession.open(service)) service.message(R.string.local_search_unavailable)
                return
            }
            ActionKind.SEARCH_APPS -> {
                searchApps()
                return
            }
            ActionKind.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            ActionKind.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            ActionKind.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            ActionKind.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        }
        if (!service.performGlobalAction(global)) {
            service.message(
                if (binding.kind == ActionKind.QUICK_SETTINGS) R.string.quick_settings_unavailable
                else R.string.action_unavailable,
            )
        }
    }

    private fun searchApps() {
        val action = AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS
        val available = service.systemActions.any { it.id == action }
        val performed = available && service.performGlobalAction(action)
        diagnostics.event(
            when {
                performed -> "app-search-action-accepted"
                available -> "app-search-action-rejected"
                else -> "app-search-action-unavailable"
            },
        )
        if (!performed) service.message(R.string.app_search_unavailable)
    }

}

internal fun Context.openLaunchableApp(packageName: String): Boolean {
    if (packageName.isBlank()) return false
    val launcher = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setPackage(packageName)
    val target = packageManager.queryIntentActivities(
        launcher,
        PackageManager.ResolveInfoFlags.of(0L),
    ).firstOrNull { it.activityInfo.exported }?.activityInfo ?: return false
    launcher.component = ComponentName(target.packageName, target.name)
    launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    return startSafely(launcher)
}

internal fun Context.openAccessibilitySettings() {
    if (!startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
        message(R.string.settings_unavailable)
    }
}

internal fun Context.requestThumbNavTile() {
    val manager = getSystemService(StatusBarManager::class.java)
    if (manager == null) {
        message(R.string.tile_request_failed)
        return
    }
    try {
        manager.requestAddTileService(
            ComponentName(this, ThumbNavTileService::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_thumbnav_tile),
            mainExecutor,
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
                else -> message(R.string.tile_request_failed)
            }
        }
    } catch (_: IllegalArgumentException) {
        message(R.string.tile_request_failed)
    } catch (_: IllegalStateException) {
        message(R.string.tile_request_failed)
    }
}

internal enum class HapticPulse(val millis: Long) {
    TAP(5), DIRECTION(9), COMMIT(22), UNLOCK(28),
}

internal fun Context.pulse(haptic: HapticPulse) {
    val vibrator = getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
    if (vibrator.hasVibrator()) {
        vibrator.vibrate(VibrationEffect.createOneShot(haptic.millis, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

internal fun Context.startSafely(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
