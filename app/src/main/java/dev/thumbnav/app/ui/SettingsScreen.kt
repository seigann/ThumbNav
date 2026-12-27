package dev.thumbnav.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.thumbnav.app.R
import dev.thumbnav.app.model.AccessibilityAvailability
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.Placement
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import dev.thumbnav.app.model.StashEdge
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun Slot.title(): String = when (this) {
    Slot.SWIPE_LEFT -> stringResource(R.string.slot_left)
    Slot.SWIPE_RIGHT -> stringResource(R.string.slot_right)
    Slot.SWIPE_UP -> stringResource(R.string.slot_up)
    Slot.SWIPE_DOWN -> stringResource(R.string.slot_down)
    Slot.DOUBLE_TAP -> stringResource(R.string.slot_double_tap)
    Slot.MENU_TOP -> stringResource(R.string.slot_menu_top)
    Slot.MENU_LEFT -> stringResource(R.string.slot_menu_left)
    Slot.MENU_RIGHT -> stringResource(R.string.slot_menu_right)
    Slot.MENU_BOTTOM -> stringResource(R.string.slot_menu_bottom)
}

private val gestureSlots = listOf(
    Slot.DOUBLE_TAP, Slot.SWIPE_LEFT, Slot.SWIPE_UP, Slot.SWIPE_DOWN, Slot.SWIPE_RIGHT,
)

@Composable
private fun Slot.emptyTitle(): String =
    stringResource(if (this == Slot.DOUBLE_TAP) R.string.off else R.string.action_none)

private val menuSlots = listOf(Slot.MENU_TOP, Slot.MENU_LEFT, Slot.MENU_RIGHT, Slot.MENU_BOTTOM)

/**
 * The optional host preview is only requested for the edited orientation when it
 * matches the current display. Null ends the preview. The host supplies the real
 * ball-center limits to [VirtualBoundsPreview] in a non-touchable window.
 */
