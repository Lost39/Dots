package dev.example.dots.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Glyph {
    Chat, History, Settings, Mcp, Terminal, Spark, Add, Send, Stop, Close, Back, Delete, Edit, Eye, EyeOff, Check, Copy
}

@Composable
fun IconGlyph(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    iconSize: Dp = 22.dp,
    contentDescription: String? = null,
) {
    val color = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint
    Canvas(
        modifier = modifier
            .size(iconSize)
            .then(if (contentDescription == null) Modifier else Modifier.semantics { this.contentDescription = contentDescription }),
    ) {
        val strokeWidth = this.size.minDimension * 0.085f
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val left = this.size.width * 0.2f
        val top = this.size.height * 0.2f
        val right = this.size.width * 0.8f
        val bottom = this.size.height * 0.8f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth, cap = StrokeCap.Round)
        fun path(vararg points: Pair<Float, Float>, closedShape: Boolean = false) {
            val shape = Path().apply {
                moveTo(points.first().first, points.first().second)
                points.drop(1).forEach { lineTo(it.first, it.second) }
                if (closedShape) close()
            }
            drawPath(shape, color, style = stroke)
        }

        when (glyph) {
            Glyph.Chat -> {
                drawRoundRect(color, Offset(left, top), Size(right - left, bottom - top), androidx.compose.ui.geometry.CornerRadius(size.width * 0.18f), style = stroke)
                path(size.width * 0.34f to bottom, size.width * 0.32f to size.height * 0.92f, size.width * 0.48f to bottom)
            }
            Glyph.History -> {
                drawCircle(color, radius = size.minDimension * 0.29f, center = center, style = stroke)
                line(center.x, center.y, center.x, size.height * 0.32f)
                line(center.x, center.y, size.width * 0.68f, size.height * 0.56f)
                line(left, size.height * 0.22f, size.width * 0.34f, size.height * 0.22f)
            }
            Glyph.Settings -> {
                line(left, size.height * 0.34f, right, size.height * 0.34f)
                line(left, size.height * 0.66f, right, size.height * 0.66f)
                drawCircle(color, size.minDimension * 0.1f, Offset(size.width * 0.42f, size.height * 0.34f))
                drawCircle(color, size.minDimension * 0.1f, Offset(size.width * 0.66f, size.height * 0.66f))
            }
            Glyph.Mcp -> {
                line(center.x, top, center.x, size.height * 0.47f)
                drawCircle(color, size.minDimension * 0.1f, Offset(center.x, top))
                path(left to size.height * 0.47f, left to size.height * 0.72f, size.width * 0.36f to bottom, size.width * 0.64f to bottom, right to size.height * 0.72f, right to size.height * 0.47f)
                line(left, size.height * 0.58f, size.width * 0.36f, size.height * 0.58f)
                line(size.width * 0.64f, size.height * 0.58f, right, size.height * 0.58f)
            }
            Glyph.Terminal -> {
                drawRoundRect(color, Offset(left, top), Size(right - left, bottom - top), androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.12f), style = stroke)
                path(size.width * 0.34f to size.height * 0.4f, size.width * 0.46f to center.y, size.width * 0.34f to size.height * 0.6f)
                line(size.width * 0.52f, size.height * 0.62f, size.width * 0.68f, size.height * 0.62f)
            }
            Glyph.Spark -> {
                path(center.x to top, size.width * 0.58f to size.height * 0.42f, right to center.y, size.width * 0.58f to size.height * 0.58f, center.x to bottom, size.width * 0.42f to size.height * 0.58f, left to center.y, size.width * 0.42f to size.height * 0.42f, closedShape = true)
                drawCircle(color, size.minDimension * 0.045f, Offset(size.width * 0.82f, size.height * 0.18f))
            }
            Glyph.Add -> {
                line(center.x, top, center.x, bottom)
                line(left, center.y, right, center.y)
            }
            Glyph.Send -> {
                path(left to center.y, right to center.y, size.width * 0.58f to size.height * 0.38f)
                path(right to center.y, size.width * 0.58f to size.height * 0.62f)
            }
            Glyph.Stop -> drawRoundRect(color, Offset(size.width * 0.28f, size.height * 0.28f), Size(size.width * 0.44f, size.height * 0.44f), androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.06f))
            Glyph.Close -> {
                line(left, top, right, bottom)
                line(right, top, left, bottom)
            }
            Glyph.Back -> {
                path(size.width * 0.42f to top, left to center.y, size.width * 0.42f to bottom)
                line(left, center.y, right, center.y)
            }
            Glyph.Delete -> {
                line(size.width * 0.26f, size.height * 0.32f, size.width * 0.74f, size.height * 0.32f)
                path(size.width * 0.34f to size.height * 0.32f, size.width * 0.38f to size.height * 0.78f, size.width * 0.62f to size.height * 0.78f, size.width * 0.66f to size.height * 0.32f)
                line(size.width * 0.42f, size.height * 0.22f, size.width * 0.58f, size.height * 0.22f)
            }
            Glyph.Edit -> {
                path(size.width * 0.3f to size.height * 0.7f, size.width * 0.36f to size.height * 0.48f, size.width * 0.68f to size.height * 0.2f, size.width * 0.8f to size.height * 0.32f, size.width * 0.52f to size.height * 0.64f, closedShape = true)
                line(size.width * 0.3f, size.height * 0.7f, size.width * 0.48f, size.height * 0.64f)
            }
            Glyph.Eye, Glyph.EyeOff -> {
                path(left to center.y, size.width * 0.35f to size.height * 0.32f, center.x to top, size.width * 0.65f to size.height * 0.32f, right to center.y, size.width * 0.65f to size.height * 0.68f, center.x to bottom, size.width * 0.35f to size.height * 0.68f, closedShape = true)
                drawCircle(color, size.minDimension * 0.09f, center)
                if (glyph == Glyph.EyeOff) line(left, top, right, bottom)
            }
            Glyph.Check -> path(left to center.y, size.width * 0.43f to size.height * 0.72f, right to top)
            Glyph.Copy -> {
                drawRoundRect(color, Offset(size.width * 0.32f, size.height * 0.2f), Size(size.width * 0.48f, size.height * 0.54f), androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.08f), style = stroke)
                path(size.width * 0.66f to size.height * 0.72f, size.width * 0.66f to size.height * 0.82f, size.width * 0.22f to size.height * 0.82f, size.width * 0.22f to size.height * 0.34f, size.width * 0.32f to size.height * 0.34f)
            }
        }
    }
}
