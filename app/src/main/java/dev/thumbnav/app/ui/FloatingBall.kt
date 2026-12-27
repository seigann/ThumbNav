package dev.thumbnav.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import kotlin.math.hypot

/**
 * Visual only. The host owns pointer capture, the 2.4 s idle timer, and the touch window.
 * Pass raw displacement in dp for a swipe, or the already clamped displacement from
 * the anchor during unlocked dragging. On placement commit, rebase the anchor and
 * clear both offsets in one update. The host animates any resulting edge snap.
 */
@Composable
fun FloatingBall(
    prefs: Prefs,
    direction: Slot?,
    moving: Boolean,
    idle: Boolean,
    offsetXDp: Float,
    offsetYDp: Float,
    modifier: Modifier = Modifier,
    passive: Boolean = false,
) {
    val action = if (moving) {
        ActionKind.NONE
    } else {
        direction?.let { prefs.bindings[it]?.kind } ?: ActionKind.NONE
    }
    val offset = Offset(offsetXDp, offsetYDp)
    val distance = hypot(offsetXDp, offsetYDp)
    val pullTarget = if (moving) Offset.Zero else offset * (32f / (distance + 34f))
    val pull by animateOffsetAsState(
        targetValue = pullTarget,
        animationSpec = spring(
            dampingRatio = if (pullTarget == Offset.Zero) {
                Spring.DampingRatioMediumBouncy
            } else {
                Spring.DampingRatioNoBouncy
            },
            stiffness = if (pullTarget == Offset.Zero) Spring.StiffnessLow else Spring.StiffnessHigh,
        ),
        label = "ball pull",
    )
    val scale by animateFloatAsState(
        targetValue = when {
            moving -> 1.14f
            action != ActionKind.NONE -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "ball scale",
    )
    val animatedOpacity by animateFloatAsState(
        targetValue = if (idle && !moving && distance == 0f && direction == null) {
            prefs.idleAlpha.coerceIn(0.10f, 0.85f)
        } else {
            1f
        },
        animationSpec = tween(if (idle) 500 else 110),
        label = "ball opacity",
    )
    val animatedMarker by animateFloatAsState(
        targetValue = if (action == ActionKind.NONE) 0f else 1f,
        animationSpec = tween(115),
        label = "ball marker",
    )
    val shake = if (moving) {
        val wiggle by rememberInfiniteTransition(label = "unlocked ball").animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(95), RepeatMode.Reverse),
            label = "unlock wiggle",
        )
        wiggle
    } else {
        0f
    }
    val ballSize = prefs.ballDp.coerceIn(30, 52).dp
    val touchSize = prefs.touchDp.coerceIn(52, 80).dp
    val opacity = if (passive) prefs.idleAlpha.coerceIn(0.10f, 0.85f) else animatedOpacity
    val marker = if (passive) 0f else animatedMarker

    Box(modifier.requiredSize(touchSize), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.requiredSize(ballSize + 8.dp).graphicsLayer {
                val visualOffset = if (passive) Offset.Zero else if (moving) offset else pull
                val wobble = if (passive) 0f else shake
                translationX = (visualOffset.x + wobble).dp.toPx()
                translationY = visualOffset.y.dp.toPx()
                rotationZ = 5f * wobble
                scaleX = if (passive) 1f else scale
                scaleY = if (passive) 1f else scale
                alpha = opacity
            }.padding(4.dp),
        ) {
            val corner = CornerRadius(size.minDimension * .32f)
            drawRoundRect(
                Color.Black.copy(alpha = .24f),
                topLeft = Offset(0f, 2.dp.toPx()),
                size = size,
                cornerRadius = corner,
            )
            drawRoundRect(
                brush = Brush.radialGradient(
                    .00f to Color.White,
                    .36f to Color.White,
                    .38f to Color(0xFFD0D2D5),
                    .45f to Color(0xFFD0D2D5),
                    .47f to Color(0xFF858990),
                    .54f to Color(0xFF858990),
                    .56f to Color(0xE810131C),
                    center = center,
                    radius = hypot(size.width, size.height) / 2f,
                ),
                cornerRadius = corner,
            )
            if (marker > 0f) {
                val face = if (action == ActionKind.RECENTS) Color(0xFF14615D) else Color(0xEE132131)
                drawRoundRect(face.copy(alpha = face.alpha * marker), cornerRadius = corner)
            }

            val rim = when {
                moving -> Color.White
                action == ActionKind.RECENTS -> Color(0xFFAFFFE5)
                else -> Color.White.copy(alpha = marker * .5f)
            }
            val rimWidth = (if (moving || action == ActionKind.RECENTS) 2.dp else 1.dp).toPx()
            if (rim.alpha > 0f) {
                drawRoundRect(
                    rim,
                    topLeft = Offset(rimWidth / 2f, rimWidth / 2f),
                    size = Size(size.width - rimWidth, size.height - rimWidth),
                    cornerRadius = corner,
                    style = Stroke(rimWidth),
                )
            }
            drawActionGlyph(action, Color.White.copy(alpha = marker), center, size.minDimension * .58f)
        }
    }
}
