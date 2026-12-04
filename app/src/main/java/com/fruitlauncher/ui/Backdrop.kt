package com.fruitlauncher.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Records the Home Screen content into [Launcher.homeLayer] while drawing it as usual. Recording
 * only stores references to the children's display lists, so it costs almost nothing per frame.
 */
fun Modifier.recordHomeLayer(l: Launcher): Modifier = composed {
    val layer = rememberGraphicsLayer()
    remember(layer) { l.homeLayer = layer }
    drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }
}

/**
 * Real backdrop blur of the launcher's own content (icons, widgets, dock) inside [shape]. The
 * glass shader only sees the wallpaper, so without this, panels hide the icons under them instead of
 * blurring them like iOS. Put it after `.glass(...)` so it draws over the frosted wallpaper.
 */
fun Modifier.contentBackdrop(l: Launcher, shape: Shape, blur: Dp = 18.dp, alpha: () -> Float = { 0.75f }): Modifier = composed {
    val blurLayer = rememberGraphicsLayer()
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // state, so the draw re-runs when the panel moves or scales (open animation)
    val placed = remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    this
        .onGloballyPositioned { coords[0] = it; placed.value = it.boundsInRoot() }
        .drawBehind {
            @Suppress("UNUSED_VARIABLE") val tracked = placed.value
            val src = l.homeLayer ?: return@drawBehind
            val c = coords[0]?.takeIf { it.isAttached } ?: return@drawBehind
            val a = alpha()
            if (a <= 0.01f) return@drawBehind
            // the panel may itself be scaled (open animation); map root coordinates into it
            val root = c.boundsInRoot()
            val s = if (size.width > 0f) (root.width / size.width).coerceAtLeast(0.01f) else 1f
            val r = blur.toPx()
            blurLayer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
            blurLayer.alpha = a
            val rootSize = IntSize(l.glass.screenW.toInt(), l.glass.screenH.toInt())
            blurLayer.record(rootSize) { drawLayer(src) }
            val clip = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
            clipPath(clip) {
                scale(1f / s, 1f / s, pivot = Offset.Zero) {
                    translate(-root.left, -root.top) { drawLayer(blurLayer) }
                }
            }
        }
}
