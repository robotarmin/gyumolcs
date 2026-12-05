package com.fruitlauncher.glass

import android.app.WallpaperManager
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Environment
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.max
import kotlin.math.min

/**
 * Copy of the wallpaper the system shows behind the launcher. Owning the pixels lets every glass
 * element sample a pre-blurred copy (computed once) instead of blurring the screen every frame.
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

object Wallpapers {

    /** True when the system wallpaper pixels can be read (needs All files access on Android 13+). */
    fun canReadSystem(): Boolean = Environment.isExternalStorageManager()

    /**
     * The current system (home) wallpaper, centre-cropped to the screen the way the system
     * image wallpaper draws it. Null for live wallpapers or without permission.
     */
    fun loadSystem(ctx: Context, w: Int, h: Int): Bitmap? {
        val wm = WallpaperManager.getInstance(ctx)
        if (wm.wallpaperInfo != null) return null
        if (!canReadSystem()) return null
        val raw = runCatching { decodeSystemFile(wm, w, h) }.getOrNull()
            ?: runCatching { (wm.getDrawable(WallpaperManager.FLAG_SYSTEM) ?: wm.drawable)?.let(::drawableToBitmap) }.getOrNull()
            ?: return null
        return centerCrop(raw, w, h)
    }

    private fun decodeSystemFile(wm: WallpaperManager, w: Int, h: Int): Bitmap? {
        val pfd = wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM) ?: return null
        return pfd.use {
            val fd = it.fileDescriptor
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFileDescriptor(fd, null, o)
            var sample = 1
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2
            android.system.Os.lseek(fd, 0, android.system.OsConstants.SEEK_SET)
            BitmapFactory.decodeFileDescriptor(fd, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    private fun drawableToBitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val bw = d.intrinsicWidth.coerceAtLeast(1)
        val bh = d.intrinsicHeight.coerceAtLeast(1)
        return Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also {
            d.setBounds(0, 0, bw, bh); d.draw(Canvas(it))
        }
    }

    /**
     * Stand-in used when the wallpaper pixels can't be read (live wallpaper / no permission):
     * a soft gradient from the wallpaper's colours, which need no permission.
     */
    fun fromSystemColors(ctx: Context, w: Int, h: Int): Bitmap {
        val c = runCatching { WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        val a = c?.primaryColor?.toArgb() ?: 0xFF2C2C2E.toInt()
        val b = c?.secondaryColor?.toArgb() ?: a
        val t = c?.tertiaryColor?.toArgb() ?: b
        return gradientBitmap(intArrayOf(b, a, t), w, h)
    }

    private fun gradientBitmap(colors: IntArray, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
        Canvas(bmp).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        return bmp
    }

    /**
     * Decode any image (picked photo), upright and centre-cropped to the screen. ImageDecoder
     * applies the EXIF orientation (camera photos are often stored sideways), which BitmapFactory
     * ignores, and also reads HEIF.
     */
    fun decodeUri(ctx: Context, uri: android.net.Uri, w: Int, h: Int): Bitmap? = runCatching {
        val src = android.graphics.ImageDecoder.createSource(ctx.contentResolver, uri)
        val raw = android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            // software pixels: centerCrop draws it into a plain Canvas
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            // downsample large photos but never below the screen size (either orientation)
            val big = max(info.size.width, info.size.height)
            val small = min(info.size.width, info.size.height)
            var sample = 1
            while (big / (sample * 2) >= max(w, h) && small / (sample * 2) >= min(w, h)) sample *= 2
            decoder.setTargetSampleSize(sample)
        }
        centerCrop(raw, w, h)
    }.getOrNull()

    /**
     * The system image wallpaper is drawn this much larger than a plain centre-crop while the
     * launcher is showing (its own wallpaper zoom, also used on the lock screen; 1.067 measured on a
     * LineageOS-based Android 16 phone). Launcher-side copies use the same zoom so the glass lines up
     * and nothing jumps when the system takes over. Adjustable in Launcher Settings.
     */
    @Volatile var zoom = 1.067f

    /** Screen-sized bitmap → what the launcher draws/samples (zoomed like the system). */
    fun prepare(src: Bitmap): WallpaperBitmaps {
        val sharp = zoomCenter(src, zoom)
        val small = blurLinear(sharp, factor = 8, radius = 3, passes = 3)
        return WallpaperBitmaps(
            sharp = sharp.asImageBitmap(),
            blurredSmall = small,
            blurred = small.asImageBitmap(),
            width = sharp.width,
            height = sharp.height,
            luminance = averageLuma(small),
        )
    }

    private fun cacheFile(ctx: Context) = java.io.File(ctx.cacheDir, "wallpaper_blur.png")
    private fun cacheIdFile(ctx: Context) = java.io.File(ctx.cacheDir, "wallpaper_blur.id")

    /** Keeps the small blurred copy on disk, so a cold start shows the right blur at once. */
    fun saveCache(ctx: Context, id: Int, wp: WallpaperBitmaps) = runCatching {
        cacheFile(ctx).outputStream().use { wp.blurredSmall.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cacheIdFile(ctx).writeText("$id:$zoom:lin")
    }

    /** Cached blur for wallpaper [id], or null. Its "sharp" image is the small copy until the full load finishes. */
    fun loadCache(ctx: Context, id: Int): WallpaperBitmaps? = runCatching {
        if (cacheIdFile(ctx).readText().trim() != "$id:$zoom:lin") return null
        val small = BitmapFactory.decodeFile(cacheFile(ctx).path)?.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        WallpaperBitmaps(small.asImageBitmap(), small, small.asImageBitmap(), small.width, small.height, averageLuma(small))
    }.getOrNull()

    private fun zoomCenter(src: Bitmap, z: Float): Bitmap {
        if (z <= 1.001f) return src
        val cw = (src.width / z).toInt()
        val ch = (src.height / z).toInt()
        val x = (src.width - cw) / 2
        val y = (src.height - ch) / 2
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Rect(x, y, x + cw, y + ch), RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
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

    private fun averageLuma(b: Bitmap): Float {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var sum = 0.0
        for (c in px) sum += (0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)) / 255.0
        return (sum / px.size).toFloat()
    }

    // sRGB <-> 16-bit linear light. Averaging gamma-encoded values (a plain blur) makes mixed
    // detail darker and richer than the eye sees it in the sharp image; light mixes linearly.
    private val toLinear = IntArray(256) { i ->
        val c = i / 255.0
        val l = if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        (l * 65535 + 0.5).toInt()
    }
    private val toSrgb = ByteArray(65536) { i ->
        val l = i / 65535.0
        val c = if (l <= 0.0031308) l * 12.92 else 1.055 * Math.pow(l, 1 / 2.4) - 0.055
        (c * 255 + 0.5).toInt().coerceIn(0, 255).toByte()
    }

    /**
     * Blurred copy at 1/[factor] size: exact area-average downscale, then a separable box blur
     * ([passes] times ≈ gaussian), all in linear light so colours keep the sharp image's look.
     */
    fun blurLinear(src: Bitmap, factor: Int, radius: Int, passes: Int): Bitmap {
        val w = max(24, src.width / factor)
        val h = max(24, src.height / factor)
        val sw = src.width; val sh = src.height
        val row = IntArray(sw)
        val r = IntArray(w * h); val g = IntArray(w * h); val b = IntArray(w * h); val n = IntArray(w * h)
        for (y in 0 until sh) {
            src.getPixels(row, 0, sw, 0, y, sw, 1)
            val oy = (y * h / sh).coerceAtMost(h - 1) * w
            for (x in 0 until sw) {
                val p = row[x]
                val o = oy + (x * w / sw).coerceAtMost(w - 1)
                r[o] += toLinear[(p shr 16) and 255]; g[o] += toLinear[(p shr 8) and 255]; b[o] += toLinear[p and 255]; n[o]++
            }
        }
        for (i in 0 until w * h) { val c = max(1, n[i]); r[i] /= c; g[i] /= c; b[i] /= c }
        val tmp = IntArray(w * h)
        for (ch in arrayOf(r, g, b)) repeat(passes) {
            blurChannel(ch, tmp, w, h, radius, horizontal = true)
            blurChannel(tmp, ch, w, h, radius, horizontal = false)
        }
        val out = IntArray(w * h) { i ->
            (0xFF shl 24) or
                ((toSrgb[r[i].coerceIn(0, 65535)].toInt() and 255) shl 16) or
                ((toSrgb[g[i].coerceIn(0, 65535)].toInt() and 255) shl 8) or
                (toSrgb[b[i].coerceIn(0, 65535)].toInt() and 255)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(out, 0, w, 0, 0, w, h) }
    }

    private fun blurChannel(input: IntArray, out: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (l in 0 until lines) {
            fun idx(i: Int): Int {
                val c = min(len - 1, max(0, i))
                return if (horizontal) l * w + c else c * w + l
            }
            var sum = 0
            for (i in -r..r) sum += input[idx(i)]
            for (i in 0 until len) {
                out[idx(i)] = sum / div
                sum += input[idx(i + r + 1)] - input[idx(i - r)]
            }
        }
    }
}
