package dev.thumbnav.app.platform

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.DefaultPrefs
import dev.thumbnav.app.model.Slot
import dev.thumbnav.app.model.StashEdge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrefsMigrationTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private val legacyKind = stringPreferencesKey("binding_HOLD_UP_kind")
    private val legacyPackage = stringPreferencesKey("binding_HOLD_UP_package")
    private val doubleKind = stringPreferencesKey("binding_DOUBLE_TAP_kind")
    private val doublePackage = stringPreferencesKey("binding_DOUBLE_TAP_package")
    private val appPackage = "example.test.launcher"

    @Test
    fun upgradePreservesLegacyDataAndExistingPrefsThroughTwoStoreOpens() = runBlocking {
        val file = temporaryFolder.root.resolve("thumbnav.preferences_pb")
        val saved = preferencesOf(
            legacyKind to "APP",
            legacyPackage to appPackage,
            booleanPreferencesKey("landscape_snap") to false,
            booleanPreferencesKey("portrait_snap") to true,
            booleanPreferencesKey("enabled") to false,
            booleanPreferencesKey("haptics") to false,
            floatPreferencesKey("landscape_x") to 0.63f,
            floatPreferencesKey("landscape_y") to 0.45f,
            floatPreferencesKey("portrait_left") to 0.21f,
            floatPreferencesKey("portrait_bottom") to 0.13f,
            intPreferencesKey("ball_dp") to 39,
            intPreferencesKey("touch_dp") to 75,
            floatPreferencesKey("idle_alpha") to 0.56f,
            stringPreferencesKey("binding_SWIPE_UP_kind") to "BACK",
            stringPreferencesKey("binding_MENU_RIGHT_kind") to "NONE",
        )
        val legacyScope = CoroutineScope(Job() + Dispatchers.IO)
        try {
            PreferenceDataStoreFactory.create(scope = legacyScope, produceFile = { file })
                .updateData { saved }
        } finally {
            legacyScope.coroutineContext[Job]!!.cancelAndJoin()
        }

        repeat(2) {
            val scope = CoroutineScope(Job() + Dispatchers.IO)
            try {
                val store = PreferenceDataStoreFactory.create(
                    migrations = listOf(DoubleTapMigration),
                    scope = scope,
                    produceFile = { file },
                )
                val migrated = store.data.first()
                assertFalse(DoubleTapMigration.shouldMigrate(migrated))
                assertEquals(saved.asMap(), migrated.toMutablePreferences().apply {
                    remove(doubleKind)
                    remove(doublePackage)
                }.asMap())
                val prefs = decodePrefs(migrated)
                assertFalse(prefs.enabled)
                assertFalse(prefs.haptics)
                assertEquals(39, prefs.ballDp)
                assertEquals(75, prefs.touchDp)
                assertEquals(0.56f, prefs.idleAlpha, 0f)
                assertEquals(DefaultPrefs.landscape.copy(x = 0.63f, y = 0.45f), prefs.landscape)
                assertEquals(DefaultPrefs.portrait.copy(left = 0.21f, bottom = 0.13f), prefs.portrait)
                assertEquals(Binding(ActionKind.APP, appPackage), prefs.bindings[Slot.DOUBLE_TAP])
                assertEquals(Binding(ActionKind.BACK), prefs.bindings[Slot.SWIPE_UP])
                assertEquals(Binding(ActionKind.NONE), prefs.bindings[Slot.MENU_RIGHT])
            } finally {
                scope.coroutineContext[Job]!!.cancelAndJoin()
            }
        }
    }

    @Test
    fun defaultDisabledCustomAndExplicitNewValuesHaveDistinctSemantics() = runBlocking {
        val cases = listOf(
            preferencesOf() to Binding(ActionKind.RECENTS),
            preferencesOf(legacyKind to "RECENTS") to Binding(ActionKind.RECENTS),
            preferencesOf(legacyKind to "NONE") to Binding(ActionKind.NONE),
            preferencesOf(legacyKind to "BACK") to Binding(ActionKind.BACK),
            preferencesOf(legacyKind to "APP", doublePackage to appPackage) to Binding(ActionKind.NONE),
            preferencesOf(legacyKind to "HOME", doubleKind to "NONE") to Binding(ActionKind.NONE),
            preferencesOf(legacyKind to "NONE", doubleKind to "APP", doublePackage to appPackage) to
                Binding(ActionKind.APP, appPackage),
        )
        for ((input, expected) in cases) {
            val migrated = DoubleTapMigration.migrate(input)
            assertEquals(expected, decodePrefs(migrated).bindings[Slot.DOUBLE_TAP])
            assertEquals(migrated, DoubleTapMigration.migrate(migrated))
        }

        val prefs = decodePrefs(preferencesOf(
            booleanPreferencesKey("landscape_pinned") to false,
            booleanPreferencesKey("portrait_pinned") to true,
            stringPreferencesKey("landscape_stash_edge") to "VIRTUAL",
        ))
        assertFalse(prefs.landscape.pinned)
        assertTrue(prefs.portrait.pinned)
        assertEquals(StashEdge.VIRTUAL, prefs.landscape.stashEdge)
        assertEquals(StashEdge.PHYSICAL, prefs.portrait.stashEdge)
    }
}
