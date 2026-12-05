package com.fruitlauncher.glass

import android.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Apple-style "continuous" corners: a circular arc eased into the straight sides with
 * Bézier transitions (Figma's corner smoothing). Radii below were measured on iOS 26
 * screenshots and fit this curve at [SMOOTHING] = 0.6.
 */
object Squircle {
    const val SMOOTHING = 0.6f

    /** iOS 26 app icon: corner radius as a fraction of the icon side. */
    const val ICON_RATIO = 0.268f

    /** The app icon mask filling [w]x[h]. */
    fun icon(w: Float, h: Float): Path = smoothRect(w, h, min(w, h) * ICON_RATIO)

    /** Rounded rect with continuous corners; a radius ≥ half the short side gives a capsule. */
    fun smoothRect(w: Float, h: Float, radius: Float, x: Float = 0f, y: Float = 0f, smoothing: Float = SMOOTHING): Path {
        val path = Path()
        val maxP = min(w, h) / 2f
        var r = radius.coerceAtLeast(0f)
        var s = smoothing
        if (r > maxP) { r = maxP; s = 0f }
        if ((1 + s) * r > maxP) s = (maxP / r - 1f).coerceAtLeast(0f)
        if (r < 0.01f) { path.addRect(x, y, x + w, y + h, Path.Direction.CW); return path }

        val p = (1 + s) * r
        val arcDeg = 90f * (1 - s)
        val arcRad = Math.toRadians(arcDeg.toDouble())
        val arcLen = (sin(arcRad / 2) * r * sqrt(2.0)).toFloat()
        val alphaRad = (Math.PI / 2 - arcRad) / 2
        val p34 = (r * tan(alphaRad / 2)).toFloat()
        val betaRad = Math.toRadians(45.0 * s)
        val c = (p34 * kotlin.math.cos(betaRad)).toFloat()
        val d = (c * tan(betaRad)).toFloat()
        val b = (p - arcLen - c - d) / 3f
        val a = 2f * b
        val alphaDeg = Math.toDegrees(alphaRad).toFloat()

        // Template corner (top-right) in coords relative to the corner point: (u ≤ 0 along the
        // top edge, v ≥ 0 down the right edge). Each corner maps it with a quarter turn.
        val right = x + w; val bottom = y + h
        fun map(k: Int, u: Float, v: Float): Pair<Float, Float> = when (k) {
            0 -> right + u to y + v          // top-right
            1 -> right - v to bottom + u     // bottom-right
            2 -> x - u to bottom - v         // bottom-left
            else -> x + v to y - u           // top-left
        }
        // Sampled into straight segments: curved paths (cubics, arcTo's conics) are far slower
        // for the GPU to clip and stroke, and icons/widgets draw these shapes every frame.
        val n = (r / 6f).toInt().coerceIn(3, 10)
        var first = true
        fun put(u: Float, v: Float, k: Int) {
            val (px, py) = map(k, u, v)
            if (first) { path.moveTo(px, py); first = false } else path.lineTo(px, py)
        }
        fun cubic(k: Int, u0: Float, v0: Float, u1: Float, v1: Float, u2: Float, v2: Float, u3: Float, v3: Float) {
            for (i in 1..n) {
                val t = i.toFloat() / n; val m = 1 - t
                val w0 = m * m * m; val w1 = 3 * m * m * t; val w2 = 3 * m * t * t; val w3 = t * t * t
                put(w0 * u0 + w1 * u1 + w2 * u2 + w3 * u3, w0 * v0 + w1 * v1 + w2 * v2 + w3 * v3, k)
            }
        }
        val a0 = Math.toRadians((-90f + alphaDeg).toDouble())
        for (k in 0 until 4) {
            put(-p, 0f, k)
            cubic(k, -p, 0f, -p + a, 0f, -p + a + b, 0f, -p + a + b + c, d)
            if (arcDeg > 0.01f) for (i in 1..n) {
                val t = a0 + arcRad * i / n
                put((-r + r * kotlin.math.cos(t)).toFloat(), (r + r * sin(t)).toFloat(), k)
            }
            cubic(k, -d, p - a - b - c, 0f, p - a - b, 0f, p - a, 0f, p)
        }
        path.close()
        return path
    }
}

/** Compose shape for the app icon mask. */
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
