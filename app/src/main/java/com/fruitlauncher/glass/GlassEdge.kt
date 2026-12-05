package com.fruitlauncher.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos

/**
 * The iOS 26 glass edge shared by app icons and widgets: a thin bright line just inside the
 * outline, strongest at the top centre and, softer, at the bottom, faint on the sides. It turns
 * with [GlassEnv.lightAngle] (Motion Highlights), starting from the top when the phone is level.
 */
@Composable
fun Modifier.glassEdge(shape: Shape, width: Dp, strength: Float = 1f): Modifier {
    val env = LocalGlass.current
    return drawWithCache {
        val w = width.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
        val outline = shape.createOutline(size, layoutDirection, this@drawWithCache)
        // strokes run along the outline shrunk towards the centre, so they sit just inside the
        // edge without a clip (clipping to a curved path is expensive and redone every frame)
        fun inset(d: Float) = Path().apply {
            addOutline(outline)
            val sx = ((size.width - 2 * d) / size.width).coerceAtLeast(0f)
            val sy = ((size.height - 2 * d) / size.height).coerceAtLeast(0f)
            transform(Matrix().apply { translate(center.x, center.y); scale(sx, sy); translate(-center.x, -center.y) })
        }
        val thin = inset(w / 2f)
        val glow = inset(w)
        onDrawWithContent {
            drawContent()
            // the glass light rests top-left; the edge highlight rests at the top centre
            val ang = env.lightAngle - GlassEnv.DEFAULT_LIGHT - PI.toFloat() / 2f
            // sweep angle 0 = +x, clockwise on screen, same convention as the light angle
            val stops = Array(25) { i ->
                val t = i / 24f
                val k = cos(t * 2 * PI.toFloat() - ang)
                val b = if (k > 0f) k * k else 0.5f * k * k
                t to Color.White.copy(alpha = ((0.05f + 0.5f * b) * strength).coerceIn(0f, 1f))
            }
            val brush = Brush.sweepGradient(*stops, center = center)
            drawPath(thin, brush, style = Stroke(w))
            drawPath(glow, brush, alpha = 0.12f, style = Stroke(w * 2f))
        }
    }
}
