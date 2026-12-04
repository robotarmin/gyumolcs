package com.fruitlauncher.ui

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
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
import com.fruitlauncher.glass.glass
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun Overlays(l: Launcher, m: GridMetrics) {
    FolderOverlay(l, m)
    LibrarySearchOverlay(l, m)
    SpotlightOverlay(l, m)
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
    val dark = LocalDark.current
    val ink = Ios.label(dark)
    val close = { l.menu = null }

    val rows = remember(t) {
        val groups = mutableListOf<List<MenuRow>>()
        val app = t.app
        if (t.shortcuts.isNotEmpty()) groups += t.shortcuts.map { si ->
            MenuRow(si.shortLabel?.toString() ?: "", null, shortcut = si) { l.launchShortcut(si, t.bounds) }
        }
        when (t.kind) {
            MenuKind.App -> groups += listOfNotNull(
                MenuRow("Edit Home Screen", G.Grid) { l.enterEdit() },
                app?.let { MenuRow("App Info", G.Info) { l.menu = null; l.repo.appInfo(it, null) } },
                (t.item as? AppItem)?.let { MenuRow("Remove App", G.Minus, destructive = true) { l.menu = null; l.askRemove(it) } },
            )
            MenuKind.Folder -> groups += listOf(
                MenuRow("Rename", G.Pencil) {
                    val f = t.item as FolderItem
                    l.menu = null
                    l.openFolder = OpenFolder(f, f.name, null, t.bounds, renaming = true)
                },
                MenuRow("Edit Home Screen", G.Grid) { l.enterEdit() },
            )
            MenuKind.Widget -> groups += listOf(
                MenuRow("Edit Home Screen", G.Grid) { l.enterEdit() },
                MenuRow("Remove Widget", G.Minus, destructive = true) { l.menu = null; (t.item as? WidgetItem)?.let { l.askRemove(it) } },
            )
            MenuKind.LibraryApp -> groups += listOfNotNull(
                app?.takeIf { !l.isOnHome(it.key) }?.let { MenuRow("Add to Home Screen", G.Plus) { l.menu = null; l.addToHome(it.key) } },
                app?.let { MenuRow("App Info", G.Info) { l.menu = null; l.repo.appInfo(it, null) } },
                app?.let { MenuRow("Delete App", G.Trash, destructive = true) { l.menu = null; l.askDelete(it) } },
            )
        }
        groups
    }

    val b = t.bounds
    val menuW = 250.dp
    val rowH = 46.dp
    val nRows = rows.sumOf { it.size }
    val menuH = rowH * nRows + 8.dp * (rows.size - 1)
    val screenW = m.screenW
    val screenH = m.screenH
    val bTop = with(density) { b.top.toDp() }
    val bBottom = with(density) { b.bottom.toDp() }
    val bLeft = with(density) { b.left.toDp() }
    val bRight = with(density) { b.right.toDp() }
    val below = bBottom + 14.dp + menuH < screenH - 24.dp
    val leftHalf = (bLeft + bRight) / 2 < screenW / 2
    val x = (if (leftHalf) bLeft else bRight - menuW).coerceIn(16.dp, screenW - 16.dp - menuW)
    val y = if (below) bBottom + 14.dp else bTop - 14.dp - menuH
    val originX = (if (leftHalf) 0.1f else 0.9f)

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }) {
        Scrim(Color.Black.copy(alpha = 0.12f), close)
        // the lifted item, kept sharp above the blur
        Box(
            Modifier
                .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                .graphicsLayer { val s = lerp(1f, 1.05f, prog.value); scaleX = s; scaleY = s },
        ) {
            val w = with(density) { b.width.toDp() }
            val h = with(density) { b.height.toDp() }
            when (val it = t.item) {
                is WidgetItem -> Box(Modifier.size(w, h)) {
                    if (it.kind == WidgetItem.ANDROID) Box(Modifier.size(w, h).glass(m.icon * 0.37f))
                    else WidgetContent(it, androidx.compose.ui.unit.DpSize(w, h), m.icon * 0.37f)
                }
                is FolderItem -> Box(Modifier.size(w).glass(m.folderRadius)) { FolderTileContent(it.apps, w) }
                else -> IconImage(t.app, w)
            }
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
                .glass(22.dp, GlassKind.Thick),
        ) {
            rows.forEachIndexed { gi, group ->
                if (gi > 0) Box(Modifier.fillMaxWidth().height(8.dp).background(if (dark) Color(0x33000000) else Color(0x14000000)))
                group.forEachIndexed { ri, row ->
                    if (ri > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Ios.separator(dark)))
                    val col = if (row.destructive) Ios.red else ink
                    Row(
                        Modifier.fillMaxWidth().height(rowH).tapOnly { row.action() }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(row.label, Modifier.weight(1f), style = Ios.body.copy(color = col), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (row.shortcut != null) ShortcutIcon(l, row.shortcut)
                        else if (row.glyph != null) Glyph(row.glyph, col, 19.dp)
                    }
                }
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
    val density = LocalDensity.current
    val folder = of.folder
    val apps: List<AppKey> = folder?.apps ?: of.apps.orEmpty()
    val panelW = (m.screenW - 64.dp).coerceAtMost(360.dp)
    val pad = 18.dp
    val cellW = (panelW - pad * 2) / 3
    val cellH = m.icon + 30.dp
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

        // title
        Box(
            Modifier
                .offset(panelLeft, panelTop - 64.dp)
                .width(panelW)
                .height(48.dp)
                .graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) },
            contentAlignment = Alignment.Center,
        ) {
            val editable = folder != null && (of.renaming || l.editMode)
            if (editable) {
                var text by remember(folder) { mutableStateOf(folder!!.name) }
                val fr = remember { FocusRequester() }
                if (of.renaming) LaunchedEffect(Unit) { fr.requestFocus() }
                Box(Modifier.glass(14.dp, GlassKind.Regular).padding(horizontal = 14.dp, vertical = 4.dp)) {
                    BasicTextField(
                        text,
                        onValueChange = { text = it; folder!!.name = it.ifBlank { "Folder" }; l.store.save() },
                        textStyle = Ios.title1.copy(color = Color.White, textAlign = TextAlign.Center),
                        singleLine = true,
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { l.activity.hideKeyboard() }),
                        modifier = Modifier.focusRequester(fr),
                    )
                }
            } else {
                BasicText(of.title, style = Ios.title1.copy(color = Color.White, shadow = Ios.iconLabel.shadow), maxLines = 1)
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
                .glass(m.icon * 0.62f, GlassKind.Regular)
                .tapOnly { if (l.editMode) l.exitEdit() },
        ) {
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

@Composable
private fun FolderAppIcon(l: Launcher, m: GridMetrics, key: AppKey, folder: FolderItem?, cellW: Dp, modifier: Modifier) {
    val app = l.app(key)
    val dragId = "f:" + key.flat()
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pressed = remember { mutableStateOf(false) }
    val hidden = l.drag.item?.id == dragId
    val badge = if (l.settings.badges) com.fruitlauncher.Badges.counts[key.pkg] ?: 0 else 0
    Column(modifier.width(cellW), horizontalAlignment = Alignment.CenterHorizontally) {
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
        val dark = LocalDark.current
        val ink = Ios.label(dark)
        Box(Modifier.fillMaxSize()) {
            Scrim { l.editMenuOpen = false }
            Column(
                Modifier
                    .padding(start = 16.dp, top = m.topInset + 44.dp)
                    .width(230.dp)
                    .glass(22.dp, GlassKind.Thick),
            ) {
                val rows = listOf(
                    Triple("Add Widget", G.Widget) { l.sheet = Sheet.AddWidget },
                    Triple("Customize", G.Brush) { l.sheet = Sheet.Customize },
                    Triple("Edit Wallpaper", G.Photo) { l.sheet = Sheet.Wallpaper },
                    Triple("Edit Pages", G.Pages) { l.sheet = Sheet.EditPages },
                    Triple("Launcher Settings", G.Gear) { l.sheet = Sheet.Settings },
                )
                rows.forEachIndexed { i, (label, g, act) ->
                    if (i > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Ios.separator(dark)))
                    Row(
                        Modifier.fillMaxWidth().height(46.dp).tapOnly { l.editMenuOpen = false; act() }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(label, Modifier.weight(1f), style = Ios.body.copy(color = ink))
                        Glyph(g, ink, 19.dp)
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
    val dark = LocalDark.current
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = prog.value.coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
        Scrim(Color.Black.copy(alpha = 0.25f)) { }
        Column(
            Modifier
                .width(290.dp)
                .graphicsLayer { val s = lerp(1.15f, 1f, prog.value); scaleX = s; scaleY = s }
                .glass(30.dp, GlassKind.Thick)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(a.title, style = Ios.headline.copy(color = Ios.label(dark), textAlign = TextAlign.Center, fontSize = 17.sp))
            if (a.message != null) {
                Spacer(Modifier.height(6.dp))
                BasicText(a.message, style = Ios.footnote.copy(color = Ios.label(dark).copy(alpha = 0.8f), textAlign = TextAlign.Center))
            }
            Spacer(Modifier.height(18.dp))
            a.buttons.forEachIndexed { i, btn ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                val bg = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(if (btn.bold && !btn.destructive) Ios.blue.copy(alpha = 0.9f) else bg, CircleShape)
                        .tapOnly { l.alert = null; btn.action() },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        btn.label,
                        style = Ios.body.copy(
                            color = when {
                                btn.destructive -> Ios.red
                                btn.bold -> Color.White
                                else -> Ios.label(dark)
                            },
                            fontWeight = if (btn.bold) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                }
            }
        }
    }
}

@Suppress("unused")
private fun AppInfo.short() = label
