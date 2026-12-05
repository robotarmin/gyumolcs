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
import androidx.compose.ui.graphics.drawscope.clipPath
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
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val w = width.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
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
            clipPath(path) {
                // the stroke is centred on the outline, so only its inner half shows after clipping
                drawPath(path, brush, style = Stroke(w * 2f))
                drawPath(path, brush, alpha = 0.12f, style = Stroke(w * 4f))
            }
        }
    }
}
