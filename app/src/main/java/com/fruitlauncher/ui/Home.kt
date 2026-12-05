package com.fruitlauncher.ui

import com.fruitlauncher.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.GRID_ROWS
import com.fruitlauncher.data.PageModel
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.data.flowLayout
import com.fruitlauncher.data.span
import com.fruitlauncher.glass.Capsule
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.LocalGlass
import com.fruitlauncher.glass.glass
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun LauncherRoot(l: Launcher) {
    val iconStyle = com.fruitlauncher.data.IconFactory.Style(
        l.settings.iconStyle,
        android.graphics.Color.HSVToColor(floatArrayOf(l.settings.tintHue, l.settings.tintSat, 1f)),
    )
    // read in composition (not inside SideEffect) so changes are tracked and pushed to the glass
    val glassTint = l.settings.glassTint
    val reduce = l.settings.reduceTransparency
    SideEffect {
        l.repo.setStyle(iconStyle)
        l.glass.tintLevel = glassTint
        l.glass.reduceTransparency = reduce
    }
    CompositionLocalProvider(LocalLauncher provides l, LocalGlass provides l.glass) {
        // a language switch rebuilds the UI so remembered strings are re-read
        androidx.compose.runtime.key(com.fruitlauncher.I18n.lang) {
        BoxWithConstraints(Modifier.fillMaxSize().rootDragTracking(l)) {
            val m = rememberMetrics(l, maxWidth, maxHeight)
            SideEffect { l.metrics = m }

            WallpaperGate(l) { return@BoxWithConstraints }
            val pageCount = l.todayOffset + l.visiblePages.size + 1
            val pager = rememberPagerState(initialPage = l.todayOffset) { pageCount }
            val uiScope = rememberCoroutineScope()
            SideEffect { l.pager = pager; l.uiScope = uiScope }

            val blur = animateFloatAsState(if (l.blurHome) 1f else 0f, tween(260), label = "blur")
            // an App Library category hides the library under a heavier blur (iOS 26)
            val deepBlur = animateFloatAsState(if (l.openFolder?.let { it.folder == null } == true) 1f else 0f, tween(260), label = "deep")
            LaunchedEffect(pager) {
                snapshotFlow {
                    val homeBlur = if (l.wallDraft?.blur ?: l.settings.blurHomeWallpaper) 1f else 0f
                    maxOf(blur.value, homeBlur, offHome(l, pager, l.todayOffset + l.visiblePages.size + 1))
                }
                    .collect { l.glass.backdropBlur = it }
            }
            val jiggle = if (l.editMode) {
                val t = rememberInfiniteTransition(label = "jiggle")
                t.animateFloat(0f, 1f, infiniteRepeatable(tween(260, easing = LinearEasing), RepeatMode.Restart), label = "j")
            } else null

            BackHandler(enabled = l.overlayActive || l.editMode) { l.onBack() }

            val density = LocalDensity.current
            // Wallpaper chooser: the Home Screen shrinks into a phone frame over black (iOS 26)
            val wpEdit = animateFloatAsState(if (l.sheet == Sheet.Wallpaper) 1f else 0f, spring(0.9f, 320f), label = "wpEdit")
            LaunchedEffect(Unit) {
                snapshotFlow { wpEdit.value }.collect { l.glass.previewScale = 1f - (1f - PREVIEW_SCALE) * it }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { wpEdit.value < 0.001f && l.wallDraft == null && !l.wallApplying }
                    .collect { if (it) l.wallOverride = null }
            }
            if (wpEdit.value > 0.001f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = wpEdit.value.coerceIn(0f, 1f) }.background(Color.Black))
            val frameR = with(density) { 54.dp.toPx() }
            // the scene: everything below menus, recorded so their glass can blur it
            Box(Modifier.fillMaxSize().recordScene(l)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val e = wpEdit.value
                        val s = 1f - (1f - PREVIEW_SCALE) * e
                        scaleX = s; scaleY = s
                        if (e > 0.001f) {
                            clip = true
                            shape = RoundedCornerShape(frameR * e.coerceIn(0f, 1f))
                        } else clip = false
                    }
                    .drawWithContent {
                        drawContent()
                        val e = wpEdit.value.coerceIn(0f, 1f)
                        if (e > 0.001f) {
                            val sw = 2.5.dp.toPx() / PREVIEW_SCALE
                            drawRoundRect(
                                Color(0xFF8E8E93).copy(alpha = 0.75f * e),
                                topLeft = Offset(sw / 2, sw / 2),
                                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(frameR * e),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(sw),
                            )
                        }
                    },
            ) {
                WallpaperLayer(l, pager, blur)

                CompositionLocalProvider(LocalJiggle provides jiggle) {
                    val pagesHide by animateFloatAsState(if (l.sheet == Sheet.EditPages) 0f else 1f, tween(220), label = "pagesHide")
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = pagesHide
                                val b = blur.value
                                if (b > 0.01f) {
                                    val r = with(density) { (22.dp + 26.dp * deepBlur.value).toPx() } * b
                                    renderEffect = BlurEffect(r, r, TileMode.Decal)
                                    val s = 1f - 0.05f * b
                                    scaleX = s; scaleY = s
                                } else {
                                    renderEffect = null
                                    scaleX = 1f; scaleY = 1f
                                }
                            }
                            .recordHomeLayer(l),
                    ) {
                        HomePager(l, m, pager, pageCount)
                        BottomBar(l, m, pager, pageCount)
                        EditTopBar(l, m)
                    }
                }
            }

            // folders and categories show their icons jiggling in edit mode too
            CompositionLocalProvider(LocalJiggle provides jiggle) { SceneOverlays(l, m) }
            }
            CompositionLocalProvider(LocalJiggle provides jiggle) { Overlays(l, m) }
            DragLayer(l, m)
        }
        }
    }
}

