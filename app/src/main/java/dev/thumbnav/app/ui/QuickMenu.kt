package dev.thumbnav.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.thumbnav.app.R
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.AppChoice
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import kotlin.math.roundToInt

private const val MenuOpenMillis = 180
const val QuickMenuCloseMillis = 230

private data class MenuPosition(val slot: Slot, val x: Float, val y: Float)

private val menuPositions = listOf(
    MenuPosition(Slot.MENU_TOP, 0f, -65f),
    MenuPosition(Slot.MENU_LEFT, -68f, 0f),
    MenuPosition(Slot.MENU_RIGHT, 68f, 0f),
    MenuPosition(Slot.MENU_BOTTOM, 0f, 65f),
)

/**
 * Fill a touchable overlay window. Keep its input region installed during exit.
 * Center coordinates are pixels relative to the overlay's content origin.
 */
@Composable
fun QuickMenu(
    prefs: Prefs,
    centerX: Float,
    centerY: Float,
    expanded: Boolean,
    onChoose: (Slot) -> Unit,
    onDismiss: () -> Unit,
    pinned: Boolean,
    onTogglePinned: () -> Unit,
) {
    QuickMenu(prefs, centerX, centerY, expanded, onChoose, onDismiss, emptyList(), {}, pinned, onTogglePinned)
}

/**
 * [centerX] and [centerY] are the ball's operating center in content-local px.
 * The panel opens from that center and fits within the parent's safe area.
 * [onClosed] fires once after exit. [onTogglePinned] updates the current
 * orientation's preference while the host keeps this menu and its anchor.
 */
