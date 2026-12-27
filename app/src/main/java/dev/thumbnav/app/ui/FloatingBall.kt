package dev.thumbnav.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Prefs
import dev.thumbnav.app.model.Slot
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private data class BallPull(val amount: Float, val angle: Float, val slot: Slot?)
private val BallBase = Color(0xFF101720)

/**
 * The host owns the active center and advances [feedbackResetKey] on each down
 * and on invalidation (rotation, hide or capture reset). Feed raw finger dp
 * during a swipe, including while no action direction is recognized. Clear the
 * swipe offsets and direction on release, keeping the key for the return animation.
 * During unlocked dragging, use zero offsets if the host moves the artwork window,
 * or supply a clamped translation relative to a stationary artwork window.
 * [menuExpanded] becomes true only on confirmed single tap.
 * Supply cached launcher icons in [appIcons], keyed by the binding's package name.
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
    feedbackResetKey: Int = 0,
    menuExpanded: Boolean = false,
    appIcons: Map<String, ImageBitmap> = emptyMap(),
) {
    val distance = hypot(offsetXDp, offsetYDp)
    val swipe = if (!moving && !passive && !menuExpanded && distance > 0f) {
        BallPull(
            1f - exp(-distance / 53f),
            atan2(offsetYDp, offsetXDp) * (180f / PI.toFloat()),
            direction,
        )
    } else {
        null
    }

    var residual by remember(feedbackResetKey, moving, passive, menuExpanded) {
        mutableStateOf<BallPull?>(null)
    }
    SideEffect {
        if (swipe != null) residual = swipe
    }
    LaunchedEffect(swipe != null, feedbackResetKey, moving, passive, menuExpanded) {
        if (swipe != null) return@LaunchedEffect
        val released = residual ?: return@LaunchedEffect
        val durationScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (durationScale > 0f) {
            val start = withFrameNanos { it }
            var elapsed = 0f
            while (elapsed < BallReturnMillis) {
                elapsed = withFrameNanos { (it - start) / 1_000_000f / durationScale }
                residual = released.copy(amount = ballReturnPull(released.amount, elapsed))
            }
        }
        residual = null
    }

    val animatedOpacity by animateFloatAsState(
        targetValue = when {
            menuExpanded -> 0f
            idle && !moving && swipe == null -> prefs.idleAlpha.coerceIn(.10f, .85f)
            else -> 1f
        },
        animationSpec = tween(if (menuExpanded) 80 else if (idle) 400 else 110),
        label = "ball opacity",
    )
    val unlockedScale by key(feedbackResetKey, passive) {
        animateFloatAsState(
            targetValue = if (moving && !passive) 1.14f else 1f,
            animationSpec = tween(160),
            label = "unlocked ball size",
        )
    }
    val wobble = if (moving && !passive) {
        val shake by rememberInfiniteTransition(label = "unlocked ball").animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(95), RepeatMode.Reverse),
            label = "unlock wiggle",
        )
        shake
    } else {
        0f
    }
    val ballDp = prefs.ballDp.coerceIn(30, 52).dp
    val touchDp = prefs.touchDp.coerceIn(52, 80).dp

    Box(modifier.requiredSize(touchDp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.requiredSize(ballDp + 48.dp).graphicsLayer {
                if (moving && !passive) {
                    translationX = (offsetXDp + wobble).dp.toPx()
                    translationY = offsetYDp.dp.toPx()
                } else {
                    translationX = 0f
                    translationY = 0f
                }
                rotationZ = 5f * wobble
                scaleX = if (passive) 1f else unlockedScale
                scaleY = scaleX
                alpha = if (passive) prefs.idleAlpha.coerceIn(.10f, .85f) else animatedOpacity
            },
        ) {
            val pull = swipe ?: residual
            val binding = pull?.slot?.let(prefs.bindings::get)
            val origin = center
            translate(origin.x, origin.y) {
                scale(ballDp.toPx() / 50f, Offset.Zero) {
                    drawBall(
                        amount = pull?.amount ?: 0f,
                        angle = pull?.angle ?: 0f,
                        kind = binding?.kind ?: ActionKind.NONE,
                        appIcon = binding?.let { appIcons[it.packageName] },
                    )
                }
            }
        }
    }
}

/** The reference shape uses a 25-unit base radius and a 10-unit rounded lobe. */
private fun DrawScope.drawBall(amount: Float, angle: Float, kind: ActionKind, appIcon: ImageBitmap?) {
    val pull = amount.coerceAtLeast(0f)
    val compression = (-amount * 4f).coerceIn(0f, 1f)
    val tip = 15f + 19f * pull
    val shape = if (pull < .001f) null else liquidOutline(pull, tip)
    drawCircle(Color.Black.copy(alpha = .22f), 25f, Offset(0f, 2.5f))
    rotate(angle, Offset.Zero) {
        scale(1f - .056f * compression, 1f + .045f * compression, Offset.Zero) {
            if (shape == null) drawCircle(BallBase, 25f, Offset.Zero)
            else drawPath(shape, BallBase)
            drawCircle(Color(0xFF84909C), 19.3f, Offset.Zero)
            drawCircle(Color(0xFFC9D3DB), 16.4f, Offset.Zero)
            drawCircle(Color.White, 13.6f, Offset(3.9f * amount, 0f))

            if (shape != null && kind != ActionKind.NONE) {
                val marker = Offset(maxOf(tip, 27f), 0f)
                clipPath(shape) {
                    rotate(-angle, marker) {
                        drawActionGlyph(
                            kind, Color.White.copy(alpha = (pull * 2.15f).coerceAtMost(.88f)),
                            marker, 12f, appIcon,
                        )
                    }
                }
            }
        }
    }
}

private fun liquidOutline(pull: Float, tip: Float): Path {
    val blend = sqrt((19f * pull / 18f).coerceAtMost(1f))
    val baseAngle = .04f + 1.02f * blend
    val lobeAngle = .04f + 1.19f * blend
    val x = 25f * cos(baseAngle)
    val y = 25f * sin(baseAngle)
    val u = tip + 10f * cos(lobeAngle)
    val v = 10f * sin(lobeAngle)
    val neck = (u - x) * .39f
    val degrees = 180f / PI.toFloat()
    return Path().apply {
        moveTo(x, y)
        arcTo(Rect(-25f, -25f, 25f, 25f), baseAngle * degrees, 360f - 2f * baseAngle * degrees, false)
        cubicTo(
            x + neck * sin(baseAngle), -y + neck * cos(baseAngle),
            u - neck * sin(lobeAngle), -v - neck * cos(lobeAngle),
            u, -v,
        )
        arcTo(Rect(tip - 10f, -10f, tip + 10f, 10f), -lobeAngle * degrees, 2f * lobeAngle * degrees, false)
        cubicTo(
            u - neck * sin(lobeAngle), v + neck * cos(lobeAngle),
            x + neck * sin(baseAngle), y - neck * cos(baseAngle),
            x, y,
        )
        close()
    }
}
