package com.fruitlauncher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastFirstOrNull
import com.fruitlauncher.Badges
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.AppKey
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.HomeItem
import com.fruitlauncher.data.IconStyle
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.IconShape
import com.fruitlauncher.glass.glassEdge
import com.fruitlauncher.glass.glass
import kotlin.math.PI
import kotlin.math.sin

/** True while rendering static previews (Edit Pages thumbnails, drag ghosts). */
val LocalThumbnail = compositionLocalOf { false }

/** Shared jiggle clock (0..1) while in edit mode; null otherwise. */
val LocalJiggle = compositionLocalOf<State<Float>?> { null }

@Composable
fun rememberAppIcon(app: AppInfo?, sizePx: Int): ImageBitmap? {
    val l = LocalLauncher.current
    val ver = l.repo.iconVersion
    val initial = remember(app?.key, sizePx, ver) { app?.let { l.repo.cachedIcon(it, sizePx) } }
    val st = produceState(initial, app?.key, sizePx, ver) {
        if (app != null) value = l.repo.cachedIcon(app, sizePx) ?: l.repo.loadIcon(app, sizePx)
    }
    return st.value
}

@Composable
fun IconImage(app: AppInfo?, size: Dp, modifier: Modifier = Modifier, pressed: Boolean = false) {
    val l = LocalLauncher.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp = rememberAppIcon(app, px)
    // Clear and Tinted icons are glass: the wallpaper shows through, as set by the Liquid Glass slider
    val clear = l.settings.iconStyle != IconStyle.Default
    Box(
        modifier
            .size(size)
            .then(if (clear) Modifier.glass(size * com.fruitlauncher.glass.Squircle.ICON_RATIO, GlassKind.Clear) else Modifier)
            // tiny icons (folder tiles, library clusters) are too small for a visible edge
            .then(if (bmp != null && size >= 28.dp) Modifier.glassEdge(IconShape, size * 0.016f, if (clear) 1.4f else 1f) else Modifier),
    ) {
        if (bmp != null) {
            Image(
                bmp, app?.label, Modifier.fillMaxSize(),
                colorFilter = if (pressed) ColorFilter.tint(Color.Black.copy(alpha = 0.32f), BlendMode.SrcAtop) else null,
            )
        } else {
            Box(Modifier.fillMaxSize().clip(IconShape).background(Color.White.copy(alpha = 0.18f)))
        }
    }
}

@Composable
fun IconLabel(text: String, width: Dp, modifier: Modifier = Modifier, color: Color = Color.White) {
    BasicText(
        text, modifier.width(width),
        style = Ios.iconLabel.copy(textAlign = TextAlign.Center, color = color, shadow = if (color == Color.White) Ios.iconLabel.shadow else null),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun NotificationBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .sizeIn(minWidth = 22.dp, minHeight = 22.dp)
            .background(Ios.red, CircleShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(if (count > 99) "99+" else count.toString(), style = Ios.caption.copy(color = Color.White, fontSize = 13.sp))
    }
}

@Composable
fun MinusBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    // iOS 26: light gray glass disc with a black bar, regardless of appearance
    Box(
        modifier
            .size(26.dp)
            .glass(13.dp, GlassKind.Thick, tintOverride = Color(0xE89C9CA1))
            .tapOnly(onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(G.Minus, Color.Black, 15.dp, stroke = 2.8f) }
}

/** Rotation for the iOS "jiggle" in edit mode, per-item phase. */
fun Modifier.jiggle(state: State<Float>?, seed: String, hidden: Boolean = false, scale: Float = 1f): Modifier = graphicsLayer {
    alpha = if (hidden) 0f else 1f
    scaleX = scale; scaleY = scale
    rotationZ = if (state != null) {
        val ph = (seed.hashCode() and 0xff) / 255f
        sin((state.value + ph) * 2 * PI).toFloat() * 1.5f
    } else 0f
}

fun Modifier.tapOnly(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val up = waitUpOrMove(down, viewConfiguration.touchSlop * 2)
        if (up != null) { up.consume(); onTap() }
    }
}