@Composable
fun SettingsScreen(
    prefs: Prefs,
    serviceStatus: AccessibilityStatus,
    landscape: Boolean,
    apps: List<AppChoice>,
    onChange: (Prefs) -> Unit,
    onOpenAccessibility: () -> Unit,
    onAddTile: () -> Unit,
    onBoundsPreview: ((Placement?) -> Unit)? = null,
) {
    val appsByPackage = remember(apps) { apps.associate { it.packageName to it.label } }
    var editingLandscape by rememberSaveable(landscape) { mutableStateOf(landscape) }
    var slotName by rememberSaveable { mutableStateOf<String?>(null) }
    val editingSlot = Slot.entries.firstOrNull { it.name == slotName }
    var menuSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    val placement = if (editingLandscape) prefs.landscape else prefs.portrait
    val doubleTapEnabled = (prefs.bindings[Slot.DOUBLE_TAP]?.kind ?: ActionKind.NONE) != ActionKind.NONE
    val canPreviewOnDisplay = onBoundsPreview != null && editingLandscape == landscape &&
        serviceStatus.canPreviewBounds(prefs.enabled)
    val previewCallback by rememberUpdatedState(onBoundsPreview)
    var previewRevision by remember(landscape, editingLandscape, canPreviewOnDisplay) {
        mutableIntStateOf(0)
    }
    var previewing by remember(landscape, editingLandscape, canPreviewOnDisplay) {
        mutableStateOf(false)
    }

    LaunchedEffect(previewRevision) {
        if (previewing) {
            delay(1200)
            previewing = false
        }
    }
    // Clearing on disposal also covers rotation, navigation and a change of edited orientation.
    DisposableEffect(canPreviewOnDisplay, landscape) {
        onDispose {
            if (canPreviewOnDisplay) previewCallback?.invoke(null)
        }
    }
    LaunchedEffect(canPreviewOnDisplay, previewing, placement) {
        if (canPreviewOnDisplay) {
            previewCallback?.invoke(placement.takeIf { previewing })
        }
    }

    val changePlacement: (Placement, Boolean) -> Unit = { updated, adjustingMargin ->
        if (adjustingMargin) {
            previewing = true
            previewRevision++
        } else {
            previewing = false
        }
        onChange(
            if (editingLandscape) prefs.copy(landscape = updated) else prefs.copy(portrait = updated),
        )
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                SettingsSection(stringResource(R.string.basics)) {
                    SettingsSwitch(
                        stringResource(R.string.show_button),
                        if (prefs.enabled && !serviceStatus.connected) {
                            stringResource(R.string.requires_accessibility)
                        } else null,
                        prefs.enabled,
                    ) { onChange(prefs.copy(enabled = it)) }
                    val statusLabel = when (serviceStatus.availability) {
                        AccessibilityAvailability.NOT_ENABLED -> R.string.service_disabled
                        AccessibilityAvailability.WAITING_FOR_CONNECTION -> R.string.service_waiting
                        AccessibilityAvailability.CONNECTED -> R.string.service_connected
                        AccessibilityAvailability.UNKNOWN ->
                            if (serviceStatus.connected) R.string.service_connected_unknown else R.string.service_unknown
                    }
                    Caption(stringResource(statusLabel))
                    if (serviceStatus.availability != AccessibilityAvailability.CONNECTED) {
                        Button(onClick = onOpenAccessibility) {
                            Text(stringResource(R.string.open_accessibility))
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().selectableGroup()) {
                        RadioChoice(stringResource(R.string.landscape), editingLandscape, Modifier.weight(1f)) {
                            editingLandscape = true
                        }
                        RadioChoice(stringResource(R.string.portrait), !editingLandscape, Modifier.weight(1f)) {
                            editingLandscape = false
                        }
                    }
                    FixedBallToggle(placement.pinned) { changePlacement(placement.copy(pinned = it), false) }
                    if (!placement.pinned) {
                        Text(stringResource(R.string.stash_position), style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth().selectableGroup()) {
                            RadioChoice(
                                stringResource(R.string.physical_edge),
                                placement.stashEdge == StashEdge.PHYSICAL,
                                Modifier.weight(1f),
                            ) { changePlacement(placement.copy(stashEdge = StashEdge.PHYSICAL), false) }
                            RadioChoice(
                                stringResource(R.string.virtual_edge),
                                placement.stashEdge == StashEdge.VIRTUAL,
                                Modifier.weight(1f),
                            ) { changePlacement(placement.copy(stashEdge = StashEdge.VIRTUAL), false) }
                        }
                    }
                }
                SettingsSection(stringResource(R.string.gestures)) {
                    for (slot in gestureSlots) {
                        BindingRow(slot, prefs.bindings[slot], appsByPackage) { slotName = slot.name }
                    }
                    val hint = if (doubleTapEnabled) R.string.double_tap_hint else R.string.single_tap_hint
                    Caption(stringResource(hint))
                }
                SettingsDisclosure(
                    stringResource(R.string.quick_menu),
                    menuSettingsOpen,
                    { menuSettingsOpen = !menuSettingsOpen },
                ) {
                    for (slot in menuSlots) {
                        BindingRow(slot, prefs.bindings[slot], appsByPackage) { slotName = slot.name }
                    }
                    Caption(stringResource(R.string.empty_slot_hint))
                }
                SettingsDisclosure(
                    stringResource(R.string.advanced),
                    advancedOpen,
                    {
                        advancedOpen = !advancedOpen
                        if (!advancedOpen) previewing = false
                    },
                ) {
                    Text(stringResource(R.string.margins), style = MaterialTheme.typography.titleMedium)
                    val orientation = stringResource(if (editingLandscape) R.string.landscape else R.string.portrait)
                    Caption(stringResource(R.string.margins_hint, orientation))
                    SettingSlider(stringResource(R.string.margin_left), placement.left.percent(), 0..35, "%") {
                        changePlacement(placement.copy(left = it / 100f), true)
                    }
                    SettingSlider(stringResource(R.string.margin_right), placement.right.percent(), 0..35, "%") {
                        changePlacement(placement.copy(right = it / 100f), true)
                    }
                    SettingSlider(stringResource(R.string.margin_top), placement.top.percent(), 0..35, "%") {
                        changePlacement(placement.copy(top = it / 100f), true)
                    }
                    SettingSlider(stringResource(R.string.margin_bottom), placement.bottom.percent(), 0..35, "%") {
                        changePlacement(placement.copy(bottom = it / 100f), true)
                    }
                    AnimatedVisibility(previewing && !canPreviewOnDisplay, enter = fadeIn(), exit = fadeOut()) {
                        InlineBoundsPreview(placement, editingLandscape, prefs)
                    }
                    Caption(
                        stringResource(R.string.saved_position, placement.x.percent(), placement.y.percent()),
                    )
                    HorizontalDivider()
                    Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
                    SettingSlider(stringResource(R.string.button_size), prefs.ballDp, 30..52, " dp") {
                        onChange(prefs.copy(ballDp = it))
                    }
                    SettingSlider(stringResource(R.string.target_size), prefs.touchDp, 52..80, " dp") {
                        onChange(prefs.copy(touchDp = it))
                    }
                    SettingSlider(stringResource(R.string.idle_opacity), prefs.idleAlpha.percent(), 10..85, "%") {
                        onChange(prefs.copy(idleAlpha = it / 100f))
                    }
                    SettingsSwitch(stringResource(R.string.haptics), null, prefs.haptics) {
                        onChange(prefs.copy(haptics = it))
                    }
                }
                SettingsSection(stringResource(R.string.tile_section)) {
                    Button(onClick = onAddTile) { Text(stringResource(R.string.add_tile)) }
                    Caption(stringResource(R.string.tile_hint))
                }
            }
        }
    }

    if (editingSlot != null) {
        BindingPicker(
            editingSlot,
            prefs.bindings[editingSlot] ?: Binding(ActionKind.NONE),
            apps,
            onDismiss = { slotName = null },
            onSelect = { binding ->
                onChange(prefs.copy(bindings = prefs.bindings + (editingSlot to binding)))
                slotName = null
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    SettingsCard {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
private fun SettingsDisclosure(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val stateLabel = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    SettingsCard {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = stateLabel },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text(
                if (expanded) "−" else "+",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        if (expanded) content()
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RadioChoice(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    Row(
        modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(text)
    }
}

@Composable
private fun FixedBallToggle(pinned: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(pinned, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.pin_button), style = MaterialTheme.typography.bodyLarge)
            if (pinned) Caption(stringResource(R.string.pinned_hint))
        }
        Box(
            Modifier.size(40.dp)
                .background(if (pinned) colors.primaryContainer else colors.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            PushpinGlyph(
                pinned,
                if (pinned) colors.onPrimaryContainer else colors.onSurfaceVariant,
                Modifier.size(23.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitch(
    label: String,
    description: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Caption(description)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingSlider(label: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f))
            Caption("$value$unit")
        }
        Slider(
            value = value.coerceIn(range).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { contentDescription = label },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = range.last - range.first - 1,
        )
    }
}

@Composable
private fun BindingRow(
    slot: Slot,
    binding: Binding?,
    labels: Map<String, String>,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(slot.title(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            if (binding == null || binding.kind == ActionKind.NONE) slot.emptyTitle() else binding.title(labels),
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BindingPicker(
    slot: Slot,
    binding: Binding,
    apps: List<AppChoice>,
    onDismiss: () -> Unit,
    onSelect: (Binding) -> Unit,
) {
    var choosingApp by rememberSaveable(slot) { mutableStateOf(false) }
    var query by rememberSaveable(slot) { mutableStateOf("") }
    val matchingApps = remember(apps, query) {
        val search = query.trim()
        apps.asSequence().filter {
            it.label.contains(search, ignoreCase = true) ||
                it.packageName.contains(search, ignoreCase = true)
        }.distinctBy { it.packageName }.toList()
    }

    Dialog(onDismissRequest = { if (choosingApp) choosingApp = false else onDismiss() }) {
        Surface(
            Modifier.fillMaxWidth().widthIn(max = 500.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (choosingApp) stringResource(R.string.choose_app)
                    else stringResource(R.string.choose_binding, slot.title()),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (choosingApp) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.search_launchable)) },
                        singleLine = true,
                    )
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 380.dp).weight(1f, fill = false)
                        .selectableGroup(),
                ) {
                    if (choosingApp) {
                        if (matchingApps.isEmpty()) {
                            item {
                                Caption(stringResource(if (apps.isEmpty()) R.string.no_apps else R.string.no_matches))
                            }
                        }
                        items(matchingApps, key = { it.packageName }) { app ->
                            PickerRow(
                                app.label,
                                binding.kind == ActionKind.APP && binding.packageName == app.packageName,
                                secondary = app.packageName,
                            ) { onSelect(Binding(ActionKind.APP, app.packageName)) }
                        }
                    } else {
                        val options = ActionKind.entries.filter { slot == Slot.SWIPE_DOWN || it != ActionKind.SEARCH_APPS }
                        items(options, key = { it.name }) { kind ->
                            PickerRow(
                                if (kind == ActionKind.NONE) slot.emptyTitle() else kind.title(),
                                binding.kind == kind,
                                secondary = if (kind == ActionKind.SEARCH_APPS) {
                                    stringResource(R.string.search_hint)
                                } else null,
                            ) {
                                if (kind == ActionKind.APP) choosingApp = true
                                else onSelect(Binding(kind))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (choosingApp) {
                        TextButton(onClick = { choosingApp = false }) { Text(stringResource(R.string.action_back)) }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(label: String, selected: Boolean, secondary: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (secondary != null) Caption(secondary)
        }
    }
}

private fun Float.percent(): Int = (this * 100).roundToInt()
