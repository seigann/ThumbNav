package dev.thumbnav.app.platform

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.thumbnav.app.gesture.Direction
import dev.thumbnav.app.gesture.GestureEvent
import dev.thumbnav.app.gesture.GestureTracker
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchReleaseTest {
    private val downKind = stringPreferencesKey("binding_SWIPE_DOWN_kind")
    private val oldNative = booleanPreferencesKey("trial_search_down")
    private val oldLocal = booleanPreferencesKey("local_search_down")

    @Test
    fun defaultsAndStoredBindingsRemainIndependentOfTheMenu() {
        val defaults = decodePrefs(preferencesOf())
        assertEquals(Binding(ActionKind.SEARCH_APPS), defaults.bindings[Slot.SWIPE_DOWN])
        assertEquals(Binding(ActionKind.QUICK_SETTINGS), defaults.bindings[Slot.MENU_BOTTOM])
        for (action in listOf(ActionKind.NONE, ActionKind.QUICK_SETTINGS, ActionKind.BACK)) {
            val saved = decodePrefs(preferencesOf(downKind to action.name))
            assertEquals(Binding(action), saved.bindings[Slot.SWIPE_DOWN])
        }
        val packageName = stringPreferencesKey("binding_SWIPE_DOWN_package")
        val saved = decodePrefs(preferencesOf(downKind to "APP", packageName to "example.test.launcher"))
        assertEquals(Binding(ActionKind.APP, "example.test.launcher"), saved.bindings[Slot.SWIPE_DOWN])
    }

    @Test
    fun bothExistingSearchChoicesSafelyResolveToTheSystemAction() {
        val other = stringPreferencesKey("binding_MENU_BOTTOM_kind")
        for (previous in listOf(oldNative, oldLocal)) {
            val original = preferencesOf(previous to true, downKind to "BACK", other to "RECENTS")
            val current = decodePrefs(original)
            assertEquals(Binding(ActionKind.SEARCH_APPS), current.bindings[Slot.SWIPE_DOWN])
            assertEquals(Binding(ActionKind.RECENTS), current.bindings[Slot.MENU_BOTTOM])
            assertEquals("BACK", original[downKind])

            val changed = original.toMutablePreferences().apply {
                saveBinding(Slot.SWIPE_DOWN, Binding(ActionKind.QUICK_SETTINGS))
            }
            assertFalse(previous in changed)
            assertEquals(Binding(ActionKind.QUICK_SETTINGS), decodePrefs(changed).bindings[Slot.SWIPE_DOWN])
        }
        assertEquals(Binding(ActionKind.SEARCH_APPS),
            decodePrefs(preferencesOf(downKind to "LOCAL_APP_SEARCH")).bindings[Slot.SWIPE_DOWN])
    }

    @Test
    fun aReleasedDownSwipeRequestsOnlyActionFourteenOnce() {
        val tracker = GestureTracker()
        val actions = mutableListOf<Int>()
        tracker.down(100, setOf(Direction.DOWN), true)
        assertNull(tracker.move(150, 0f, 60f).event)
        assertNull(tracker.tick(300).event)
        val commit = tracker.up(330, 0f, 60f).event
        assertEquals(GestureEvent.Swipe(Direction.DOWN), commit)
        assertTrue(performAppSearch(listOf(1, 14)) { actions.add(it) })
        assertNull(tracker.up(340, 0f, 60f).event)
        assertEquals(listOf(14), actions)
    }

    @Test
    fun anUnavailableOrRejectedActionIsNeverReplacedOrRetried() {
        val actions = mutableListOf<Int>()
        assertFalse(performAppSearch(listOf(1, 2)) { actions.add(it) })
        assertTrue(actions.isEmpty())
        assertFalse(performAppSearch(listOf(14)) { actions.add(it); false })
        assertEquals(listOf(14), actions)
    }
}
