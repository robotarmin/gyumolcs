package com.fruitlauncher.ui

import com.fruitlauncher.tr
import android.content.pm.ShortcutInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.AppKey
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.SmoothShape
import com.fruitlauncher.glass.glass
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Full-screen layers that are part of the "scene" behind menus (see [Launcher.sceneLayer]). */
@Composable
fun SceneOverlays(l: Launcher, m: GridMetrics) {
    FolderOverlay(l, m)
    LibrarySearchOverlay(l, m)
    SpotlightOverlay(l, m)
}

/** Menus, sheets and alerts: they blur the scene below them. */
@Composable
fun Overlays(l: Launcher, m: GridMetrics) {
    ContextMenuOverlay(l, m)
    EditMenuPopover(l, m)
    SheetHost(l, m)
    AlertOverlay(l)
}

/** Full-screen transparent layer that closes an overlay when tapped. */
@Composable
fun Scrim(color: Color = Color.Transparent, onTap: () -> Unit) {
    Box(Modifier.fillMaxSize().background(color).tapOnly(onTap))
}

// ================================================================== context menu

private data class MenuRow(val label: String, val glyph: G?, val destructive: Boolean = false, val shortcut: ShortcutInfo? = null, val action: () -> Unit)

/** Context menus are drawn a little smaller than the measured iOS size (user preference). */
private const val MENU_SCALE = 0.9f