/** Waits for the pointer to lift without moving beyond [slop]. Returns the up change, or null if cancelled. */
suspend fun AwaitPointerEventScope.waitUpOrMove(down: PointerInputChange, slop: Float): PointerInputChange? {
    while (true) {
        val ev = awaitPointerEvent()
        val c = ev.changes.fastFirstOrNull { it.id == down.id } ?: return null
        if (c.isConsumed) return null
        if (!c.pressed) return c
        if ((c.position - down.position).getDistance() > slop) return null
    }
}

/**
 * iOS item gestures: tap, long-press (context menu) and long-press-then-drag.
 * In edit mode a drag starts as soon as the finger moves.
 */
fun Modifier.itemGestures(
    editMode: () -> Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: (Offset) -> Unit,
    pressed: MutableState<Boolean>? = null,
): Modifier = composed {
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val drag by rememberUpdatedState(onDragStart)
    val haptic = LocalLauncher.current.activity
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume() // keep parent tap / long-press detectors out; scrolling still works
            val slop = viewConfiguration.touchSlop
            if (editMode()) {
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.fastFirstOrNull { it.id == down.id } ?: break
                    if (c.isConsumed) break
                    if (!c.pressed) { c.consume(); tap(); break }
                    if ((c.position - down.position).getDistance() > slop) {
                        c.consume(); drag(c.position); break
                    }
                }
                return@awaitEachGesture
            }
            pressed?.value = true
            var result: PointerInputChange? = null
            val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                result = waitUpOrMove(down, slop)
                false
            } == null
            pressed?.value = false
            if (!timedOut) {
                result?.let { it.consume(); tap() }
                return@awaitEachGesture
            }
            haptic.haptic()
            long()
            // keep following: moving after the long press turns into a drag (iOS behaviour)
            while (true) {
                val ev = awaitPointerEvent()
                val c = ev.changes.fastFirstOrNull { it.id == down.id } ?: break
                if (!c.pressed) { c.consume(); break }
                if ((c.position - down.position).getDistance() > slop * 1.6f) {
                    c.consume(); drag(c.position); break
                }
                c.consume()
            }
        }
    }
}

/** Registers the element's LayoutCoordinates for drag & drop hit testing / drop animations. */
fun Modifier.registerItem(id: String): Modifier = composed {
    if (LocalThumbnail.current) return@composed Modifier
    val l = LocalLauncher.current
    val holder = remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(id) {
        onDispose { if (l.drag.itemCoords[id] === holder.value) l.drag.itemCoords.remove(id) }
    }
    onPlaced { holder.value = it; l.drag.itemCoords[id] = it }
}

fun LayoutCoordinates?.windowRect() = this?.takeIf { it.isAttached }?.boundsInWindow()

// ---------------------------------------------------------------------------------- cells

@Composable
fun AppCell(item: AppItem, iconSize: Dp, labelWidth: Dp, showLabel: Boolean, inDock: Boolean, topPad: Dp, modifier: Modifier = Modifier) {
    val l = LocalLauncher.current
    val app = l.app(item.key)
    val pressed = remember { mutableStateOf(false) }
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val jig = LocalJiggle.current
    val hidden = l.drag.item?.id == item.id
    val folderHover = l.drag.folderTarget == item.id
    val hoverScale by animateFloatAsState(if (folderHover) 1.12f else 1f, spring(0.6f, 500f), label = "fh")
    val badge = if (l.settings.badges) Badges.counts[item.key.pkg] ?: 0 else 0

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(topPad))
        Box(Modifier.jiggle(jig, item.id, hidden, hoverScale)) {
            if (folderHover) Box(Modifier.matchParentSizeCompat(iconSize).glass(iconSize * com.fruitlauncher.glass.Squircle.ICON_RATIO))
            IconImage(
                app, iconSize,
                Modifier
                    .registerItem(item.id)
                    .onPlaced { coords.value = it }
                    .graphicsLayer {
                        if (folderHover) { scaleX = 0.8f; scaleY = 0.8f }
                        alpha = if (l.homeGesture.hiddenId == item.id) 0f else 1f
                    }
                    .itemGestures(
                        editMode = { l.editMode },
                        onTap = { if (!l.editMode && app != null) l.launch(app, coords.value.windowRect()) },
                        onLongPress = {
                            val r = coords.value.windowRect() ?: return@itemGestures
                            l.showMenu(MenuTarget(MenuKind.App, r, item, app, inDock = inDock, iconSize = iconSize))
                        },
                        onDragStart = { local ->
                            val c = coords.value ?: return@itemGestures
                            val r = c.boundsInWindow()
                            l.drag.start(item, c.localToWindow(local), r.topLeft, Size(r.width, r.height))
                        },
                        pressed = pressed,
                    ),
                pressed = pressed.value,
            )
            if (badge > 0 && !l.editMode) NotificationBadge(badge, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
            if (l.editMode && !hidden) MinusBadge({ l.askRemove(item) }, Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp))
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(app?.label ?: "", labelWidth, Modifier.graphicsLayer { alpha = if (hidden) 0f else 1f })
        }
    }
}

