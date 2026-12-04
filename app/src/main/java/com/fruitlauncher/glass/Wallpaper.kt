package com.fruitlauncher.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Wallpaper drawn by the launcher itself. Owning the pixels lets every glass element sample a
 * pre-blurred copy (computed once) instead of blurring the screen every frame.
 */
class WallpaperBitmaps(
    val sharp: ImageBitmap,
    /** Small, heavily blurred copy used by the glass shader and for full-screen frosted backdrops. */
    val blurredSmall: Bitmap,
    val blurred: ImageBitmap,
    val width: Int,
    val height: Int,
    /** 0..1 average luminance; used to pick label shadows etc. */
    val luminance: Float,
)

data class WallpaperPreset(val id: String, val name: String, val bg: IntArray, val folds: IntArray, val glow: Int)

object Wallpapers {

    val presets = listOf(
        WallpaperPreset(
            "silk", "Silk",
            intArrayOf(0xFFE9E2DA.toInt(), 0xFFA8978A.toInt(), 0xFF4A3D35.toInt()),
            intArrayOf(0xFFF7F2EC.toInt(), 0xFF8C7A6C.toInt(), 0xFFD8CCC0.toInt(), 0xFF3A302A.toInt(), 0xFFEFE6DC.toInt()),
            0xFFFFFFFF.toInt(),
        ),
        WallpaperPreset(
            "dusk", "Dusk",
            intArrayOf(0xFF7C6BD6.toInt(), 0xFFC46FB8.toInt(), 0xFFF2A07B.toInt()),
            intArrayOf(0xFFB79CF2.toInt(), 0xFFF08DB8.toInt(), 0xFF6A5AD0.toInt(), 0xFFFFC09A.toInt(), 0xFF9B7DE8.toInt()),
            0xFFFFE3F0.toInt(),
        ),
        WallpaperPreset(
            "ocean", "Ocean",
            intArrayOf(0xFF8FD3F4.toInt(), 0xFF2F7FD6.toInt(), 0xFF0B2A6B.toInt()),
            intArrayOf(0xFFBDE7FF.toInt(), 0xFF1F6FD0.toInt(), 0xFF5FB6F2.toInt(), 0xFF0A2E7A.toInt(), 0xFF9AD8FF.toInt()),
            0xFFE6F7FF.toInt(),
        ),
        WallpaperPreset(
            "meadow", "Meadow",
            intArrayOf(0xFFD9F2C4.toInt(), 0xFF5FB07A.toInt(), 0xFF14513F.toInt()),
            intArrayOf(0xFFE8FFD5.toInt(), 0xFF3E9A6A.toInt(), 0xFFA6E0A0.toInt(), 0xFF0E3E33.toInt(), 0xFFCFF5B8.toInt()),
            0xFFF4FFE8.toInt(),
        ),
        WallpaperPreset(
            "graphite", "Graphite",
            intArrayOf(0xFF4A4A50.toInt(), 0xFF1E1E22.toInt(), 0xFF050506.toInt()),
            intArrayOf(0xFF6E6E76.toInt(), 0xFF141418.toInt(), 0xFF3A3A40.toInt(), 0xFF000000.toInt(), 0xFF8A8A92.toInt()),
            0xFFB0B0BA.toInt(),
        ),
    )

    fun customFile(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    fun load(ctx: Context, presetId: String, useCustom: Boolean, w: Int, h: Int): WallpaperBitmaps {
        val src = (if (useCustom) decodeCustom(customFile(ctx), w, h) else null)
            ?: generate(presets.firstOrNull { it.id == presetId } ?: presets[0], w, h)
        return prepare(src)
    }

    fun prepare(sharp: Bitmap): WallpaperBitmaps {
        val sw = max(24, sharp.width / 8)
        val sh = max(24, sharp.height / 8)
        val small = Bitmap.createScaledBitmap(sharp, sw, sh, true).copy(Bitmap.Config.ARGB_8888, true)
        boxBlur(small, radius = 3, passes = 3)
        return WallpaperBitmaps(
            sharp = sharp.asImageBitmap(),
            blurredSmall = small,
            blurred = small.asImageBitmap(),
            width = sharp.width,
            height = sharp.height,
            luminance = averageLuma(small),
        )
    }

    /** Decode a user photo, centre-cropped to the screen aspect ratio. */
    private fun decodeCustom(f: File, w: Int, h: Int): Bitmap? {
        if (!f.exists()) return null
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var sample = 1
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2
            val raw = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            centerCrop(raw, w, h)
        }.getOrNull()
    }

    fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = max(w / src.width.toFloat(), h / src.height.toFloat())
        val cw = (w / scale).toInt().coerceAtMost(src.width)
        val ch = (h / scale).toInt().coerceAtMost(src.height)
        val x = (src.width - cw) / 2
        val y = (src.height - ch) / 2
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Rect(x, y, x + cw, y + ch), RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Procedural "liquid silk" wallpaper: soft gradient with smooth, lit folds. */
    fun generate(p: WallpaperPreset, w: Int, h: Int, seed: Int = p.id.hashCode()): Bitmap {
        // Render at half resolution; the content is soft so upscaling is invisible.
        val rw = max(64, w / 2)
        val rh = max(64, h / 2)
        val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(seed)
        val fw = rw.toFloat()
        val fh = rh.toFloat()

        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, fw * 0.3f, fh, p.bg, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, fw, fh, bg)

        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(fw * 0.25f, fh * 0.18f, fw * 0.9f, intArrayOf(withAlpha(p.glow, 150), withAlpha(p.glow, 0)), null, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, fw, fh, glow)

        val folds = p.folds
        for (k in folds.indices) {
            val y0 = fh * (0.12f + 0.17f * k + rnd.nextFloat() * 0.06f)
            val amp = fh * (0.12f + rnd.nextFloat() * 0.22f)
            val path = Path().apply {
                moveTo(-fw * 0.2f, y0 + amp * 0.3f)
                cubicTo(
                    fw * (0.15f + rnd.nextFloat() * 0.2f), y0 - amp,
                    fw * (0.55f + rnd.nextFloat() * 0.2f), y0 + amp * (0.4f + rnd.nextFloat()),
                    fw * 1.2f, y0 - amp * (rnd.nextFloat() - 0.3f),
                )
                lineTo(fw * 1.2f, fh * 1.3f)
                lineTo(-fw * 0.2f, fh * 1.3f)
                close()
            }
            val col = folds[k]
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, y0 - amp, fw * 0.2f, y0 + amp * 1.6f,
                    intArrayOf(withAlpha(col, 235), withAlpha(col, 150), withAlpha(col, 0)),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
                )
                maskFilter = BlurMaskFilter(fw * (0.012f + rnd.nextFloat() * 0.02f), BlurMaskFilter.Blur.NORMAL)
            }
            c.drawPath(path, fill)
            // Specular rim along the fold edge (gives the satin look)
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = fw * 0.012f
                color = withAlpha(p.glow, 90 + rnd.nextInt(80))
                maskFilter = BlurMaskFilter(fw * 0.01f, BlurMaskFilter.Blur.NORMAL)
            }
            val rimPath = Path().apply {
                moveTo(-fw * 0.2f, y0 + amp * 0.3f)
                // same curve, slightly offset
                val m = Matrix().apply { setTranslate(0f, fh * 0.004f) }
                addPath(path, m)
            }
            c.save()
            c.clipRect(0f, 0f, fw, fh)
            c.drawPath(rimPath, rim)
            c.restore()
        }

        // gentle vignette
        val vig = Paint().apply {
            shader = RadialGradient(fw / 2, fh * 0.45f, max(fw, fh) * 0.8f, intArrayOf(0, 0x40000000), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, fw, fh, vig)

        val out = Bitmap.createScaledBitmap(bmp, w, h, true)
        bmp.recycle()
        return out
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    private fun averageLuma(b: Bitmap): Float {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var sum = 0.0
        for (c in px) sum += (0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)) / 255.0
        return (sum / px.size).toFloat()
    }

    /** Separable running-sum box blur, repeated [passes] times (≈ gaussian). In place. */
    fun boxBlur(b: Bitmap, radius: Int, passes: Int) {
        val w = b.width
        val h = b.height
        val src = IntArray(w * h)
        b.getPixels(src, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(passes) {
            blurLine(src, tmp, w, h, radius, horizontal = true)
            blurLine(tmp, src, w, h, radius, horizontal = false)
        }
        b.setPixels(src, 0, w, 0, 0, w, h)
    }

    private fun blurLine(input: IntArray, out: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (l in 0 until lines) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            fun idx(i: Int): Int {
                val c = min(len - 1, max(0, i))
                return if (horizontal) l * w + c else c * w + l
            }
            for (i in -r..r) {
                val p = input[idx(i)]
                sa += p ushr 24; sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
            }
            for (i in 0 until len) {
                out[idx(i)] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val pOut = input[idx(i - r)]
                val pIn = input[idx(i + r + 1)]
                sa += (pIn ushr 24) - (pOut ushr 24)
                sr += ((pIn shr 16) and 255) - ((pOut shr 16) and 255)
                sg += ((pIn shr 8) and 255) - ((pOut shr 8) and 255)
                sb += (pIn and 255) - (pOut and 255)
            }
        }
    }
}