@Composable
private fun ContextMenuOverlay(l: Launcher, m: GridMetrics) {
    var shown by remember { mutableStateOf<MenuTarget?>(null) }
    val prog = remember { Animatable(0f) }
    LaunchedEffect(l.menu) {
        val t = l.menu
        if (t != null) { shown = t; prog.snapTo(0f); prog.animateTo(1f, spring(0.72f, 420f)) }
        else if (shown != null) { prog.animateTo(0f, tween(160)); shown = null }
    }
    val t = shown ?: return
    val density = LocalDensity.current
    val ink = Ios.label
    val close = { l.menu = null }

    val rows = remember(t) {
        val groups = mutableListOf<List<MenuRow>>()
        val app = t.app
        if (t.shortcuts.isNotEmpty()) groups += t.shortcuts.map { si ->
            MenuRow(si.shortLabel?.toString() ?: "", null, shortcut = si) { l.launchShortcut(si, t.bounds) }
        }
        when (t.kind) {
            MenuKind.App -> groups += listOfNotNull(
                MenuRow(tr("Edit Home Screen"), G.Pages) { l.enterEdit() },
                app?.let { MenuRow(tr("App Info"), G.Info) { l.menu = null; l.repo.appInfo(it, null) } },
                (t.item as? AppItem)?.let { MenuRow(tr("Remove App"), G.MinusCircle, destructive = true) { l.menu = null; l.askRemove(it) } },
            )
            MenuKind.Folder -> groups += listOf(
                MenuRow(tr("Rename"), G.Pencil) {
                    val f = t.item as FolderItem
                    l.menu = null
                    l.openFolder = OpenFolder(f, f.name, null, t.bounds, renaming = true)
                },
                MenuRow(tr("Edit Home Screen"), G.Pages) { l.enterEdit() },
            )
            MenuKind.Widget -> groups += listOfNotNull(
                (t.item as? WidgetItem)?.takeIf { l.canReconfigure(it) }?.let { w -> MenuRow(tr("Edit Widget"), G.Info) { l.reconfigureWidget(w) } },
                MenuRow(tr("Edit Home Screen"), G.Pages) { l.enterEdit() },
                MenuRow(tr("Remove Widget"), G.MinusCircle, destructive = true) { l.menu = null; (t.item as? WidgetItem)?.let { l.askRemove(it) } },
            )
            MenuKind.LibraryApp -> groups += listOfNotNull(
                app?.takeIf { !l.isOnHome(it.key) }?.let { MenuRow(tr("Add to Home Screen"), G.Plus) { l.menu = null; l.addToHome(it.key) } },
                app?.let { MenuRow(tr("App Info"), G.Info) { l.menu = null; l.repo.appInfo(it, null) } },
                app?.let { MenuRow(tr("Delete App"), G.Trash, destructive = true) { l.menu = null; l.askDelete(it) } },
            )
        }
        groups
    }

    // iOS 26 proportions (pt on a 375pt screen): 250 wide, 42pt rows, 52pt size row — drawn 10% smaller
    val sc = m.scale * MENU_SCALE
    val b = t.bounds
    val menuW = 250.dp * sc
    val rowH = 42.dp * sc
    val showSizes = t.widgetOptions.isNotEmpty() || t.widgetApp != null
    val sizeRowH = if (showSizes) 52.dp * sc + 6.dp * sc else 0.dp
    val allRows = rows.flatten()
    val menuH = sizeRowH + rowH * allRows.size + 18.dp * sc * allRows.count { it.label.length > 22 } +
        8.dp * sc * (rows.size - 1) + 16.dp * sc
    val screenW = m.screenW
    val screenH = m.screenH
    val bTop = with(density) { b.top.toDp() }
    val bBottom = with(density) { b.bottom.toDp() }
    val bLeft = with(density) { b.left.toDp() }
    val bRight = with(density) { b.right.toDp() }
    val below = bBottom + 18.dp + menuH < screenH - 24.dp
    val leftHalf = (bLeft + bRight) / 2 < screenW / 2
    val x = (if (leftHalf) bLeft else bRight - menuW).coerceIn(16.dp, screenW - 16.dp - menuW)
    val y = if (below) bBottom + 18.dp else (bTop - 18.dp - menuH).coerceAtLeast(m.topInset + 8.dp)
    val originX = (if (leftHalf) 0.1f else 0.9f)

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }) {
        // iOS 26 keeps the Home Screen sharp behind a context menu; only a faint dim
        Scrim(Color.Black.copy(alpha = 0.08f), close)
        // the lifted item
        Box(
            Modifier
                .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                .graphicsLayer {
                    val s = lerp(1f, if (t.item is WidgetItem) 1.04f else 1.12f, prog.value)
                    scaleX = s; scaleY = s
                    shadowElevation = 18f * prog.value
                    shape = SmoothShape(m.icon * com.fruitlauncher.glass.Squircle.ICON_RATIO)
                    clip = false
                },
        ) {
            val w = with(density) { b.width.toDp() }
            val h = with(density) { b.height.toDp() }
            when (val it = t.item) {
                // hosted Android widgets can't be drawn twice; the real one stays visible underneath
                is WidgetItem -> if (it.kind != WidgetItem.ANDROID) Box(Modifier.size(w, h)) {
                    WidgetContent(it, androidx.compose.ui.unit.DpSize(w, h), m.widgetRadius)
                }
                is FolderItem -> Box(Modifier.size(w).glass(m.folderRadius)) { FolderTileContent(it.apps, w) }
                else -> IconImage(t.app, w)
            }
            // the badge lifts and scales with the icon instead of disappearing behind it
            val badge = if (!l.settings.badges || l.editMode) 0 else when (val it = t.item) {
                is FolderItem -> it.apps.sumOf { k -> com.fruitlauncher.Badges.counts[k.pkg] ?: 0 }
                is WidgetItem -> 0
                else -> t.app?.let { a -> com.fruitlauncher.Badges.counts[a.key.pkg] } ?: 0
            }
            if (badge > 0) NotificationBadge(badge, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
        }
        Column(
            Modifier
                .offset(x, y)
                .width(menuW)
                .graphicsLayer {
                    val p = prog.value
                    val s = lerp(0.4f, 1f, p)
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(originX, if (below) 0f else 1f)
                }
                .glass(33.dp * sc, GlassKind.Thick)
                .contentBackdrop(l, SmoothShape(33.dp * sc))
                .padding(vertical = 8.dp * sc),
        ) {
            if (showSizes) {
                WidgetSizeRow(l, t, ink, sc)
                Spacer(Modifier.height(6.dp * sc))
            }
            rows.forEachIndexed { gi, group ->
                if (gi > 0) Spacer(Modifier.height(8.dp * sc))
                group.forEach { row ->
                    val col = if (row.destructive) Ios.red else ink
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = rowH)
                            .tapOnly { row.action() }
                            .padding(start = 28.dp * sc, end = 16.dp * sc, top = 6.dp * sc, bottom = 6.dp * sc),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(24.dp * sc), contentAlignment = Alignment.Center) {
                            if (row.shortcut != null) ShortcutIcon(l, row.shortcut)
                            else if (row.glyph != null) Glyph(row.glyph, col, 21.dp * sc)
                        }
                        Spacer(Modifier.width(12.dp * sc))
                        BasicText(
                            row.label, Modifier.weight(1f),
                            style = Ios.body.copy(color = col, fontSize = 17.sp * sc, lineHeight = 20.sp * sc),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * iOS 26 size picker at the top of an app's or widget's menu: the app icon, then small / medium /
 * large widget. The current form is highlighted; sizes the app has no widget for are dimmed.
 */
@Composable
private fun WidgetSizeRow(l: Launcher, t: MenuTarget, ink: Color, sc: Float) {
    val app = t.item as? AppItem
    val widget = t.item as? WidgetItem
    val selBg = Color.White.copy(alpha = 0.14f)
    @Composable
    fun Choice(g: G, selected: Boolean, enabled: Boolean, onTap: () -> Unit) {
        Box(
            Modifier
                .size(38.dp * sc)
                .then(if (selected) Modifier.background(selBg, RoundedCornerShape(11.dp * sc)) else Modifier)
                .then(if (enabled && !selected) Modifier.tapOnly(onTap) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Glyph(g, ink.copy(alpha = if (enabled || selected) 1f else 0.3f), 26.dp * sc, stroke = 1.6f) }
    }
    Row(
        Modifier.fillMaxWidth().height(52.dp * sc).padding(start = 21.dp * sc),
        horizontalArrangement = Arrangement.spacedBy(4.6.dp * sc),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Choice(G.WApp, selected = app != null, enabled = widget != null && t.widgetApp != null) {
            if (widget != null) t.widgetApp?.let { l.convertWidgetToApp(widget, it) }
        }
        val spans = listOf(2 to 2, com.fruitlauncher.data.GRID_COLS to 2, com.fruitlauncher.data.GRID_COLS to 4)
        val glyphs = listOf(G.WSmall, G.WMedium, G.WLarge)
        spans.forEachIndexed { i, span ->
            val opt = t.widgetOptions.firstOrNull { it.spanX == span.first && it.spanY == span.second }
            val selected = widget != null && widget.spanX == span.first && widget.spanY == span.second
            Choice(glyphs[i], selected, enabled = opt != null) {
                if (opt == null) return@Choice
                if (app != null) l.convertAppToWidget(app, opt) else if (widget != null) l.changeWidgetSize(widget, opt)
            }
        }
    }
}

@Composable
private fun ShortcutIcon(l: Launcher, si: ShortcutInfo) {
    val px = with(LocalDensity.current) { 22.dp.roundToPx() }
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, si.id) { value = l.repo.shortcutIcon(si, px) }
    bmp?.let { Image(it, null, Modifier.size(22.dp)) }
}

// ================================================================== folder

@Composable
private fun FolderOverlay(l: Launcher, m: GridMetrics) {
    var shown by remember { mutableStateOf<OpenFolder?>(null) }
    val prog = remember { Animatable(0f) }
    LaunchedEffect(l.openFolder) {
        val t = l.openFolder
        if (t != null) {
            val fresh = shown?.folder !== t.folder || shown == null
            shown = t
            if (fresh) { prog.snapTo(0f) }
            prog.animateTo(1f, spring(0.8f, 380f))
        } else if (shown != null) { prog.animateTo(0f, tween(200)); shown = null }
    }
    val of = shown ?: return
    if (of.folder == null) { CategoryView(l, m, of) { prog.value }; return }
    val density = LocalDensity.current
    val folder = of.folder
    val apps: List<AppKey> = folder?.apps ?: of.apps.orEmpty()
    // iOS 26: 284pt panel, home-size icons on the 87pt pitch, 105pt rows
    val sc = m.scale
    val cellW = m.colW
    val panelW = 284.dp * sc
    val pad = (panelW - cellW * 3) / 2
    val cellH = 104.7.dp * sc
    val panelH = pad * 2 + cellH * 3
    val panelTop = (m.screenH - panelH) / 2 - 10.dp
    val panelLeft = (m.screenW - panelW) / 2
    val pages = ceil(apps.size / 9f).toInt().coerceAtLeast(1)
    val pagerState = rememberPagerState { pages }
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.currentPage }.collect { l.drag.folderPage = it } }

    // geometry for the zoom-from-icon animation
    val o = of.origin
    val pw = with(density) { panelW.toPx() }
    val ph = with(density) { panelH.toPx() }
    val pcx = with(density) { (panelLeft + panelW / 2).toPx() }
    val pcy = with(density) { (panelTop + panelH / 2).toPx() }
    val startScale = (o.width / pw).coerceIn(0.05f, 1f)

    Box(Modifier.fillMaxSize()) {
        Scrim(Color.Black.copy(alpha = 0.10f * prog.value)) { l.openFolder = null }

        // title: large, left-aligned over the panel. In edit mode (or after touching and holding the
        // name) it becomes the iOS 26 rename field: a wide glass capsule with a clear button.
        val editable = folder != null && (of.renaming || l.editMode)
        if (editable) {
            val pillH = 63.dp * sc
            // cursor at the end of the name, like iOS
            var text by remember(folder) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(folder!!.name, androidx.compose.ui.text.TextRange(folder.name.length))) }
            val fr = remember { FocusRequester() }
            if (of.renaming) LaunchedEffect(Unit) { fr.requestFocus() }
            val setName = { v: androidx.compose.ui.text.input.TextFieldValue -> text = v; folder!!.name = v.text.ifBlank { tr("Folder") }; l.store.save() }
            Row(
                Modifier
                    .offset(panelLeft - 8.dp * sc, panelTop - 17.dp * sc - pillH)
                    .size(panelW + 16.dp * sc, pillH)
                    .graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }
                    .glass(pillH, GlassKind.Regular)
                    .padding(start = 31.dp * sc, end = 21.dp * sc),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    text,
                    onValueChange = { setName(it) },
                    textStyle = Ios.title1.copy(color = Color.White, fontSize = 34.sp * sc, fontWeight = FontWeight.Bold),
                    singleLine = true,
                    cursorBrush = SolidColor(Ios.blue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { l.activity.hideKeyboard() }),
                    modifier = Modifier.weight(1f).focusRequester(fr),
                )
                if (text.text.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp * sc))
                    Box(
                        Modifier
                            .size(20.dp * sc)
                            .background(Color.White.copy(alpha = 0.72f), CircleShape)
                            .tapOnly { setName(androidx.compose.ui.text.input.TextFieldValue("")) },
                        contentAlignment = Alignment.Center,
                    ) { Glyph(G.Close, Color(0xFF3A3A3C), 10.dp * sc, stroke = 3f) }
                }
            }
        } else {
            Box(
                Modifier
                    .offset(panelLeft + 18.dp * sc, panelTop - 76.dp * sc)
                    .width(panelW - 18.dp * sc)
                    .height(56.dp * sc)
                    .graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) },
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    of.title,
                    Modifier.pointerInput(folder) {
                        // touch and hold the name to rename the folder (enters edit mode, like iOS)
                        detectTapGestures(onLongPress = {
                            if (folder != null) { l.activity.haptic(); l.enterEdit(); l.openFolder = of.copy(renaming = true) }
                        })
                    },
                    style = Ios.title1.copy(color = Color.White, fontSize = 34.sp * sc, shadow = Ios.iconLabel.shadow),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // panel
        Box(
            Modifier
                .offset(panelLeft, panelTop)
                .size(panelW, panelH)
                .graphicsLayer {
                    val p = prog.value
                    val s = lerp(startScale, 1f, p)
                    scaleX = s; scaleY = lerp((o.height / ph).coerceIn(0.05f, 1f), 1f, p)
                    translationX = lerp(o.center.x - pcx, 0f, p)
                    translationY = lerp(o.center.y - pcy, 0f, p)
                }
                .onPlaced { l.drag.folderPanel = it }
                .glass(m.icon * 0.645f, GlassKind.Regular)
                // the blurred icons and widgets show through the panel too, like iOS
                .contentBackdrop(l, SmoothShape(m.icon * 0.645f), blur = 22.dp, alpha = { 0.85f }, source = BackdropSource.Home)
                .tapOnly { if (l.editMode) l.exitEdit() },
        ) {
            // while the panel is still tile-sized, it shows the folder tile's mini grid, which fades
            // into the real grid (otherwise the zoom starts and ends as an empty glass square)
            if (folder != null && prog.value < 0.6f) {
                // drawn at the tile's own size (icons already cached), stretched to the panel
                val iconPx = with(density) { m.icon.toPx() }
                Box(
                    Modifier
                        .size(m.icon)
                        .align(Alignment.TopStart)
                        .graphicsLayer {
                            alpha = (1f - prog.value * 2.5f).coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = pw / iconPx
                            scaleY = ph / iconPx
                        },
                ) { FolderTileContent(folder.apps, m.icon) }
            }
            HorizontalPager(pagerState, Modifier.fillMaxSize().graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }) { page ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    Box(
                        Modifier
                            .size(cellW * 3, cellH * 3)
                            .onPlaced {
                                if (page == pagerState.currentPage) {
                                    l.drag.folderGrid = it
                                    l.drag.folderCell = Size(with(density) { cellW.toPx() }, with(density) { cellH.toPx() })
                                }
                            },
                    ) {
                        apps.drop(page * 9).take(9).forEachIndexed { i, key ->
                            androidx.compose.runtime.key(key.flat()) {
                                FolderAppIcon(
                                    l, m, key, folder, cellW,
                                    Modifier.offset(cellW * (i % 3), cellH * (i / 3)),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (pages > 1) {
            Row(
                Modifier.offset(panelLeft, panelTop + panelH + 14.dp).width(panelW),
                horizontalArrangement = Arrangement.Center,
            ) {
                for (i in 0 until pages) {
                    Box(Modifier.padding(horizontal = 4.dp).size(7.dp).background(Color.White.copy(alpha = if (i == pagerState.currentPage) 1f else 0.4f), CircleShape))
                }
            }
        }
    }
}

/**
 * An App Library category opened from its small-icon cluster (iOS 26): no panel, just the large
 * title and every app of the category on the Home Screen grid over the blurred library.
 */
@Composable
private fun CategoryView(l: Launcher, m: GridMetrics, of: OpenFolder, prog: () -> Float) {
    val apps = of.apps.orEmpty()
    val sc = m.scale
    val left = m.hPad + (m.colW - m.icon) / 2
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = prog()
                alpha = p.coerceIn(0f, 1f)
                val s = lerp(0.92f, 1f, p)
                scaleX = s; scaleY = s
            }
            .background(Color.Black.copy(alpha = 0.25f)),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { l.openFolder = null } }
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(top = m.topInset + 24.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(
                    of.title,
                    Modifier.padding(start = left, end = left),
                    style = Ios.title1.copy(color = Color.White, fontSize = 34.sp * sc, lineHeight = 41.sp * sc, fontWeight = FontWeight.Bold),
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(24.dp * sc))
                apps.chunked(com.fruitlauncher.data.GRID_COLS).forEach { row ->
                    Row(Modifier.padding(start = m.hPad).height(m.rowH)) {
                        row.forEach { key ->
                            androidx.compose.runtime.key(key.flat()) { FolderAppIcon(l, m, key, null, m.colW, Modifier) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderAppIcon(l: Launcher, m: GridMetrics, key: AppKey, folder: FolderItem?, cellW: Dp, modifier: Modifier) {
    val app = l.app(key)
    val dragId = "f:" + key.flat()
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pressed = remember { mutableStateOf(false) }
    val hidden = l.drag.item?.id == dragId
    val badge = if (l.settings.badges) com.fruitlauncher.Badges.counts[key.pkg] ?: 0 else 0
    Column(modifier.width(cellW), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp * m.scale))
        Box(Modifier.jiggle(LocalJiggle.current, dragId, hidden)) {
            IconImage(
                app, m.icon,
                Modifier
                    .registerItem(dragId)
                    .onPlaced { coords.value = it }
                    .itemGestures(
                        editMode = { l.editMode },
                        onTap = { if (!l.editMode && app != null) l.launch(app, coords.value.windowRect()) },
                        onLongPress = {
                            val r = coords.value.windowRect() ?: return@itemGestures
                            l.showMenu(MenuTarget(MenuKind.LibraryApp, r, null, app, iconSize = m.icon))
                        },
                        onDragStart = { local ->
                            val c = coords.value ?: return@itemGestures
                            val r = c.boundsInWindow()
                            if (folder != null) {
                                l.drag.start(AppItem(dragId, key), c.localToWindow(local), r.topLeft, Size(r.width, r.height), fromFolder = folder)
                            } else {
                                l.drag.start(AppItem(com.fruitlauncher.data.newId(), key), c.localToWindow(local), r.topLeft, Size(r.width, r.height), external = true)
                            }
                        },
                        pressed = pressed,
                    ),
                pressed = pressed.value,
            )
            if (badge > 0 && !l.editMode) NotificationBadge(badge, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
            if (l.editMode && folder != null && !hidden) MinusBadge({ l.askRemoveFromFolder(folder, key) }, Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp))
        }
        Spacer(Modifier.height(5.dp))
        IconLabel(app?.label ?: "", cellW - 4.dp, Modifier.graphicsLayer { alpha = if (hidden) 0f else 1f })
    }
}

// ================================================================== edit menu

@Composable
private fun EditMenuPopover(l: Launcher, m: GridMetrics) {
    AnimatedVisibility(
        l.editMenuOpen,
        enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.6f, transformOrigin = TransformOrigin(0f, 0f)),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.6f, transformOrigin = TransformOrigin(0f, 0f)),
    ) {
        val ink = Ios.label
        val sc = m.scale * MENU_SCALE
        Box(Modifier.fillMaxSize()) {
            Scrim { l.editMenuOpen = false }
            Column(
                Modifier
                    .padding(start = 25.dp * m.scale, top = m.topInset + 4.dp + 30.dp * m.scale + 8.dp)
                    .width(250.dp * sc)
                    .glass(33.5.dp * sc, GlassKind.Thick)
                    .contentBackdrop(l, SmoothShape(33.5.dp * sc))
                    .padding(vertical = 8.dp * sc),
            ) {
                val rows = listOf(
                    Triple(tr("Add Widget"), G.Widget) { l.sheet = Sheet.AddWidget },
                    Triple(tr("Customize"), G.Brush) { l.sheet = Sheet.Customize },
                    Triple(tr("Edit Wallpaper"), G.Photo) { l.openWallpaperEditor() },
                    Triple(tr("Edit Pages"), G.Pages) { l.sheet = Sheet.EditPages },
                    Triple(tr("Launcher Settings"), G.Gear) { l.sheet = Sheet.Settings },
                )
                rows.forEach { (label, g, act) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp * sc).tapOnly { l.editMenuOpen = false; act() }
                            .padding(horizontal = 20.dp * sc, vertical = 5.dp * sc),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(24.dp * sc), contentAlignment = Alignment.Center) { Glyph(g, ink, 21.dp * sc) }
                        Spacer(Modifier.width(14.dp * sc))
                        BasicText(label, style = Ios.body.copy(color = ink, fontSize = 17.sp * sc, lineHeight = 20.sp * sc))
                    }
                }
            }
        }
    }
}

