package dev.thumbnav.app.model

enum class SystemServiceSetting { NOT_ENABLED, ENABLED, UNKNOWN }

enum class AccessibilityAvailability { NOT_ENABLED, WAITING_FOR_CONNECTION, CONNECTED, UNKNOWN }

data class AccessibilityStatus(
    val systemSetting: SystemServiceSetting,
    val connected: Boolean,
) {
    val availability: AccessibilityAvailability
        get() = when (systemSetting) {
            SystemServiceSetting.NOT_ENABLED ->
                if (connected) AccessibilityAvailability.UNKNOWN else AccessibilityAvailability.NOT_ENABLED
            SystemServiceSetting.ENABLED ->
                if (connected) AccessibilityAvailability.CONNECTED else AccessibilityAvailability.WAITING_FOR_CONNECTION
            SystemServiceSetting.UNKNOWN -> AccessibilityAvailability.UNKNOWN
        }

    fun canPreviewBounds(displayRequested: Boolean): Boolean = connected && displayRequested
}
