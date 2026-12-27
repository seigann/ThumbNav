package dev.thumbnav.app.platform

import dev.thumbnav.app.model.AccessibilityAvailability
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.DefaultPrefs
import dev.thumbnav.app.model.SystemServiceSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityStatusTest {
    @Test
    fun enabledServiceWaitsUntilTheSameProcessReceivesAConnection() {
        val session = Any()
        val enabled = readSetting(ownShortName)
        fun status() = AccessibilityStatus(enabled, AccessibilityConnection.current.value != null)

        try {
            assertEquals(AccessibilityAvailability.WAITING_FOR_CONNECTION, status().availability)
            assertFalse(status().canPreviewBounds(DefaultPrefs.enabled))

            AccessibilityConnection.connected(session)
            assertEquals(AccessibilityAvailability.CONNECTED, status().availability)
            assertTrue(status().canPreviewBounds(DefaultPrefs.enabled))

            AccessibilityConnection.disconnected(session)
            assertEquals(AccessibilityAvailability.WAITING_FOR_CONNECTION, status().availability)
            assertFalse(status().canPreviewBounds(DefaultPrefs.enabled))
        } finally {
            AccessibilityConnection.disconnected(session)
        }
    }

    @Test
    fun previousServiceTeardownDoesNotClearNewConnection() {
        val old = Any()
        val replacement = Any()
        try {
            AccessibilityConnection.connected(old)
            AccessibilityConnection.connected(replacement)
            AccessibilityConnection.disconnected(old)
            assertEquals(replacement, AccessibilityConnection.current.value)
        } finally {
            AccessibilityConnection.disconnected(old)
            AccessibilityConnection.disconnected(replacement)
        }
    }

    @Test
    fun turningDisplayOffLeavesTheConnectedStatusIntactAndDisablesPreview() {
        val status = AccessibilityStatus(SystemServiceSetting.ENABLED, connected = true)
        val hidden = DefaultPrefs.copy(enabled = false)

        assertEquals(AccessibilityAvailability.CONNECTED, status.availability)
        assertFalse(status.canPreviewBounds(hidden.enabled))
        assertTrue(status.canPreviewBounds(DefaultPrefs.enabled))
    }

    @Test
    fun missingOrConflictingSettingIsNotReportedAsDisabled() {
        val unavailable = readSetting(null)
        assertEquals(AccessibilityAvailability.UNKNOWN, AccessibilityStatus(unavailable, false).availability)
        assertEquals(AccessibilityAvailability.UNKNOWN, AccessibilityStatus(unavailable, true).availability)
        assertEquals(AccessibilityAvailability.UNKNOWN, AccessibilityStatus(readSetting(""), true).availability)
        assertEquals(AccessibilityAvailability.NOT_ENABLED, AccessibilityStatus(readSetting(""), false).availability)
    }

    @Test
    fun enabledListMatchesOnlyTheOwnFullOrShortComponent() {
        val other = "example.service/.AccessibilityService"
        assertEquals(SystemServiceSetting.ENABLED, readSetting("$other:$ownShortName"))
        assertEquals(SystemServiceSetting.ENABLED, readSetting("$ownFullName:$other"))
        assertEquals(SystemServiceSetting.NOT_ENABLED, readSetting("$other:${ownShortName}Helper"))
        assertEquals(SystemServiceSetting.NOT_ENABLED, readSetting(""))
        assertEquals(SystemServiceSetting.UNKNOWN, readSetting("invalid list entry"))
    }

    private fun readSetting(value: String?) = ownServiceSetting(value, ownFullName, ownShortName)

    private companion object {
        const val ownFullName = "dev.thumbnav.app/dev.thumbnav.app.ThumbNavAccessibilityService"
        const val ownShortName = "dev.thumbnav.app/.ThumbNavAccessibilityService"
    }
}