// ================================================================== alert

@Composable
private fun AlertOverlay(l: Launcher) {
    var shown by remember { mutableStateOf<AlertSpec?>(null) }
    val prog = remember { Animatable(0f) }
    LaunchedEffect(l.alert) {
        val a = l.alert
        if (a != null) { shown = a; prog.snapTo(0f); prog.animateTo(1f, spring(0.7f, 500f)) }
        else if (shown != null) { prog.animateTo(0f, tween(140)); shown = null }
    }
    val a = shown ?: return
    val sc = l.metrics?.scale ?: 1f
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
        Scrim(Color.Black.copy(alpha = 0.25f)) { }
        Column(
            Modifier
                .width(327.dp * sc)
                .graphicsLayer { val s = lerp(1.15f, 1f, prog.value); scaleX = s; scaleY = s }
                .glass(36.dp * sc, GlassKind.Thick)
                .contentBackdrop(l, SmoothShape(36.dp * sc))
                .padding(start = 19.dp * sc, end = 19.dp * sc, top = 22.dp * sc, bottom = 19.dp * sc),
        ) {
            Column(Modifier.padding(horizontal = 14.dp * sc)) {
                BasicText(a.title, style = Ios.headline.copy(color = Ios.label, fontSize = 17.sp * sc, lineHeight = 22.sp * sc))
                if (a.message != null) {
                    Spacer(Modifier.height(4.dp * sc))
                    BasicText(
                        a.message,
                        style = Ios.body.copy(color = Ios.label.copy(alpha = 0.5f), fontSize = 15.sp * sc, lineHeight = 21.sp * sc),
                    )
                }
            }
            Spacer(Modifier.height(22.dp * sc))
            a.buttons.forEachIndexed { i, btn ->
                if (i > 0) Spacer(Modifier.height(9.5.dp * sc))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(47.dp * sc)
                        .background(Color.White.copy(alpha = 0.13f), CircleShape)
                        .tapOnly { l.alert = null; btn.action() },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        btn.label,
                        style = Ios.body.copy(
                            color = if (btn.destructive) Color(0xFFFF6B66) else Ios.label,
                            fontSize = 17.sp * sc,
                            fontWeight = if (btn.bold) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Suppress("unused")
private fun AppInfo.short() = label
