package dev.thumbnav.app.platform

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppSearchBindingTest {
    private val downKind = stringPreferencesKey("binding_SWIPE_DOWN_kind")
    private val downPackage = stringPreferencesKey("binding_SWIPE_DOWN_package")

    @Test
    fun defaultSearchAppliesOnlyOnTargetAndOnlyToAnUnsetDownBinding() {
        assertEquals(ActionKind.QUICK_SETTINGS, decodePrefs(preferencesOf()).bindings[Slot.SWIPE_DOWN]?.kind)
        val target = decodePrefs(preferencesOf(), searchByDefault = true)
        assertEquals(ActionKind.LOCAL_APP_SEARCH, target.bindings[Slot.SWIPE_DOWN]?.kind)
        assertEquals(ActionKind.QUICK_SETTINGS, target.bindings[Slot.MENU_BOTTOM]?.kind)

        for (kind in listOf(ActionKind.NONE, ActionKind.RECENTS, ActionKind.QUICK_SETTINGS)) {
            val existing = preferencesOf(downKind to kind.name)
            assertEquals(kind, decodePrefs(existing, searchByDefault = true).bindings[Slot.SWIPE_DOWN]?.kind)
        }
    }

    @Test
    fun choosingTrialSearchLeavesAnOriginalAppBindingIntactForRollback() {
        val original = Binding(ActionKind.APP, "example.test.launcher")
        val values = preferencesOf(downKind to original.kind.name, downPackage to original.packageName)
            .toMutablePreferences()
        assertEquals(original, decodePrefs(values, searchByDefault = true).bindings[Slot.SWIPE_DOWN])

        values.writeBinding(Slot.SWIPE_DOWN, Binding(ActionKind.SEARCH_APPS))
        assertEquals(ActionKind.SEARCH_APPS, decodePrefs(values).bindings[Slot.SWIPE_DOWN]?.kind)
        assertEquals(original.kind.name, values[downKind])
        assertEquals(original.packageName, values[downPackage])

        values.remove(androidx.datastore.preferences.core.booleanPreferencesKey("trial_search_down"))
        assertEquals(original, decodePrefs(values).bindings[Slot.SWIPE_DOWN])
    }

    @Test
    fun selectingLocalOrSystemSearchPreservesAnExistingLegacyDownBinding() {
        val values = preferencesOf(downKind to ActionKind.BACK.name).toMutablePreferences()
        values.writeBinding(Slot.SWIPE_DOWN, Binding(ActionKind.LOCAL_APP_SEARCH))
        assertEquals(ActionKind.LOCAL_APP_SEARCH, decodePrefs(values).bindings[Slot.SWIPE_DOWN]?.kind)
        values.writeBinding(Slot.SWIPE_DOWN, Binding(ActionKind.SEARCH_APPS))
        assertEquals(ActionKind.SEARCH_APPS, decodePrefs(values).bindings[Slot.SWIPE_DOWN]?.kind)
        assertEquals(ActionKind.BACK.name, values[downKind])
    }

    @Test
    fun explicitlyRestoringControlCenterClearsSearchAndSurvivesRestart() {
        val values = preferencesOf().toMutablePreferences()
        values.writeBinding(Slot.SWIPE_DOWN, Binding(ActionKind.SEARCH_APPS))
        values.writeBinding(Slot.SWIPE_DOWN, Binding(ActionKind.QUICK_SETTINGS))
        assertFalse(values.asMap().keys.any { it.name == "trial_search_down" })
        val restarted = decodePrefs(values.toPreferences(), searchByDefault = true)
        assertEquals(ActionKind.QUICK_SETTINGS, restarted.bindings[Slot.SWIPE_DOWN]?.kind)
        assertEquals(ActionKind.QUICK_SETTINGS, restarted.bindings[Slot.MENU_BOTTOM]?.kind)
    }
}
