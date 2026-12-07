package com.rawr.camera.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Shared look of the Prototype control plate and its ruler rails: diagonally cut accent corners that glow when switched on,
 * plus a faded divider on the plate. No body fill or outline.
 */
internal val PlateAccent = Color(0xFFEA5A43)
private val PlateCornerIdle = Color(0xFF3A3E41)

internal enum class PlateCorner { TopLeft, TopRight, BottomLeft, BottomRight }

internal fun chamferPath(left: Float, top: Float, right: Float, bottom: Float, cut: Float): Path {
    val c = minOf(cut, (right - left) / 2f, (bottom - top) / 2f)
    return Path().apply {
        moveTo(left + c, top)
        lineTo(right - c, top)
        lineTo(right, top + c)
        lineTo(right, bottom - c)
        lineTo(right - c, bottom)
        lineTo(left + c, bottom)
        lineTo(left, bottom - c)
        lineTo(left, top + c)
        close()
    }
}

internal class ChamferShape(private val cut: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(chamferPath(0f, 0f, size.width, size.height, with(density) { cut.toPx() }))
}

/** Accent line with the lit/idle treatment shared by corners and side bars: bloom + layered halo + core. */
private fun DrawScope.drawAccentLine(
    line: Path, bloomCenter: Offset, bloomRadius: Float, width: Float, lit: Boolean, color: Color, glow: Float
) {
    val style = { w: Float -> Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    if (!lit) {
        drawPath(line, PlateCornerIdle, style = style(width))
        return
    }
    if (glow > 0f) {
        drawCircle(
            Brush.radialGradient(
                0f to color.copy(alpha = .22f * glow), 1f to Color.Transparent, center = bloomCenter, radius = bloomRadius
            ),
            radius = bloomRadius, center = bloomCenter
        )
        // Layered strokes stand in for a blur: cheap, and identical on every GPU.
        for ((spread, alpha) in listOf(7f to .07f, 4.5f to .12f, 2.6f to .22f)) {
            drawPath(line, color.copy(alpha = alpha * glow), style = style(width * spread))
        }
    }
    drawPath(line, color, style = style(width))
}

/**
 * One diagonal cut, drawn as an accent line that runs a little way along both straight edges. When [lit] the
 * cut gets a soft bloom and a layered halo; otherwise it is a dim, glow-less line so the plate reads as unlit.
 */
internal fun DrawScope.drawChamferAccent(
    corner: PlateCorner,
    left: Float, top: Float, right: Float, bottom: Float,
    cut: Float, lead: Float, width: Float,
    lit: Boolean,
    color: Color = PlateAccent,
    glow: Float = 1f
) {
    val c = minOf(cut, (right - left) / 2f, (bottom - top) / 2f)
    val onLeft = corner == PlateCorner.TopLeft || corner == PlateCorner.BottomLeft
    val onTop = corner == PlateCorner.TopLeft || corner == PlateCorner.TopRight
    val x = if (onLeft) left else right
    val y = if (onTop) top else bottom
    val dx = if (onLeft) 1f else -1f
    val dy = if (onTop) 1f else -1f
    val line = Path().apply {
        moveTo(x, y + dy * (c + lead))
        lineTo(x, y + dy * c)
        lineTo(x + dx * c, y)
        lineTo(x + dx * (c + lead), y)
    }
    drawAccentLine(line, Offset(x + dx * c / 2f, y + dy * c / 2f), c * 1.9f, width, lit, color, glow)
}

/** The accent for a side holding a single button: one plain vertical line on the plate's outer edge. */
internal fun DrawScope.drawSideAccent(
    x: Float, from: Float, to: Float, width: Float, lit: Boolean, color: Color = PlateAccent, glow: Float = 1f
) {
    val line = Path().apply { moveTo(x, from); lineTo(x, to) }
    drawAccentLine(line, Offset(x, (from + to) / 2f), (to - from) * .9f, width, lit, color, glow)
}

/** Soft halo behind a button's label or icon while its feature is on. */
internal fun Modifier.plateGlow(active: Boolean, color: Color = PlateAccent): Modifier =
    if (!active) this else drawWithCache {
        val radius = size.width * .5f
        val brush = Brush.radialGradient(
            0f to color.copy(alpha = .20f), .6f to color.copy(alpha = .06f), 1f to Color.Transparent,
            center = Offset.Zero, radius = radius
        )
        onDrawBehind {
            // An ellipse that matches the button instead of a circle that spills into the next row.
            withTransform({
                translate(size.width / 2f, size.height / 2f)
                scale(1f, size.height / size.width, Offset.Zero)
            }) { drawCircle(brush, radius, Offset.Zero) }
        }
    }

/** Label halo for an active plate button. */
internal fun plateTextGlow(color: Color = PlateAccent): Shadow =
    Shadow(color = color.copy(alpha = .65f), offset = Offset.Zero, blurRadius = 10f)

internal val RulerChamfer = 8.dp
