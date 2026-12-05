package com.fruitlauncher.glass

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** How thick / opaque a glass surface is. */
enum class GlassKind { Regular, Thick, Clear }

/**
 * Global glass environment: the blurred wallpaper shader + live parameters.
 * Everything here is read in the draw phase only, so changes never trigger recomposition.
 */
@Stable
class GlassEnv {
    var wallpaper by mutableStateOf<WallpaperBitmaps?>(null)
    var screenW = 1f
    var screenH = 1f

    /** Angle (radians) the light comes from. Driven by device tilt when motion highlights are on. */
    var lightAngle by mutableFloatStateOf(DEFAULT_LIGHT)

    /** 0 = ultra clear … 1 = fully tinted (iOS 27 transparency slider). */
    var tintLevel by mutableFloatStateOf(0.35f)
    var reduceTransparency by mutableStateOf(false)

    /**
     * Scale of the zoomed-out Home Screen while the wallpaper chooser is open. The wallpaper is
     * drawn at the same scale, so glass maps its on-screen position back to wallpaper space.
     */
    var previewScale by mutableFloatStateOf(1f)

    /** 0 = sharp wallpaper behind the glass, 1 = background is already blurred (overlays, App Library). */
    var backdropBlur by mutableFloatStateOf(0f)

    /**
     * One compiled AGSL program shared by every glass surface. Each draw sets its own uniforms;
     * Android snapshots a fresh native shader per draw, so sharing is safe and avoids recompiling.
     */
    val shader: RuntimeShader by lazy { RuntimeShader(GLASS_AGSL) }

    private var cachedFor: WallpaperBitmaps? = null
    private var cachedShader: BitmapShader? = null

    fun wallShader(): BitmapShader? {
        val wp = wallpaper ?: return null
        if (cachedFor !== wp) {
            cachedShader = BitmapShader(wp.blurredSmall, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
                setLocalMatrix(Matrix().apply {
                    setScale(screenW / wp.blurredSmall.width, screenH / wp.blurredSmall.height)
                })
            }
            cachedFor = wp
        }
        return cachedShader
    }

    private var sharpFor: WallpaperBitmaps? = null
    private var cachedSharp: BitmapShader? = null