private fun Modifier.matchParentSizeCompat(s: Dp) = size(s)

/** The 3×3 mini-icon grid shown on a folder tile (and in the App Library). */
@Composable
fun FolderTileContent(apps: List<AppKey>, size: Dp) {
    val l = LocalLauncher.current
    val mini = size * 0.2f
    val gap = size * 0.065f
    val pad = (size - mini * 3 - gap * 2) / 2
    Box(Modifier.size(size)) {
        apps.take(9).forEachIndexed { i, k ->
            val x = pad + (mini + gap) * (i % 3)
            val y = pad + (mini + gap) * (i / 3)
            IconImage(l.app(k), mini, Modifier.offset(x, y))
        }
    }
}

@Composable
fun FolderCell(item: FolderItem, iconSize: Dp, labelWidth: Dp, showLabel: Boolean, inDock: Boolean, topPad: Dp, modifier: Modifier = Modifier) {
    val l = LocalLauncher.current
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val jig = LocalJiggle.current
    val hidden = l.drag.item?.id == item.id || l.openFolder?.folder === item
    val folderHover = l.drag.folderTarget == item.id
    val hoverScale by animateFloatAsState(if (folderHover) 1.15f else 1f, spring(0.6f, 500f), label = "fh")
    val badge = if (l.settings.badges) item.apps.sumOf { Badges.counts[it.pkg] ?: 0 } else 0

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(topPad))
        Box(Modifier.jiggle(jig, item.id, hidden, hoverScale)) {
            Box(
                Modifier
                    .size(iconSize)
                    .registerItem(item.id)
                    .onPlaced { coords.value = it }
                    .glass(iconSize * com.fruitlauncher.glass.Squircle.ICON_RATIO)
                    .itemGestures(
                        editMode = { l.editMode },
                        onTap = {
                            val r = coords.value.windowRect() ?: return@itemGestures
                            l.openFolder = OpenFolder(item, item.name, null, r)
                        },
                        onLongPress = {
                            val r = coords.value.windowRect() ?: return@itemGestures
                            l.showMenu(MenuTarget(MenuKind.Folder, r, item, inDock = inDock, iconSize = iconSize))
                        },
                        onDragStart = { local ->
                            val c = coords.value ?: return@itemGestures
                            val r = c.boundsInWindow()
                            l.drag.start(item, c.localToWindow(local), r.topLeft, Size(r.width, r.height))
                        },
                    ),
            ) { FolderTileContent(item.apps, iconSize) }
            if (badge > 0 && !l.editMode) NotificationBadge(badge, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
            if (l.editMode && !hidden) MinusBadge({ l.askRemove(item) }, Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp))
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(item.name, labelWidth, Modifier.graphicsLayer { alpha = if (hidden) 0f else 1f })
        }
    }
}

/** Generic cell for dock/grid. */
@Composable
fun ItemCell(item: HomeItem, m: GridMetrics, inDock: Boolean, modifier: Modifier = Modifier) {
    val showLabel = m.showLabels && !inDock
    val top = if (inDock) 0.dp else m.iconTop
    when (item) {
        is AppItem -> AppCell(item, m.icon, m.colW - 4.dp, showLabel, inDock, top, modifier)
        is FolderItem -> FolderCell(item, m.icon, m.colW - 4.dp, showLabel, inDock, top, modifier)
        else -> {}
    }
}
