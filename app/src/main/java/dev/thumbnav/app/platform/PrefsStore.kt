package dev.thumbnav.app.platform

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.DefaultPrefs
import dev.thumbnav.app.model.Placement
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import dev.thumbnav.app.model.StashEdge
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

private val Context.thumbNavDataStore by preferencesDataStore(
    name = "thumbnav",
    produceMigrations = { listOf(DoubleTapMigration) },
)

internal object DoubleTapMigration : DataMigration<Preferences> {
    private val oldKind = stringPreferencesKey("binding_HOLD_UP_kind")
    private val oldPackage = stringPreferencesKey("binding_HOLD_UP_package")
    private val newKind = stringPreferencesKey("binding_DOUBLE_TAP_kind")
    private val newPackage = stringPreferencesKey("binding_DOUBLE_TAP_package")

    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        newKind !in currentData && oldKind in currentData

    override suspend fun migrate(currentData: Preferences): Preferences {
        if (!shouldMigrate(currentData)) return currentData
        return currentData.toMutablePreferences().apply {
            // Keep the original keys for recovery, including NONE and any stored app package.
            this[newKind] = requireNotNull(currentData[oldKind])
            val packageName = currentData[oldPackage]
            if (packageName == null) remove(newPackage) else this[newPackage] = packageName
        }.toPreferences()
    }

    override suspend fun cleanUp() = Unit
}

internal class PrefsStore(context: Context) {
    private val store = context.applicationContext.thumbNavDataStore
    private val searchByDefault = Build.MODEL == "TB323FU"

    val prefs: Flow<Prefs> = store.data
        .retryWhen { cause, _ ->
            if (cause !is IOException) return@retryWhen false
            delay(1.seconds)
            true
        }
        .map { decodePrefs(it, searchByDefault) }

    suspend fun toggleEnabled() {
        store.edit { it[Keys.enabled] = !(it[Keys.enabled] ?: DefaultPrefs.enabled) }
    }

    suspend fun togglePinned(landscape: Boolean) {
        val keys = if (landscape) Keys.landscape else Keys.portrait
        val defaults = if (landscape) DefaultPrefs.landscape else DefaultPrefs.portrait
        store.edit { it[keys.pinned] = !(it[keys.pinned] ?: defaults.pinned) }
    }

    suspend fun savePosition(landscape: Boolean, x: Float, y: Float) {
        val keys = if (landscape) Keys.landscape else Keys.portrait
        store.edit {
            it[keys.x] = x.coerceIn(0f, 1f)
            it[keys.y] = y.coerceIn(0f, 1f)
        }
    }

    // Apply only fields edited in settings, so a stale screen snapshot cannot undo a tile tap
    // or move the ball back to the location shown before a drag.
    suspend fun applyChanges(before: Prefs, after: Prefs) {
        store.edit { values ->
            values.change(Keys.enabled, before.enabled, after.enabled)
            values.change(Keys.ballDp, before.ballDp, after.ballDp.coerceIn(30, 52))
            values.change(Keys.touchDp, before.touchDp, after.touchDp.coerceIn(52, 80))
            values.change(Keys.idleAlpha, before.idleAlpha, after.idleAlpha.bounded(before.idleAlpha, 0.10f, 0.85f))
            values.change(Keys.haptics, before.haptics, after.haptics)
            Keys.landscape.applyChanges(values, before.landscape, after.landscape)
            Keys.portrait.applyChanges(values, before.portrait, after.portrait)
            for (slot in Slot.entries) {
                val fallback = DefaultPrefs.bindings.getValue(slot)
                val old = before.bindings[slot] ?: fallback
                val new = after.bindings[slot] ?: fallback
                if (old != new) values.writeBinding(slot, new)
            }
        }
    }
}

internal fun MutablePreferences.writeBinding(slot: Slot, binding: Binding) {
    // Keep the original down binding readable by 0.2 when the trial search is selected.
    if (binding.kind == ActionKind.SEARCH_APPS || binding.kind == ActionKind.LOCAL_APP_SEARCH) {
        require(slot == Slot.SWIPE_DOWN)
        val local = binding.kind == ActionKind.LOCAL_APP_SEARCH
        this[if (local) Keys.localSearchDownOverride else Keys.searchDownOverride] = true
        remove(if (local) Keys.searchDownOverride else Keys.localSearchDownOverride)
        return
    }
    if (slot == Slot.SWIPE_DOWN) {
        remove(Keys.searchDownOverride)
        remove(Keys.localSearchDownOverride)
    }
    val stored = binding.normalized()
    this[Keys.kinds.getValue(slot)] = stored.kind.name
    this[Keys.packages.getValue(slot)] = stored.packageName
}