    /** Full-resolution wallpaper, so clear glass can show (refracted) detail behind it. */
    fun sharpShader(): BitmapShader? {
        val wp = wallpaper ?: return null
        if (sharpFor !== wp) {
            val bmp = wp.sharp.asAndroidBitmap()
            cachedSharp = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
                setLocalMatrix(Matrix().apply { setScale(screenW / bmp.width, screenH / bmp.height) })
            }
            sharpFor = wp
        }
        return cachedSharp
    }

    /** How much of the blurred (frosted) sample to use vs. the sharp one. */
    fun frost(kind: GlassKind): Float {
        val t = tintLevel
        val base = when (kind) {
            GlassKind.Regular -> lerp(0.12f, 1f, t)
            GlassKind.Clear -> lerp(0.05f, 0.9f, t)
            GlassKind.Thick -> 1f
        }
        return maxOf(base, backdropBlur)
    }

    fun tint(kind: GlassKind): Color {
        val t = tintLevel
        if (reduceTransparency) return Color(0xFF2C2C2E).copy(alpha = 0.97f)
        return when (kind) {
            GlassKind.Regular -> Color.Black.copy(alpha = lerp(0.02f, 0.62f, t))
            GlassKind.Thick -> Color(0xFF1C1C1E).copy(alpha = lerp(0.38f, 0.90f, t))
            GlassKind.Clear -> Color.Black.copy(alpha = lerp(0.08f, 0.55f, t))
        }
    }

    companion object {
        /** Light from the top-left. */
        const val DEFAULT_LIGHT = -2.214f
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

val LocalGlass = staticCompositionLocalOf { GlassEnv() }

/**
 * Liquid-glass material: samples the pre-blurred wallpaper with edge refraction,
 * tint, a darkened outer rim (iOS 27) and light-dependent specular highlights.
 * Cost per pixel: one bilinear texture fetch + a handful of ALU ops.
 */
private const val GLASS_AGSL = """
uniform shader wall;
uniform shader sharp;
uniform float uFrost;
uniform float2 uSize;
uniform float2 uOrigin;
uniform float2 uScale;
uniform float uExt;
uniform float uN;
uniform float uSlack;
uniform float4 uTint;
uniform float2 uLight;
uniform float uRefract;
uniform float uBezel;
uniform float uSpec;
uniform float uDark;
uniform float uDensity;
uniform float uSat;

half4 main(float2 fc) {
    float2 hs = uSize * 0.5;
    float2 p = fc - hs;
    // continuous corner ~ superellipse quadrant of extent uExt (the exact outline comes from a clip path)
    float e = min(uExt, min(hs.x, hs.y));
    float2 q = abs(p) - hs + e;
    float d;
    float2 n;
    if (q.x > 0.0 && q.y > 0.0) {
        float2 qp = pow(q, float2(uN));
        d = pow(qp.x + qp.y, 1.0 / uN) - e;
        n = normalize(pow(q, float2(uN - 1.0)));
    } else if (q.x > q.y) { d = q.x - e; n = float2(1.0, 0.0); }
    else { d = q.y - e; n = float2(0.0, 1.0); }
    float aa = clamp(0.5 - d + uSlack, 0.0, 1.0);
    if (aa <= 0.0) { return half4(0.0); }
    n *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);

    float inside = -d;
    float edge = 1.0 - clamp(inside / uBezel, 0.0, 1.0);
    float bend = edge * edge * edge;

    // lens: near the rim, sample from further inside -> magnified, bent edges
    // uScale maps local pixels to screen pixels when the surface is scaled (zoom animations)
    float2 sp = uOrigin + (fc - n * (uRefract * bend)) * uScale;
    float3 col = float3(wall.eval(sp).rgb);
    if (uFrost < 0.999) {
        // clear glass: show the real wallpaper, bent by the lens (with a little extra magnification)
        float2 cp = uOrigin + (hs + (fc - hs) * 0.96 - n * (uRefract * 1.6 * bend)) * uScale;
        col = mix(float3(sharp.eval(cp).rgb), col, uFrost);
    }

    float l = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = mix(float3(l), col, uSat);
    col = mix(col, uTint.rgb, uTint.a);

    // darkened outer edge
    float outer = 1.0 - clamp(inside / (1.4 * uDensity), 0.0, 1.0);
    col *= 1.0 - uDark * outer;

    // specular rim: strong on the side facing the light, softer on the opposite side
    float f = dot(n, uLight);
    float band = smoothstep(0.25 * uDensity, 0.9 * uDensity, inside) * (1.0 - smoothstep(1.4 * uDensity, 2.8 * uDensity, inside));
    float spec = pow(max(f, 0.0), 2.5) + 0.5 * pow(max(-f, 0.0), 2.5);
    col += uSpec * spec * band;
    // soft light pooled in the bezel
    col += uSpec * 0.12 * bend * (0.4 + 0.6 * max(f, 0.0));

    return half4(half3(col * aa), half(aa));
}
"""

/**
 * Draws a liquid-glass background behind the content.
 * @param radius corner radius; use a huge value for capsules.
 * @param alpha optional fade (read during draw only).
 */
fun Modifier.glass(
    radius: Dp,
    kind: GlassKind = GlassKind.Regular,
    alpha: () -> Float = { 1f },
    tintOverride: Color? = null,
): Modifier = composed {
    val env = LocalGlass.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    val far = remember { mutableStateOf(Offset.Zero) }
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    this
        .onGloballyPositioned {
            coords[0] = it
            origin.value = it.positionInWindow()
            far.value = it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat()))
        }
        .drawWithCache {
            val shader = env.shader
            val brush = ShaderBrush(shader)
            val rPx = radius.toPx().coerceAtMost(size.minDimension / 2f)
            val density = density
            val capsule = rPx >= size.minDimension / 2f - 0.5f
            val outline = if (capsule) null else Squircle.smoothRect(size.width, size.height, rPx).asComposePath()
            onDrawBehind {
                val a = alpha()
                if (a <= 0.001f) return@onDrawBehind
                val wall = env.wallShader()
                val tint = tintOverride ?: env.tint(kind)
                if (wall == null || env.reduceTransparency) {
                    val fc = tint.copy(alpha = if (env.reduceTransparency) tint.alpha else 0.6f)
                    if (outline != null) drawPath(outline, fc, alpha = a) else drawRoundRectSmooth(fc, rPx, a)
                    return@onDrawBehind
                }
                shader.setInputShader("wall", wall)
                shader.setInputShader("sharp", env.sharpShader() ?: wall)
                shader.setFloatUniform("uFrost", env.frost(kind))
                shader.setFloatUniform("uSize", size.width, size.height)
                // read the state first: that subscribes this draw to position changes (e.g. a menu's
                // open animation), otherwise the recorded sample spot goes stale; then take the live value
                val tracked = origin.value
                @Suppress("UNUSED_VARIABLE") val trackedFar = far.value
                val c = coords[0]?.takeIf { it.isAttached }
                var o = c?.positionInWindow() ?: tracked
                // a scaled layer (e.g. a folder zooming open) must sample the wallpaper it actually
                // covers on screen, not a full-size area that runs off the screen edge
                var sx = 1f; var sy = 1f
                if (c != null && size.width > 0f && size.height > 0f) {
                    val far = c.localToWindow(Offset(size.width, size.height))
                    sx = ((far.x - o.x) / size.width).coerceIn(0.01f, 10f)
                    sy = ((far.y - o.y) / size.height).coerceIn(0.01f, 10f)
                }
                val ps = env.previewScale
                if (ps < 0.999f) {
                    val cx = env.screenW / 2f
                    val cy = env.screenH / 2f
                    o = Offset((o.x - cx) / ps + cx, (o.y - cy) / ps + cy)
                    sx /= ps; sy /= ps
                }
                shader.setFloatUniform("uOrigin", o.x, o.y)
                shader.setFloatUniform("uScale", sx, sy)
                if (capsule) {
                    shader.setFloatUniform("uExt", rPx)
                    shader.setFloatUniform("uN", 2f)
                    shader.setFloatUniform("uSlack", 0f)
                } else {
                    shader.setFloatUniform("uExt", rPx * 1.575f)
                    shader.setFloatUniform("uN", 3.6f)
                    shader.setFloatUniform("uSlack", rPx * 0.05f + 1f)
                }
                shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, tint.alpha)
                val ang = env.lightAngle
                shader.setFloatUniform("uLight", cos(ang), sin(ang))
                val minDim = size.minDimension
                val (refract, bezel, spec) = when (kind) {
                    GlassKind.Clear -> Triple(minDim * 0.10f, minDim * 0.22f, 0.30f)
                    GlassKind.Regular -> Triple(minOf(minDim * 0.16f, 14f * density), minOf(minDim * 0.30f, 22f * density), 0.26f)
                    GlassKind.Thick -> Triple(8f * density, 16f * density, 0.20f)
                }
                shader.setFloatUniform("uRefract", refract)
                shader.setFloatUniform("uBezel", bezel.coerceAtLeast(1f))
                shader.setFloatUniform("uSpec", spec)
                shader.setFloatUniform("uDark", 0.35f)
                shader.setFloatUniform("uDensity", density)
                // no saturation boost: glass should show the wallpaper's own colours, not punchier ones
                shader.setFloatUniform("uSat", 1f)
                // fill the exact outline (a convex path fill is cheap on the GPU, unlike a clip to it)
                if (outline != null) drawPath(outline, brush, alpha = a) else drawRect(brush, alpha = a)
            }
        }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoundRectSmooth(c: Color, r: Float, a: Float) {
    drawRoundRect(c, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r), alpha = a)
}

