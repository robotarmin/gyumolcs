package com.fruitlauncher.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Records the Home Screen content into [Launcher.homeLayer] while drawing it as usual. Recording
 * only stores references to the children's display lists, so it costs almost nothing per frame.
 * Put it after the content's graphicsLayer so the recorded coordinates include its blur zoom.
 */
fun Modifier.recordHomeLayer(l: Launcher): Modifier = composed {
    val layer = rememberGraphicsLayer()
    remember(layer) { l.homeLayer = layer }
    this
        .onGloballyPositioned { l.homeCoords = it; l.homeBounds = it.boundsInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** Records the scene below menus into [Launcher.sceneLayer] (see there). */
fun Modifier.recordScene(l: Launcher): Modifier = composed {
    val layer = rememberGraphicsLayer()
    remember(layer) { l.sceneLayer = layer }
    this
        .onGloballyPositioned { l.sceneCoords = it }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** What a backdrop blurs: the Home Screen only (folders), or the whole scene below menus. */
enum class BackdropSource { Home, Scene }

/**
 * Real backdrop blur of the launcher's own content (icons, widgets, dock) inside [shape]. The
 * glass shader only sees the wallpaper, so without this, panels hide the icons under them instead of
 * blurring them like iOS. Put it after `.glass(...)` so it draws over the frosted wallpaper.
 */
fun Modifier.contentBackdrop(
    l: Launcher,
    shape: Shape,
    blur: Dp = 18.dp,
    alpha: () -> Float = { 0.75f },
    source: BackdropSource = BackdropSource.Scene,
): Modifier = composed {
    val blurLayer = rememberGraphicsLayer()
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // state, so the draw re-runs when the panel moves or scales (open animation)
    val placed = remember { mutableStateOf(Rect.Zero) }
    this
        .onGloballyPositioned { coords[0] = it; placed.value = it.boundsInRoot() }
        .drawBehind {
            @Suppress("UNUSED_VARIABLE") val tracked = placed.value
            @Suppress("UNUSED_VARIABLE") val homeMoved = l.homeBounds
            val home = source == BackdropSource.Home
            val src = (if (home) l.homeLayer else l.sceneLayer) ?: return@drawBehind
            val c = coords[0]?.takeIf { it.isAttached } ?: return@drawBehind
            val h = (if (home) l.homeCoords else l.sceneCoords)?.takeIf { it.isAttached } ?: return@drawBehind
            val a = alpha()
            if (a <= 0.01f) return@drawBehind
            // map the home content into this panel: handles the panel's own scale (open
            // animation, uneven in x and y) and the zoomed-out, blurred home behind folders
            val hw = h.size.width.toFloat()
            val hh = h.size.height.toFloat()
            if (hw <= 0f || hh <= 0f) return@drawBehind
            val p0 = c.localPositionOf(h, Offset.Zero)
            val kx = (c.localPositionOf(h, Offset(hw, 0f)).x - p0.x) / hw
            val ky = (c.localPositionOf(h, Offset(0f, hh)).y - p0.y) / hh
            val r = blur.toPx()
            blurLayer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
            blurLayer.alpha = a
            blurLayer.record(h.size) { drawLayer(src) }
            val clip = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
            clipPath(clip) {
                translate(p0.x, p0.y) {
                    scale(kx, ky, pivot = Offset.Zero) { drawLayer(blurLayer) }
                }
            }
        }
}