internal fun decodePrefs(values: Preferences, searchByDefault: Boolean = false): Prefs {
    val defaults = DefaultPrefs
    return Prefs(
        enabled = values[Keys.enabled] ?: defaults.enabled,
        landscape = Keys.landscape.read(values, defaults.landscape),
        portrait = Keys.portrait.read(values, defaults.portrait),
        ballDp = (values[Keys.ballDp] ?: defaults.ballDp).coerceIn(30, 52),
        touchDp = (values[Keys.touchDp] ?: defaults.touchDp).coerceIn(52, 80),
        idleAlpha = values[Keys.idleAlpha].bounded(defaults.idleAlpha, 0.10f, 0.85f),
        haptics = values[Keys.haptics] ?: defaults.haptics,
        bindings = Slot.entries.associateWith { slot ->
            val kindName = values[Keys.kinds.getValue(slot)]
            val kind = ActionKind.entries.firstOrNull {
                it.name == kindName && it != ActionKind.SEARCH_APPS && it != ActionKind.LOCAL_APP_SEARCH
            }
            when {
                slot == Slot.SWIPE_DOWN && values[Keys.searchDownOverride] == true -> Binding(ActionKind.SEARCH_APPS)
                slot == Slot.SWIPE_DOWN && (values[Keys.localSearchDownOverride] == true ||
                    (searchByDefault && kindName == null)) -> Binding(ActionKind.LOCAL_APP_SEARCH)
                kind == null -> defaults.bindings.getValue(slot)
                else -> Binding(kind, values[Keys.packages.getValue(slot)].orEmpty()).normalized()
            }
        },
    )
}

private object Keys {
    val enabled = booleanPreferencesKey("enabled")
    val searchDownOverride = booleanPreferencesKey("trial_search_down")
    val localSearchDownOverride = booleanPreferencesKey("local_search_down")
    val ballDp = intPreferencesKey("ball_dp")
    val touchDp = intPreferencesKey("touch_dp")
    val idleAlpha = floatPreferencesKey("idle_alpha")
    val haptics = booleanPreferencesKey("haptics")
    val landscape = PlacementKeys("landscape")
    val portrait = PlacementKeys("portrait")
    val kinds = Slot.entries.associateWith { stringPreferencesKey("binding_${it.name}_kind") }
    val packages = Slot.entries.associateWith { stringPreferencesKey("binding_${it.name}_package") }
}

private class PlacementKeys(prefix: String) {
    val x = floatPreferencesKey("${prefix}_x")
    val y = floatPreferencesKey("${prefix}_y")
    private val left = floatPreferencesKey("${prefix}_left")
    private val right = floatPreferencesKey("${prefix}_right")
    private val top = floatPreferencesKey("${prefix}_top")
    private val bottom = floatPreferencesKey("${prefix}_bottom")
    val pinned = booleanPreferencesKey("${prefix}_pinned")
    private val stashEdge = stringPreferencesKey("${prefix}_stash_edge")

    fun read(values: Preferences, defaults: Placement) = Placement(
        x = values[x].bounded(defaults.x, 0f, 1f),
        y = values[y].bounded(defaults.y, 0f, 1f),
        left = values[left].bounded(defaults.left, 0f, 0.35f),
        right = values[right].bounded(defaults.right, 0f, 0.35f),
        top = values[top].bounded(defaults.top, 0f, 0.35f),
        bottom = values[bottom].bounded(defaults.bottom, 0f, 0.35f),
        pinned = values[pinned] ?: defaults.pinned,
        stashEdge = StashEdge.entries.firstOrNull { it.name == values[stashEdge] } ?: defaults.stashEdge,
    )

    fun applyChanges(values: MutablePreferences, before: Placement, after: Placement) {
        values.change(x, before.x, after.x.bounded(before.x, 0f, 1f))
        values.change(y, before.y, after.y.bounded(before.y, 0f, 1f))
        values.change(left, before.left, after.left.bounded(before.left, 0f, 0.35f))
        values.change(right, before.right, after.right.bounded(before.right, 0f, 0.35f))
        values.change(top, before.top, after.top.bounded(before.top, 0f, 0.35f))
        values.change(bottom, before.bottom, after.bottom.bounded(before.bottom, 0f, 0.35f))
        values.change(pinned, before.pinned, after.pinned)
        values.change(stashEdge, before.stashEdge.name, after.stashEdge.name)
    }
}

private fun Float?.bounded(default: Float, low: Float, high: Float): Float =
    if (this != null && isFinite()) coerceIn(low, high) else default

private fun Binding.normalized(): Binding = when {
    kind != ActionKind.APP -> Binding(kind)
    packageName.isBlank() -> Binding(ActionKind.NONE)
    else -> this
}

private fun <T> MutablePreferences.change(key: Preferences.Key<T>, before: T, after: T) {
    if (before != after) this[key] = after
}
