package dev.thumbnav.app.search

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.text.Transliterator
import android.os.Process
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.thumbnav.app.platform.startSafely
import kotlinx.coroutines.flow.first
import java.text.Collator

private val Context.searchData by preferencesDataStore("local_app_search")

internal fun Context.hasUsageAccess(): Boolean =
    getSystemService(AppOpsManager::class.java)
        .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
        AppOpsManager.MODE_ALLOWED

internal fun Context.openUsageAccess(): Boolean = startSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

internal data class SearchApp(
    val packageName: String,
    val label: String,
    val terms: SearchTerms,
    val icon: ImageBitmap,
)

internal data class SearchDirectory(val apps: List<SearchApp>, val used: Map<String, UsageTotal>)

internal class SearchRepository(private val context: Context) {
    private val store = context.searchData

    val preferences = store.data

    suspend fun snapshot(includeUsage: Boolean): SearchDirectory {
        val apps = appDirectory()
        val allowed = apps.mapTo(mutableSetOf()) { it.packageName }
        if (!includeUsage || !context.hasUsageAccess()) {
            // Preserve manual pins and discard private rankings after observed revocation.
            val saved = store.data.first()
            if (Cursor in saved) store.edit { it.clearRanking() }
            return SearchDirectory(apps, emptyMap())
        }

        val now = System.currentTimeMillis()
        val values = store.edit { value ->
            val history = value.readHistory()
            if (history.asOf == now) return@edit
            val manager = context.getSystemService(UsageStatsManager::class.java)
            val query = UsageEventsQuery.Builder(history.readFrom(now), now)
                .setEventTypes(UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP)
                .build()
            val events = try {
                manager.queryEvents(query)
            } catch (_: SecurityException) {
                null
            }
            if (events != null && context.hasUsageAccess()) {
                val updated = history.accumulate(now, allowed, events.foregroundChanges(allowed))
                value.writeHistory(updated)
            }
        }
        return SearchDirectory(apps, values.readHistory().totals().takeIf { context.hasUsageAccess() }.orEmpty())
    }

    suspend fun togglePin(packageName: String) {
        store.edit { it.togglePin(packageName) }
    }

    private fun appDirectory(): List<SearchApp> {
        val pm = context.packageManager
        val flags = PackageManager.ResolveInfoFlags.of(0)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val homes = pm.queryIntentActivities(home, flags).mapTo(mutableSetOf()) { it.activityInfo.packageName }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val transliterator = Transliterator.getInstance("Han-Latin")
        val iconSize = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        return pm.queryIntentActivities(launcher, flags).asSequence()
            .filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName &&
                it.activityInfo.packageName !in homes }
            .distinctBy { it.activityInfo.packageName }
            .map {
                val label = it.loadLabel(pm).toString()
                SearchApp(it.activityInfo.packageName, label, SearchTerms.from(label, transliterator::transliterate),
                    it.loadIcon(pm).toBitmap(iconSize, iconSize).asImageBitmap())
            }
            .sortedWith(compareBy(Collator.getInstance(), SearchApp::label).thenBy(SearchApp::packageName))
            .toList()
    }

    private fun UsageEvents.foregroundChanges(allowed: Set<String>) = sequence {
        val event = UsageEvents.Event()
        while (hasNextEvent() && getNextEvent(event)) {
            val candidate = if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) event.packageName else null
            if (candidate != context.packageName) {
                yield(ForegroundChange(event.timeStamp, candidate?.takeIf { it in allowed }))
            }
        }
    }
}

private val Pins = stringSetPreferencesKey("pins")
private val Cursor = longPreferencesKey("usage_cursor")
private val Foreground = stringPreferencesKey("current_foreground")
private val Order = longPreferencesKey("usage_order")
private val Buckets = stringSetPreferencesKey("minute_counts")

internal fun Preferences.pins() = this[Pins].orEmpty()

internal fun Preferences.readHistory(): UsageHistory {
    val buckets = this[Buckets].orEmpty().mapNotNull { row ->
        val items = row.split('|')
        if (items.size != 4) return@mapNotNull null
        val minute = items[0].toLongOrNull() ?: return@mapNotNull null
        val count = items[2].toIntOrNull() ?: return@mapNotNull null
        val order = items[3].toLongOrNull() ?: return@mapNotNull null
        UsageBucket(minute, items[1]) to UsageTotal(count, order)
    }.toMap()
    return UsageHistory(this[Cursor] ?: 0, this[Foreground], this[Order] ?: 0, buckets)
}

internal fun MutablePreferences.togglePin(packageName: String) {
    val previous = pins()
    this[Pins] = if (packageName in previous) previous - packageName else previous + packageName
}

internal fun MutablePreferences.clearRanking() {
    remove(Cursor)
    remove(Foreground)
    remove(Order)
    remove(Buckets)
}

internal fun MutablePreferences.writeHistory(history: UsageHistory) {
    this[Cursor] = history.asOf
    this[Order] = history.order
    if (history.foreground == null) remove(Foreground) else this[Foreground] = history.foreground
    this[Buckets] = history.buckets.mapTo(mutableSetOf()) { (key, total) ->
        "${key.minute}|${key.packageName}|${total.count}|${total.order}"
    }
}