@Composable
private fun rememberMetrics(l: Launcher, w: Dp, h: Dp): GridMetrics {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val large = l.settings.largeIcons
    val edit = l.editMode
    val cols = l.settings.gridCols.coerceIn(com.fruitlauncher.data.MIN_COLS, com.fruitlauncher.data.MAX_COLS)
    val rows = l.settings.gridRows.coerceIn(com.fruitlauncher.data.MIN_ROWS, com.fruitlauncher.data.MAX_ROWS)
    return remember(w, h, top, nav, large, edit, cols, rows) {
        // The layout is the iPhone's (375pt wide) scaled to the screen width. When that is too tall
        // for the screen (short 16:9 phones, tablets, foldables), shrink it until six rows of icons
        // with labels fit, and centre it with equal side margins.
        var s = w.value / 375f
        var m = homeMetrics(w, h, top, nav, large, edit, s, cols, rows)
        repeat(60) {
            if (m.fits) return@remember m.metrics
            val next = homeMetrics(w, h, top, nav, large, edit, s * 0.98f, cols, rows)
            // labels keep their text size, so below some scale shrinking stops helping
            if (!next.canFit) return@remember m.metrics
            s *= 0.98f
            m = next
        }
        m.metrics
    }
}

private class Fit(val metrics: GridMetrics, val fits: Boolean, val canFit: Boolean)

private fun homeMetrics(w: Dp, h: Dp, top: Dp, nav: Dp, large: Boolean, edit: Boolean, s: Float, cols: Int, rows: Int): Fit {
    val side = ((w - 375.dp * s) / 2).coerceAtLeast(0.dp)
    // the iPhone's 4 columns span 349pt; more columns share that width (icons shrink with them)
    val colW = 349.2.dp * s / cols
    var base = minOf(63.dp * s, colW * 0.7216f)
    val hPad = side + (375.dp * s - colW * cols) / 2
    val dockMargin = 11.4.dp * s
    val dockH = 91.dp * s
    // gesture navigation: the dock floats 11.4pt above the bottom edge like iOS (the handle overlaps it)
    val dockBottom = if (nav > 32.dp) nav + dockMargin else dockMargin
    val pillCenter = dockBottom + dockH + 14.6.dp * s + 15.dp * s
    val labelBlock = if (!large) 20.dp else 0.dp
    // first icon row at ~71pt from the top on iOS, never under the status bar
    val firstIcon = max((68.dp * s).value, (top + 14.dp).value).dp
    // grid bottom = firstIcon + 5.5·rowH + (icon + label)/2 must clear the search pill
    val limit = h - pillCenter - 15.dp * s - 18.dp * s
    // six rows span the iPhone's height; other counts share the same height
    val span = rows - 0.5f
    val rowH = minOf(95.4.dp * s * 5.5f / span, (limit - firstIcon - (base + labelBlock) / 2) / span)
    // rows may tighten (iPhone SE style), but an icon must not touch the label above it
    val need = base + labelBlock + 4.dp * s
    val fits = rowH >= need
    val canFit = 95.4.dp * s * 5.5f / span >= need
    // many rows: the icons shrink to fit their row (rather than the whole layout narrowing)
    if (!canFit) base = maxOf(24.dp, rowH - labelBlock - 4.dp * s)
    val icon = if (large) base * 1.1f else base
    val iconTop = ((rowH - base - labelBlock) / 2).coerceAtLeast(0.dp)
    var gridTop = firstIcon - iconTop
    // edit mode: make room for the brush / checkmark pills above the first row's minus badges
    if (edit) gridTop += max(0f, (top + 4.dp + 30.dp * s + 8.dp - (gridTop + iconTop - 10.dp)).value).dp
    val gridH = rowH * rows
    return Fit(
        GridMetrics(
            screenW = w, screenH = h, hPad = hPad, colW = colW, rowH = rowH, icon = icon,
            gridTop = gridTop, gridH = gridH, dockH = dockH, dockMargin = dockMargin, dockBottom = dockBottom,
            pillCenterFromBottom = pillCenter, showLabels = !large, topInset = top, scale = s, side = side,
            cols = cols, rows = rows,
        ),
        fits, canFit,
    )
}

