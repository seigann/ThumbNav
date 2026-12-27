package dev.thumbnav.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.thumbnav.app.model.ActionKind
import dev.thumbnav.app.model.Binding

internal fun ActionKind.title(): String = when (this) {
    ActionKind.NONE -> "未设置"
    ActionKind.BACK -> "返回"
    ActionKind.HOME -> "主屏幕"
    ActionKind.RECENTS -> "最近任务"
    ActionKind.QUICK_SETTINGS -> "控制中心"
    ActionKind.APP -> "打开应用"
}

internal fun Binding.title(appLabels: Map<String, String>): String =
    if (kind == ActionKind.APP) appLabels[packageName] ?: kind.title() else kind.title()

@Composable
internal fun ActionGlyph(kind: ActionKind?, modifier: Modifier, color: Color = Color.White) {
    Canvas(modifier) { drawActionGlyph(kind, color, center, size.minDimension) }
}

internal fun DrawScope.drawActionGlyph(
    kind: ActionKind?,
    color: Color,
    center: Offset,
    diameter: Float,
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
        ActionKind.APP -> {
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
