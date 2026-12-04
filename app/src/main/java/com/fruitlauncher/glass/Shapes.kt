package com.fruitlauncher.glass

import android.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Shape helpers that mimic Apple's "continuous" corner curves. */
object Squircle {

    private fun spow(v: Double, e: Double) = sign(v) * abs(v).pow(e)

    /** Superellipse filling [w]x[h] (offset by [x],[y]); n≈5 is very close to the iOS app icon mask. */
    fun icon(w: Float, h: Float, x: Float = 0f, y: Float = 0f, n: Double = 5.0, steps: Int = 120): Path {
        val p = Path()
        val a = w / 2.0
        val b = h / 2.0
        val e = 2.0 / n
        for (i in 0 until steps) {
            val t = 2 * PI * i / steps
            val px = (x + a + a * spow(cos(t), e)).toFloat()
            val py = (y + b + b * spow(sin(t), e)).toFloat()
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
        return p
    }

    /** Rounded rect whose corners blend smoothly into the straight edges ("corner smoothing"). */
    fun smoothRect(w: Float, h: Float, radius: Float, x: Float = 0f, y: Float = 0f): Path {
        val p = Path()
        val ext = min(radius * 1.528f, min(w, h) / 2f).coerceAtLeast(0.01f)
        val n = 3.6
        val e = 2.0 / n
        val seg = 14
        // centres of the four corner superellipses, clockwise from top-left
        val cx = floatArrayOf(x + ext, x + w - ext, x + w - ext, x + ext)
        val cy = floatArrayOf(y + ext, y + ext, y + h - ext, y + h - ext)
        val start = doubleArrayOf(PI, 1.5 * PI, 0.0, 0.5 * PI)
        var first = true
        for (c in 0 until 4) {
            for (i in 0..seg) {
                val t = start[c] + (PI / 2) * i / seg
                val px = (cx[c] + ext * spow(cos(t), e)).toFloat()
                val py = (cy[c] + ext * spow(sin(t), e)).toFloat()
                if (first) { p.moveTo(px, py); first = false } else p.lineTo(px, py)
            }
        }
        p.close()
        return p
    }
}

/** Compose shape for the app icon superellipse. */
object IconShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Squircle.icon(size.width, size.height).asComposePath())
}

/** Compose shape: rounded rectangle with continuous corners. */
class SmoothShape(private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        return Outline.Generic(Squircle.smoothRect(size.width, size.height, r).asComposePath())
    }

    override fun equals(other: Any?) = other is SmoothShape && other.radius == radius
    override fun hashCode() = radius.hashCode()
}