/** 0 on home pages, 1 on Today view / App Library (used for blur and dock fade). */
fun offHome(l: Launcher, p: PagerState, count: Int): Float {
    val pos = p.currentPage + p.currentPageOffsetFraction
    var f = 0f
    if (l.todayOffset == 1) f = (1f - pos).coerceIn(0f, 1f)
    f = max(f, (pos - (count - 2)).coerceIn(0f, 1f))
    return f
}

/** Size of the Home Screen preview inside the wallpaper chooser (iOS 26). */
const val PREVIEW_SCALE = 0.695f

/**
 * The system draws the real wallpaper behind the (transparent) window, so lock screen, recents
 * and app transitions all match. This layer only adds the frosted copy (App Library, Today,
 * overlays, the Blur option), the dim, and the chooser preview.
 */
@Composable
private fun WallpaperLayer(l: Launcher, pager: PagerState, blur: State<Float>) {
    val wp = l.glass.wallpaper
    val override = l.wallOverride
    val draft = l.wallDraft
    val dim = l.settings.dimWallpaper
    val homeBlur = draft?.blur ?: l.settings.blurHomeWallpaper
    val count = l.todayOffset + l.visiblePages.size + 1
    Canvas(Modifier.fillMaxSize()) {
        val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val shown = override ?: wp
        if (override != null) drawImage(override.sharp, dstSize = dst)
        else if (draft != null) drawRect(Color(0xFF1C1C1E))
        val f = if (homeBlur) 1f else max(offHome(l, pager, count), blur.value)
        if (f > 0.005f && shown != null) {
            drawImage(shown.blurred, dstSize = dst, alpha = f, filterQuality = FilterQuality.Medium)
            drawRect(Color.Black.copy(alpha = 0.10f * f))
        }
        if (dim) drawRect(Color.Black.copy(alpha = 0.2f))
    }
}

@Composable
private fun HomePager(l: Launcher, m: GridMetrics, pager: PagerState, count: Int) {
    val density = LocalDensity.current
    var dragAcc by remember { mutableStateOf(0f) }
    HorizontalPager(
        state = pager,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragAcc = 0f },
                    onVerticalDrag = { _, dy -> dragAcc += dy },
                    onDragEnd = {
                        val onHome = l.pageAt(pager.currentPage) != null
                        if (onHome && !l.editMode && dragAcc > with(density) { 50.dp.toPx() }) {
                            if (l.settings.swipeDownNotifications) l.activity.expandNotifications() else l.spotlightOpen = true
                        }
                    },
                )
            },
        beyondViewportPageCount = 1,
        key = { idx ->
            when {
                l.todayOffset == 1 && idx == 0 -> "today"
                idx == count - 1 -> "library"
                else -> l.pageAt(idx)?.id ?: "p$idx"
            }
        },
    ) { idx ->
        when {
            l.todayOffset == 1 && idx == 0 -> TodayPage(l, m)
            idx == count - 1 -> AppLibraryPage(l, m)
            else -> l.pageAt(idx)?.let { HomePage(l, it, m) }
        }
    }
}

@Composable
private fun HomePage(l: Launcher, page: PageModel, m: GridMetrics) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (l.editMode) l.exitEdit() },
                    onLongPress = { if (!l.editMode) { l.activity.haptic(); l.enterEdit() } },
                )
            },
    ) {
        val top by animateDpAsState(m.gridTop, spring(0.85f, 420f), label = "gridTop")
        PageGrid(l, page, m, Modifier.padding(top = top))
    }
}

