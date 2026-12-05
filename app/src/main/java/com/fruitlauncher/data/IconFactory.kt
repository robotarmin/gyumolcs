package com.fruitlauncher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import com.fruitlauncher.glass.Squircle

/**
 * Renders any Android icon into an iOS-style squircle bitmap in one of the iOS icon
 * appearances (Clear and Tinted get their glass background live from the UI). Rendering happens once per icon/size/style and is cached.
 */
object IconFactory {

    data class Style(val style: IconStyle, val tint: Int)

    fun render(d: Drawable, size: Int, s: Style): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val path = Squircle.icon(size.toFloat(), size.toFloat())
        val adaptive = d as? AdaptiveIconDrawable

        c.save()
        c.clipPath(path)
        when (s.style) {
            IconStyle.Default -> {
                if (adaptive != null) {
                    adaptive.background?.let { drawLayer(c, it, size) } ?: c.drawColor(Color.WHITE)
                    adaptive.foreground?.let { drawLayer(c, it, size) }
                } else drawLegacy(c, d, size, Color.WHITE)
            }
            IconStyle.Tinted -> {
                // Glass like Clear (drawn live by the UI, so the Liquid Glass slider sets how see-through
                // it is); bake only a translucent wash of the tint colour and the tinted glyph.
                val hsv = FloatArray(3).also { Color.colorToHSV(s.tint, it) }
                val washTop = Color.HSVToColor(0x42, floatArrayOf(hsv[0], hsv[1] * 0.85f, 0.55f))
                val washBot = Color.HSVToColor(0x5C, floatArrayOf(hsv[0], hsv[1], 0.30f))
                c.drawPaint(Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, size.toFloat(), washTop, washBot, Shader.TileMode.CLAMP)
                })
                val glyph = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1] * 0.55f, 1f))
                drawGlyph(c, d, adaptive, size, glyph)
            }
            IconStyle.Clear -> {
                // Background is drawn live as glass by the UI; bake only a faint frost + white glyph.
                c.drawColor(0x14000000)
                drawGlyph(c, d, adaptive, size, 0xE6FFFFFF.toInt())
            }
        }
        c.restore()
        // the glass edge is drawn live by the UI (Modifier.glassEdge), shared with widgets
        return bmp
    }

    /** Adaptive layers are 108dp with a 72dp visible viewport → expand bounds by 25% on each side. */
    private fun drawLayer(c: Canvas, layer: Drawable, size: Int, brighten: Boolean = false) {
        val inset = size / 4
        layer.setBounds(-inset, -inset, size + inset, size + inset)
        if (brighten) {
            layer.mutate()
            layer.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.08f, 1.08f, 1.08f, 1f) })
        }
        layer.draw(c)
        layer.colorFilter = null
    }

    private fun drawLegacy(c: Canvas, d: Drawable, size: Int, bg: Int?) {
        if (bg != null) c.drawColor(bg)
        val pad = (size * 0.1f).toInt()
        d.setBounds(pad, pad, size - pad, size - pad)
        d.draw(c)
    }

    /** Monochrome glyph for Tinted / Clear styles. Prefers the themed-icon monochrome layer. */
    private fun drawGlyph(c: Canvas, d: Drawable, adaptive: AdaptiveIconDrawable?, size: Int, color: Int) {
        val mono = adaptive?.monochrome
        val src = (mono ?: adaptive?.foreground)?.mutate()
        if (src != null) {
            val inset = size / 4
            src.setBounds(-inset, -inset, size + inset, size + inset)
            src.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            src.draw(c)
            src.colorFilter = null
        } else {
            // Legacy icon: luminance → glyph via a grayscale + tint matrix
            val pad = (size * 0.14f).toInt()
            d.mutate()
            d.setBounds(pad, pad, size - pad, size - pad)
            val r = Color.red(color) / 255f
            val g = Color.green(color) / 255f
            val b = Color.blue(color) / 255f
            d.colorFilter = ColorMatrixColorFilter(
                floatArrayOf(
                    0.30f * r, 0.59f * r, 0.11f * r, 0f, 0f,
                    0.30f * g, 0.59f * g, 0.11f * g, 0f, 0f,
                    0.30f * b, 0.59f * b, 0.11f * b, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            d.draw(c)
            d.colorFilter = null
        }
    }
}
