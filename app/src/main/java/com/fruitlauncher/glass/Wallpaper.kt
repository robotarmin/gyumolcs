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

    /** Decode any image (picked photo), centre-cropped to the screen. */
    fun decodeUri(ctx: Context, uri: android.net.Uri, w: Int, h: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var sample = 1
        while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2
        val raw = ctx.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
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

    private fun cacheFile(ctx: Context) = java.io.File(ctx.cacheDir, "wallpaper_blur.png")
    private fun cacheIdFile(ctx: Context) = java.io.File(ctx.cacheDir, "wallpaper_blur.id")

    /** Keeps the small blurred copy on disk, so a cold start shows the right blur at once. */
    fun saveCache(ctx: Context, id: Int, wp: WallpaperBitmaps) = runCatching {
        cacheFile(ctx).outputStream().use { wp.blurredSmall.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cacheIdFile(ctx).writeText("$id:$zoom")
    }

    /** Cached blur for wallpaper [id], or null. Its "sharp" image is the small copy until the full load finishes. */
    fun loadCache(ctx: Context, id: Int): WallpaperBitmaps? = runCatching {
        if (cacheIdFile(ctx).readText().trim() != "$id:$zoom") return null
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