@Composable
fun PageGrid(l: Launcher, page: PageModel, m: GridMetrics, modifier: Modifier = Modifier, register: Boolean = true) {
    val density = LocalDensity.current
    val isToday = page === l.store.today
    // home pages: each item sits in its own cell; the Today view flows its widgets in order
    val placement = if (isToday) flowLayout(page.items, rows = page.rows) else page.items.map { page.pos[it.id] }
    val rowsShown = if (!isToday) m.rows else {
        val used = page.items.indices.maxOfOrNull { i -> placement[i]?.let { it.y + page.items[i].span().second } ?: 0 } ?: 0
        (used + if (l.editMode) 2 else 0).coerceAtLeast(2)
    }
    if (register) {
        DisposableEffect(page.id) { onDispose { l.drag.pageGrids.remove(page.id) } }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(m.rowH * rowsShown)
            .then(if (register) Modifier.onPlaced { l.drag.pageGrids[page.id] = it } else Modifier),
    ) {
        page.items.forEachIndexed { i, item ->
            val cell = placement.getOrNull(i) ?: return@forEachIndexed
            key(item.id) {
                val o = m.cellOffset(cell)
                val extra = if (item is WidgetItem) m.widgetInset() else null
                val tx = with(density) { (o.x + (extra?.x ?: 0.dp)).toPx() }
                val ty = with(density) { (o.y + (extra?.y ?: 0.dp)).toPx() }
                val ax by animateFloatAsState(tx, spring(0.85f, 420f), label = "x")
                val ay by animateFloatAsState(ty, spring(0.85f, 420f), label = "y")
                val mod = Modifier.offset { IntOffset(ax.roundToInt(), ay.roundToInt()) }
                when (item) {
                    is WidgetItem -> WidgetCell(item, m, mod)
                    is AppItem, is FolderItem -> ItemCell(item, m, inDock = false, modifier = mod.width(m.colW))
                }
            }
        }
    }
}

@Composable
private fun BottomBar(l: Launcher, m: GridMetrics, pager: PagerState, count: Int) {
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val f = offHome(l, pager, count)
                alpha = 1f - f
                translationY = f * with(density) { 40.dp.toPx() }
            },
    ) {
        PillOrDots(
            l, pager,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = m.pillCenterFromBottom - m.pillH / 2),
        )
        Dock(
            l, m,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = m.side + m.dockMargin, end = m.side + m.dockMargin, bottom = m.dockBottom),
        )
    }
}

