package dev.thumbnav.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.thumbnav.app.model.AccessibilityAvailability
import dev.thumbnav.app.model.AccessibilityStatus
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Binding
import dev.thumbnav.app.model.Placement
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private fun Slot.title(): String = when (this) {
    Slot.SWIPE_LEFT -> "左滑"
    Slot.SWIPE_RIGHT -> "右滑"
    Slot.SWIPE_UP -> "上滑"
    Slot.SWIPE_DOWN -> "下滑"
    Slot.HOLD_UP -> "上滑停稳"
    Slot.MENU_TOP -> "上方"
    Slot.MENU_LEFT -> "左方"
    Slot.MENU_RIGHT -> "右方"
    Slot.MENU_BOTTOM -> "下方"
}

private val gestureSlots = listOf(
    Slot.SWIPE_LEFT, Slot.SWIPE_RIGHT, Slot.SWIPE_UP, Slot.SWIPE_DOWN, Slot.HOLD_UP,
)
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
    val editingSlot = slotName?.let(Slot::valueOf)
    val placement = if (editingLandscape) prefs.landscape else prefs.portrait
    val canPreviewOnDisplay = onBoundsPreview != null && editingLandscape == landscape &&
        serviceStatus.canPreviewBounds(prefs.enabled)
    val previewCallback by rememberUpdatedState(onBoundsPreview)
    var previewRevision by remember(landscape, editingLandscape, canPreviewOnDisplay) {
        mutableStateOf(0)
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
    val placementControls: @Composable () -> Unit = {
        SettingsSection("停靠与边距") {
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                OrientationChoice("横屏", editingLandscape, Modifier.weight(1f)) {
                    editingLandscape = true
                }
                OrientationChoice("竖屏", !editingLandscape, Modifier.weight(1f)) {
                    editingLandscape = false
                }
            }
            SettingsSwitch(
                "吸附到最近侧边",
                "关闭后可在边距内自由定位。",
                placement.snap,
            ) { changePlacement(placement.copy(snap = it), false) }
            Caption("边距按屏幕宽高计算，量到球心。触摸区域始终留在屏幕内。")
            SettingSlider("左边距", placement.left.percent(), 0..35, "%") {
                changePlacement(placement.copy(left = it / 100f), true)
            }
            SettingSlider("右边距", placement.right.percent(), 0..35, "%") {
                changePlacement(placement.copy(right = it / 100f), true)
            }
            SettingSlider("顶部边距", placement.top.percent(), 0..35, "%") {
                changePlacement(placement.copy(top = it / 100f), true)
            }
            SettingSlider("底部边距", placement.bottom.percent(), 0..35, "%") {
                changePlacement(placement.copy(bottom = it / 100f), true)
            }
            AnimatedVisibility(previewing && !canPreviewOnDisplay, enter = fadeIn(), exit = fadeOut()) {
                InlineBoundsPreview(placement, editingLandscape, prefs)
            }
            Caption(
                "记忆位置  距左 ${placement.x.percent()}% · 距顶 ${placement.y.percent()}%。" +
                    "长按小白点，晃动后拖到新位置。",
            )
        }
    }
    val bindingControls: @Composable () -> Unit = {
        SettingsSection("手势") {
            Caption("四向滑动松手执行。上滑停稳 350 毫秒会立即执行对应绑定。")
            for (slot in gestureSlots) {
                BindingRow(slot, prefs.bindings[slot], appsByPackage) { slotName = slot.name }
            }
        }
        SettingsSection("快捷菜单") {
            Caption("单击小白点展开菜单。留空的槽位会隐藏。")
            for (slot in menuSlots) {
                BindingRow(slot, prefs.bindings[slot], appsByPackage) { slotName = slot.name }
            }
        }
    }
    val appearanceControls: @Composable () -> Unit = {
        SettingsSection("外观与触感") {
            SettingSlider("球体大小", prefs.ballDp, 30..52, " dp") {
                onChange(prefs.copy(ballDp = it))
            }
            SettingSlider("触摸直径", prefs.touchDp, 52..80, " dp") {
                onChange(prefs.copy(touchDp = it))
            }
            SettingSlider("闲置不透明度", prefs.idleAlpha.percent(), 10..85, "%") {
                onChange(prefs.copy(idleAlpha = it / 100f))
            }
            SettingsSwitch(
                "分级震动",
                "单击、方向识别、悬停执行和解锁移位时提供不同触感。",
                prefs.haptics,
            ) { onChange(prefs.copy(haptics = it)) }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val twoColumns = maxWidth >= 780.dp
            Column(
                Modifier.widthIn(max = 1040.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = if (twoColumns) 32.dp else 18.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("小白点", style = MaterialTheme.typography.headlineMedium)
                SettingsSection("悬浮球") {
                    Caption(
                        when (serviceStatus.availability) {
                            AccessibilityAvailability.NOT_ENABLED -> "小白点无障碍服务未开启。"
                            AccessibilityAvailability.WAITING_FOR_CONNECTION -> "系统已开启小白点，服务尚未连接。"
                            AccessibilityAvailability.CONNECTED -> "小白点无障碍服务已连接。"
                            AccessibilityAvailability.UNKNOWN ->
                                if (serviceStatus.connected) "服务已连接，暂时无法确认系统开关状态。"
                                else "暂时无法确认系统是否已开启小白点。"
                        },
                    )
                    if (serviceStatus.availability != AccessibilityAvailability.CONNECTED) {
                        Button(onClick = onOpenAccessibility) { Text("打开无障碍设置") }
                    }
                    SettingsSwitch(
                        "显示小白点",
                        when {
                            !prefs.enabled -> "已在应用内隐藏小白点。"
                            !serviceStatus.connected -> "此开关已开启，悬浮球需要服务连接。"
                            else -> null
                        },
                        prefs.enabled,
                    ) { onChange(prefs.copy(enabled = it)) }
                    HorizontalDivider()
                    Button(onClick = onAddTile) { Text("请求添加快捷磁贴") }
                    Caption("添加后可从系统控制中心显示或隐藏小白点。")
                }
                if (twoColumns) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            placementControls()
                            appearanceControls()
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) { bindingControls() }
                    }
                } else {
                    placementControls()
                    bindingControls()
                    appearanceControls()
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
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
private fun OrientationChoice(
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
            binding?.title(labels) ?: ActionKind.NONE.title(),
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
                    if (choosingApp) "选择应用" else "绑定 · ${slot.title()}",
                    style = MaterialTheme.typography.titleLarge,
                )
                if (choosingApp) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("搜索可启动应用") },
                        singleLine = true,
                    )
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 380.dp).weight(1f, fill = false)
                        .selectableGroup(),
                ) {
                    if (choosingApp) {
                        if (matchingApps.isEmpty()) {
                            item { Caption(if (apps.isEmpty()) "没有可启动应用" else "没有匹配的应用") }
                        }
                        items(matchingApps, key = { it.packageName }) { app ->
                            PickerRow(
                                app.label,
                                binding.kind == ActionKind.APP && binding.packageName == app.packageName,
                                secondary = app.packageName,
                            ) { onSelect(Binding(ActionKind.APP, app.packageName)) }
                        }
                    } else {
                        items(ActionKind.entries, key = { it.name }) { kind ->
                            PickerRow(kind.title(), binding.kind == kind) {
                                if (kind == ActionKind.APP) choosingApp = true
                                else onSelect(Binding(kind))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (choosingApp) {
                        TextButton(onClick = { choosingApp = false }) { Text("返回") }
                    }
                    TextButton(onClick = onDismiss) { Text("取消") }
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
