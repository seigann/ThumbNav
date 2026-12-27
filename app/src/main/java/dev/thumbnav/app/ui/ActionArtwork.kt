package dev.thumbnav.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.thumbnav.app.R
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding
import kotlin.math.roundToInt

@Composable
internal fun ActionKind.title(): String = when (this) {
    ActionKind.NONE -> stringResource(R.string.action_none)
    ActionKind.BACK -> stringResource(R.string.action_back)
    ActionKind.HOME -> stringResource(R.string.action_home)
    ActionKind.RECENTS -> stringResource(R.string.action_recents)
    ActionKind.QUICK_SETTINGS -> stringResource(R.string.action_quick_settings)
    ActionKind.APP -> stringResource(R.string.action_app)
    ActionKind.SEARCH_APPS -> stringResource(R.string.action_search_apps)
}

@Composable
internal fun Binding.title(appLabels: Map<String, String>): String =
    if (kind == ActionKind.APP) appLabels[packageName] ?: kind.title() else kind.title()

@Composable
internal fun ActionGlyph(kind: ActionKind?, modifier: Modifier, appIcon: ImageBitmap? = null) {
    Canvas(modifier) { drawActionGlyph(kind, Color.White, center, size.minDimension, appIcon) }
}

internal fun DrawScope.drawActionGlyph(
    kind: ActionKind?,
    color: Color,
    center: Offset,
    diameter: Float,
    appIcon: ImageBitmap? = null,
) {
    val unit = diameter / 24f
    val origin = center - Offset(12f * unit, 12f * unit)
    fun point(x: Float, y: Float) = origin + Offset(x * unit, y * unit)
    val stroke = Stroke(
        width = 1.9f * unit,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
        drawLine(color, point(x1, y1), point(x2, y2), stroke.width, StrokeCap.Round)
    }

    when (kind) {
        null -> {
            line(6f, 6f, 18f, 18f)
            line(18f, 6f, 6f, 18f)
        }
        ActionKind.NONE -> Unit
        ActionKind.BACK -> drawPath(
            Path().apply {
                val top = point(15.5f, 4f)
                val left = point(7.5f, 12f)
                val bottom = point(15.5f, 20f)
                moveTo(top.x, top.y)
                lineTo(left.x, left.y)
                lineTo(bottom.x, bottom.y)
            },
            color,
            style = stroke,
        )
        ActionKind.HOME -> drawCircle(color, 8.5f * unit, center, style = stroke)
        ActionKind.RECENTS -> drawRoundRect(
            color, point(4f, 4f), Size(16f * unit, 16f * unit),
            CornerRadius(4f * unit), style = stroke,
        )
        ActionKind.QUICK_SETTINGS -> {
            line(4f, 6f, 20f, 6f)
            line(4f, 12f, 20f, 12f)
            line(4f, 18f, 20f, 18f)
            drawCircle(color, 2.1f * unit, point(9f, 6f))
            drawCircle(color, 2.1f * unit, point(15f, 12f))
            drawCircle(color, 2.1f * unit, point(10f, 18f))
        }
        ActionKind.SEARCH_APPS -> {
            drawCircle(color, 5.8f * unit, point(10.5f, 10.5f), style = stroke)
            line(14.7f, 14.7f, 20f, 20f)
        }
        ActionKind.APP -> {
            if (appIcon != null) {
                val edge = (diameter * .8f).roundToInt().coerceAtLeast(1)
                drawImage(
                    appIcon,
                    dstOffset = IntOffset(
                        (center.x - edge / 2f).roundToInt(),
                        (center.y - edge / 2f).roundToInt(),
                    ),
                    dstSize = IntSize(edge, edge),
                    alpha = color.alpha,
                )
                return
            }
            drawRoundRect(
                color, point(4f, 4f), Size(16f * unit, 16f * unit),
                CornerRadius(4f * unit), style = stroke,
            )
            line(9f, 15f, 15f, 9f)
            line(10f, 9f, 15f, 9f)
            line(15f, 9f, 15f, 14f)
        }
    }
}

@Composable
internal fun PushpinGlyph(pinned: Boolean, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        val origin = center - Offset(12f * unit, 12f * unit)
        val stroke = Stroke(width = 1.7f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val head = Path().apply {
            moveTo(origin.x + 7f * unit, origin.y + 3f * unit)
            lineTo(origin.x + 17f * unit, origin.y + 3f * unit)
            lineTo(origin.x + 17f * unit, origin.y + 5f * unit)
            lineTo(origin.x + 15.5f * unit, origin.y + 6f * unit)
            lineTo(origin.x + 15.5f * unit, origin.y + 11f * unit)
            lineTo(origin.x + 18.5f * unit, origin.y + 14f * unit)
            lineTo(origin.x + 18.5f * unit, origin.y + 15f * unit)
            lineTo(origin.x + 5.5f * unit, origin.y + 15f * unit)
            lineTo(origin.x + 5.5f * unit, origin.y + 14f * unit)
            lineTo(origin.x + 8.5f * unit, origin.y + 11f * unit)
            lineTo(origin.x + 8.5f * unit, origin.y + 6f * unit)
            lineTo(origin.x + 7f * unit, origin.y + 5f * unit)
            close()
        }
        rotate(35f) {
            if (pinned) drawPath(head, color)
            drawPath(head, color, style = stroke)
            drawLine(color, origin + Offset(12f, 15f) * unit, origin + Offset(12f, 21f) * unit,
                stroke.width, StrokeCap.Round)
        }
    }
}