@Composable
private fun PillOrDots(l: Launcher, pager: PagerState, modifier: Modifier) {
    val m = l.metrics
    var lingering by remember { mutableStateOf(false) }
    val scrolling = pager.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (scrolling) lingering = true else { delay(900); lingering = false }
    }
    val dots = l.editMode || lingering || scrolling || !l.settings.showSearchButton
    val wp = l.glass.wallpaper
    val ink = Color.White
    val glassBg = l.settings.showSearchButton || l.editMode
    val sc = m?.scale ?: 1f
    Box(
        modifier
            .height(m?.pillH ?: 30.dp)
            .then(if (glassBg) Modifier.glass(Capsule) else Modifier)
            .animateContentSize(spring(0.8f, 600f))
            .tapOnly {
                if (dots) { if (l.editMode) l.sheet = Sheet.EditPages } else l.spotlightOpen = true
            }
            .padding(horizontal = 14.dp * sc),
        contentAlignment = Alignment.Center,
    ) {
        if (dots) {
            val n = l.visiblePages.size
            val pos = pager.currentPage + pager.currentPageOffsetFraction - l.todayOffset
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until n) {
                    val a = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f)
                    Box(Modifier.size(7.dp).background(ink.copy(alpha = 0.35f + 0.65f * a), CircleShape))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Search, ink, 14.dp * sc, stroke = 2.4f)
                Spacer(Modifier.width(5.dp * sc))
                BasicText(tr("Search"), style = Ios.callout.copy(color = ink, fontSize = 14.5.sp * sc, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun Dock(l: Launcher, m: GridMetrics, modifier: Modifier) {
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(m.dockH)
            .onPlaced { l.drag.dockCoords = it }
            .glass(m.dockRadius),
    ) {
        val items = l.store.dock
        val n = items.size.coerceAtLeast(1)
        // dock icons sit on the grid's column pitch, centred (a full dock lines up with the columns)
        val start = (maxWidth - m.colW * (n - 1) - m.icon) / 2
        items.forEachIndexed { i, item ->
            key(item.id) {
                val tx = with(density) { (start + m.colW * i).toPx() }
                val ax by animateFloatAsState(tx, spring(0.85f, 420f), label = "dx")
                val y = (m.dockH - m.icon) / 2
                ItemCell(item, m, inDock = true, modifier = Modifier.offset { IntOffset(ax.roundToInt(), with(density) { y.roundToPx() }) })
            }
        }
    }
}

@Composable
private fun EditTopBar(l: Launcher, m: GridMetrics) {
    AnimatedVisibility(l.editMode, enter = fadeIn(), exit = fadeOut()) {
        // iOS 26: 63×30pt capsules, 25pt in from the screen edges
        Box(Modifier.fillMaxWidth().padding(top = m.topInset + 4.dp, start = m.side + 25.dp * m.scale, end = m.side + 25.dp * m.scale)) {
            GlassIconPill(G.Brush, Modifier.align(Alignment.CenterStart), m.scale) { l.editMenuOpen = true }
            GlassIconPill(G.Check, Modifier.align(Alignment.CenterEnd), m.scale) { l.exitEdit() }
        }
    }
}

/** iOS 26 edit-mode button: a short glass capsule holding a glyph (brush / checkmark). */
@Composable
fun GlassIconPill(g: G, modifier: Modifier = Modifier, sc: Float = 1f, onClick: () -> Unit) {
    val ink = Color.White
    Box(
        modifier.size(63.dp * sc, 30.dp * sc).glass(Capsule).tapOnly(onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(g, ink, 19.dp * sc, stroke = if (g == G.Check) 3f else 2.6f) }
}

@Composable
fun GlassPillButton(text: String, modifier: Modifier = Modifier, bold: Boolean = false, kind: GlassKind = GlassKind.Regular, onClick: () -> Unit) {
    val ink = Color.White
    Box(
        modifier
            .height(34.dp)
            .glass(Capsule, kind)
            .tapOnly(onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = Ios.callout.copy(
                color = ink,
                fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium,
            ),
        )
    }
}

/** Pointer tracking for drags at the root, in window coordinates. */
private fun Modifier.rootDragTracking(l: Launcher): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val d = l.drag
            if (d.active && !d.releasing) {
                val c = ev.changes.firstOrNull() ?: continue
                if (c.pressed) d.move(c.position) else d.end()
                ev.changes.forEach { it.consume() }
            }
        }
    }
}

@Composable
private fun DragLayer(l: Launcher, m: GridMetrics) {
    val d = l.drag
    val item = d.item ?: return
    val progress = remember(item.id) { Animatable(0f) }
    var start by remember(item.id) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(d.releasing) {
        if (d.releasing) {
            start = d.pos - d.grab
            progress.snapTo(0f)
            progress.animateTo(1f, spring(0.82f, 520f))
            d.finish()
        }
    }
    val density = LocalDensity.current
    Box(
        Modifier
            .offset {
                val p = if (d.releasing) {
                    val t = d.releaseTarget ?: start
                    Offset(lerp(start.x, t.x, progress.value), lerp(start.y, t.y, progress.value))
                } else d.pos - d.grab
                IntOffset(p.x.roundToInt(), p.y.roundToInt())
            }
            .graphicsLayer {
                val s = if (d.releasing) lerp(1.1f, 1f, progress.value) else 1.1f
                scaleX = s; scaleY = s
                alpha = if (d.releasing && d.releaseTarget != null && d.folderTarget == null) 1f else 1f
            },
    ) {
        when (item) {
            is AppItem -> IconImage(l.app(item.key), m.icon)
            is FolderItem -> Box(Modifier.size(m.icon).glass(m.folderRadius)) { FolderTileContent(item.apps, m.icon) }
            is WidgetItem -> CompositionLocalProvider(LocalThumbnail provides true) {
                WidgetContent(item, m.widgetSize(item.spanX, item.spanY), m.widgetRadius)
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = density
}

/** Until the layout is loaded only the wallpaper is shown, so the pager starts on page 1. */
@Composable
private inline fun WallpaperGate(l: Launcher, onNotReady: () -> Unit) {
    if (l.store.pages.isEmpty()) {
        onNotReady()
    }
}
