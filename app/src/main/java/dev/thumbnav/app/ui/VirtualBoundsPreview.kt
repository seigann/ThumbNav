package dev.thumbnav.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import dev.thumbnav.app.model.Placement
import dev.thumbnav.app.model.Prefs

/**
 * Read-only overlay for a margin adjustment. [boundsPx] is the actual reachable
 * ball-center rectangle in local Canvas pixels. The host supplies the touch-safe
 * bounds and uses a non-touchable window.
 */
@Composable
fun VirtualBoundsPreview(boundsPx: Rect, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        drawVirtualBounds(boundsPx, Color(0xFF93F4DF), Color(0xD9FFFFFF))
    }
}

@Composable
internal fun InlineBoundsPreview(placement: Placement, landscape: Boolean, prefs: Prefs) {
    val configuration = LocalConfiguration.current
    val longSide = maxOf(configuration.screenWidthDp, configuration.screenHeightDp, 1)
    val shortSide = minOf(configuration.screenWidthDp, configuration.screenHeightDp).coerceAtLeast(1)
    val widthDp = if (landscape) longSide else shortSide
    val heightDp = if (landscape) shortSide else longSide
    val minMarginDp = prefs.touchDp.coerceIn(52, 80) / 2f + 2f
    val colorScheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.widthIn(max = if (landscape) 264.dp else 140.dp)
                .fillMaxWidth().aspectRatio(widthDp.toFloat() / heightDp)
                .clip(RoundedCornerShape(12.dp))
                .background(colorScheme.surfaceVariant),
        ) {
            val xMargin = minMarginDp / widthDp
            val yMargin = minMarginDp / heightDp
            val left = size.width * maxOf(placement.left, xMargin).coerceAtMost(.5f)
            val right = size.width * (1f - maxOf(placement.right, xMargin).coerceAtMost(.5f))
            val top = size.height * maxOf(placement.top, yMargin).coerceAtMost(.5f)
            val bottom = size.height * (1f - maxOf(placement.bottom, yMargin).coerceAtMost(.5f))
            val bounds = Rect(left, top, right, bottom)
            drawVirtualBounds(bounds, colorScheme.primary, colorScheme.outline)

            val x = (placement.x * size.width).coerceIn(left, right)
            val y = (placement.y * size.height).coerceIn(top, bottom)
            val centerX = when {
                !placement.snap -> x
                x - left < right - x -> left
                else -> right
            }
            val radius = (prefs.ballDp.coerceIn(30, 52) / widthDp.toFloat()) * size.width / 2f
            val center = Offset(centerX, y)
            drawCircle(Color(0xFF171A22), radius, center)
            drawCircle(Color(0xFFD0D2D5), radius * .56f, center)
            drawCircle(Color.White, radius * .45f, center)
        }
    }
}

private fun DrawScope.drawVirtualBounds(bounds: Rect, vertical: Color, horizontal: Color) {
    val left = bounds.left.coerceIn(0f, size.width)
    val right = bounds.right.coerceIn(left, size.width)
    val top = bounds.top.coerceIn(0f, size.height)
    val bottom = bounds.bottom.coerceIn(top, size.height)
    val tint = Color(0x66061423)
    drawRect(tint, size = Size(size.width, top))
    drawRect(tint, Offset(0f, bottom), Size(size.width, size.height - bottom))
    drawRect(tint, Offset(0f, top), Size(left, bottom - top))
    drawRect(tint, Offset(right, top), Size(size.width - right, bottom - top))
    drawLine(horizontal, Offset(left, top), Offset(right, top), 1.dp.toPx())
    drawLine(horizontal, Offset(left, bottom), Offset(right, bottom), 1.dp.toPx())
    drawLine(vertical, Offset(left, top), Offset(left, bottom), 2.dp.toPx())
    drawLine(vertical, Offset(right, top), Offset(right, bottom), 2.dp.toPx())
}
