package dev.thumbnav.app.model

enum class ActionKind { NONE, BACK, HOME, RECENTS, QUICK_SETTINGS, APP }

data class Binding(val kind: ActionKind, val packageName: String = "")

enum class Slot {
    SWIPE_LEFT, SWIPE_RIGHT, SWIPE_UP, SWIPE_DOWN, HOLD_UP,
    MENU_TOP, MENU_LEFT, MENU_RIGHT, MENU_BOTTOM,
}

data class Placement(
    val x: Float,
    val y: Float,
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    val snap: Boolean,
)

data class Prefs(
    val enabled: Boolean,
    val landscape: Placement,
    val portrait: Placement,
    val ballDp: Int,
    val touchDp: Int,
    val idleAlpha: Float,
    val haptics: Boolean,
    val bindings: Map<Slot, Binding>,
)

data class AppChoice(val packageName: String, val label: String)

val DefaultPrefs = Prefs(
    enabled = true,
    landscape = Placement(0.90f, 0.62f, 0.10f, 0.10f, 0.08f, 0.08f, true),
    portrait = Placement(0.90f, 0.74f, 0.10f, 0.10f, 0.06f, 0.06f, true),
    ballDp = 46,
    touchDp = 60,
    idleAlpha = 0.38f,
    haptics = true,
    bindings = mapOf(
        Slot.SWIPE_LEFT to Binding(ActionKind.BACK),
        Slot.SWIPE_RIGHT to Binding(ActionKind.NONE),
        Slot.SWIPE_UP to Binding(ActionKind.HOME),
        Slot.SWIPE_DOWN to Binding(ActionKind.QUICK_SETTINGS),
        Slot.HOLD_UP to Binding(ActionKind.RECENTS),
        Slot.MENU_TOP to Binding(ActionKind.HOME),
        Slot.MENU_LEFT to Binding(ActionKind.BACK),
        Slot.MENU_RIGHT to Binding(ActionKind.RECENTS),
        Slot.MENU_BOTTOM to Binding(ActionKind.QUICK_SETTINGS),
    ),
)