/** Default glass corner radius for capsules. */
val Capsule: Dp = 999.dp

/**
 * Moves the specular highlight with device tilt, like the lighting on iOS's dock and folders.
 * Uses the cheap game-rotation-vector sensor at UI rate and only publishes meaningful changes.
 */
class MotionLight(context: Context, private val env: GlassEnv) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val rot = FloatArray(9)
    private val ori = FloatArray(3)
    private var smooth = GlassEnv.DEFAULT_LIGHT
    private var running = false

    fun start() {
        if (running || sensor == null) return
        running = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (!running) return
        sm?.unregisterListener(this)
        running = false
        env.lightAngle = GlassEnv.DEFAULT_LIGHT
        smooth = GlassEnv.DEFAULT_LIGHT
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, ori)
        val pitch = ori[1] // tilt forward/back
        val roll = ori[2]  // tilt left/right
        // Light stays "up" in the world; tilting the phone swings it around the glass rim.
        val target = atan2(-cos(roll.coerceIn(-1.2f, 1.2f)) + 0.2f * sin(pitch), -sin(roll.coerceIn(-1.2f, 1.2f)) * 1.4f - 0.6f)
        smooth += (target - smooth) * 0.2f
        if (abs(smooth - env.lightAngle) > 0.02f) env.lightAngle = smooth
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