@Composable
fun QuickMenu(
    prefs: Prefs,
    centerX: Float,
    centerY: Float,
    expanded: Boolean,
    onChoose: (Slot) -> Unit,
    onDismiss: () -> Unit,
    apps: List<AppChoice>,
    onClosed: () -> Unit,
    pinned: Boolean,
    onTogglePinned: () -> Unit,
    appIcons: Map<String, ImageBitmap> = emptyMap(),
) {
    val state = remember { MutableTransitionState(false) }
    var hasOpened by remember { mutableStateOf(false) }
    val closedCallback by rememberUpdatedState(onClosed)
    val dismissCallback by rememberUpdatedState(onDismiss)
    val chooseCallback by rememberUpdatedState(onChoose)
    LaunchedEffect(expanded) {
        if (expanded) hasOpened = true
        state.targetState = expanded
    }

    val transition = rememberTransition(state, label = "quick menu")
    val panelProgress by transition.animateFloat(
        transitionSpec = {
            if (targetState) {
                tween(MenuOpenMillis, easing = CubicBezierEasing(.19f, .85f, .26f, 1f))
            } else {
                tween(QuickMenuCloseMillis, easing = CubicBezierEasing(.4f, 0f, .2f, 1f))
            }
        },
        label = "menu panel",
    ) { if (it) 1f else 0f }
    val itemProgress by transition.animateFloat(
        transitionSpec = {
            if (targetState) {
                tween(161, delayMillis = 16, easing = CubicBezierEasing(.22f, .77f, .26f, 1f))
            } else {
                tween(190)
            }
        },
        label = "menu slots",
    ) { if (it) 1f else 0f }
    val itemAlpha by transition.animateFloat(
        transitionSpec = { if (targetState) tween(93, delayMillis = 34) else tween(120) },
        label = "menu labels",
    ) { if (it) 1f else 0f }
    LaunchedEffect(expanded, hasOpened, state.isIdle) {
        if (!expanded && hasOpened && state.isIdle && !state.currentState && !state.targetState) {
            hasOpened = false
            closedCallback()
        }
    }

    // Suppress repeat choices immediately, even if the window host updates on the next frame.
    var closing by remember(expanded) { mutableStateOf(false) }
    val canDismiss = expanded && !closing
    val canChoose = canDismiss && panelProgress >= 1f
    val dismissOutside by rememberUpdatedState<() -> Unit> {
        if (expanded && !closing) {
            closing = true
            dismissCallback()
        }
    }
    val labels = remember(apps) { apps.associate { it.packageName to it.label } }
    val pinLabel = stringResource(R.string.pin_button)
    val closeLabel = stringResource(R.string.close_menu)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { dismissOutside() }
            },
        )

        if (panelProgress > 0f) {
            val side = minOf(216.dp, maxWidth - 12.dp, maxHeight - 12.dp)
            if (side <= 0.dp) return@BoxWithConstraints
            val fit = side.value / 216f
            val density = LocalDensity.current
            val sidePx = with(density) { side.toPx() }
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val paddingPx = with(density) { 6.dp.toPx() }
            val minCenter = sidePx / 2f + paddingPx
            val panelX = centerX.coerceIn(minCenter, (widthPx - minCenter).coerceAtLeast(minCenter))
            val panelY = centerY.coerceIn(minCenter, (heightPx - minCenter).coerceAtLeast(minCenter))
            val compactScale = (prefs.ballDp.coerceIn(30, 52) / side.value).coerceAtMost(1f)
            val corner = (108f - 72f * panelProgress).dp * fit
            val shape = RoundedCornerShape(corner)
            Box(
                modifier = Modifier
                    .absoluteOffset {
                        IntOffset(
                            (panelX - sidePx / 2f).roundToInt(),
                            (panelY - sidePx / 2f).roundToInt(),
                        )
                    }
                    .size(side)
                    .graphicsLayer {
                        val scale = compactScale + (1f - compactScale) * panelProgress
                        scaleX = scale
                        scaleY = scale
                        translationX = (centerX - panelX) * (1f - panelProgress)
                        translationY = (centerY - panelY) * (1f - panelProgress)
                        alpha = (4f * panelProgress).coerceAtMost(1f)
                    }
                    .shadow(10.dp, shape)
                    .clip(shape)
                    .background(Color(0xEF13151B))
                    .border(1.dp, Color.White.copy(alpha = .13f), shape)
                    .pointerInput(Unit) { detectTapGestures {} },
                contentAlignment = Alignment.Center,
            ) {
                for ((slot, x, y) in menuPositions) {
                    val binding = prefs.bindings[slot] ?: continue
                    if (binding.kind == ActionKind.NONE) continue
                    Column(
                        modifier = Modifier
                            .absoluteOffset {
                                IntOffset(
                                    (x.dp.toPx() * fit * itemProgress).roundToInt(),
                                    (y.dp.toPx() * fit * itemProgress).roundToInt(),
                                )
                            }
                            .size(width = 66.dp * fit, height = 60.dp * fit)
                            .graphicsLayer { alpha = itemAlpha }
                            .clip(RoundedCornerShape(17.dp))
                            .clickable(enabled = canChoose, role = Role.Button) {
                                if (!closing) {
                                    closing = true
                                    chooseCallback(slot)
                                }
                            },
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ActionGlyph(binding.kind, Modifier.size(23.dp * fit), appIcons[binding.packageName])
                        Text(
                            text = binding.title(labels),
                            color = Color.White,
                            fontSize = (12f * fit).sp,
                            lineHeight = (15f * fit).sp,
                            maxLines = if (binding.kind == ActionKind.QUICK_SETTINGS) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Box(
                    modifier = Modifier.align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset(12.dp * fit, 12.dp * fit)
                        .size(48.dp)
                        .graphicsLayer { alpha = itemAlpha }
                        .toggleable(
                            value = pinned,
                            enabled = canChoose,
                            role = Role.Checkbox,
                            onValueChange = { onTogglePinned() },
                        )
                        .semantics { contentDescription = pinLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    if (pinned) Box(Modifier.fillMaxSize().background(Color(0x2065EDCA), CircleShape))
                    PushpinGlyph(
                        pinned,
                        if (pinned) Color(0xFF80F5D8) else Color(0xFFD4DAE1),
                        Modifier.size(23.dp),
                    )
                }
                Box(
                    modifier = Modifier.size(54.dp * fit)
                        .graphicsLayer { alpha = itemAlpha }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = .13f))
                        .clickable(enabled = canDismiss, role = Role.Button) { dismissOutside() }
                        .semantics { contentDescription = closeLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    ActionGlyph(null, Modifier.size(23.dp * fit))
                }
            }
        }
    }
}
