package com.fruitlauncher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.data.newId
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.glass.Capsule
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.glass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class LibGroup(val title: String, val apps: List<AppInfo>)

fun libraryGroups(l: Launcher): List<LibGroup> {
    val apps = l.repo.apps
    if (apps.isEmpty()) return emptyList()
    val s = l.settings
    val groups = mutableListOf<LibGroup>()
    val suggested = apps.filter { s.score(it.key) > 0 }.sortedByDescending { s.score(it.key) }.take(8)
    groups += LibGroup("Suggestions", suggested.ifEmpty { apps.take(4) })
    groups += LibGroup("Recently Added", apps.sortedByDescending { it.installTime }.take(8))
    apps.groupBy { it.category }
        .map { (cat, list) -> LibGroup(cat, list.sortedWith(compareByDescending<AppInfo> { s.score(it.key) }.thenBy { it.label.lowercase() })) }
        .sortedWith(compareByDescending<LibGroup> { g -> g.apps.sumOf { s.score(it.key) } }.thenBy { it.title })
        .forEach { groups += it }
    return groups
}

@Composable
fun AppLibraryPage(l: Launcher, m: GridMetrics) {
    val usage = l.settings.usageVersion.value
    val apps = l.repo.apps
    val groups = remember(apps, usage) { libraryGroups(l) }
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val margin = 22.dp
    val gap = 22.dp
    val tileW = (m.screenW - margin * 2 - gap) / 2
    val dark = LocalDark.current
    val density = LocalDensity.current
    // Pull down at the top of the list → open the A–Z search (iOS behaviour)
    val pull = remember(l) {
        object : NestedScrollConnection {
            var acc = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    acc += available.y
                    if (acc > with(density) { 56.dp.toPx() } && !l.librarySearch && !l.editMode) {
                        acc = 0f
                        l.librarySearch = true
                    }
                } else if (consumed.y != 0f) acc = 0f
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                acc = 0f
                return Velocity.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .nestedScroll(pull)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // fade content as it scrolls under the floating search field
                    val fadeEnd = (m.topInset + 64.dp).toPx()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, (fadeEnd * 0.55f / size.height) to Color.Transparent, (fadeEnd / size.height) to Color.Black),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(top = m.topInset + 72.dp, bottom = nav + 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(groups.chunked(2), key = { it.first().title }) { row ->
                Row(Modifier.padding(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { g -> LibraryTile(l, m, g, tileW) }
                }
            }
        }
        Row(
            Modifier
                .padding(top = m.topInset + 10.dp, start = margin, end = margin)
                .fillMaxWidth()
                .height(44.dp)
                .glass(Capsule)
                .tapOnly { l.librarySearch = true },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (dark) Color.White.copy(alpha = 0.85f) else Color(0xFF1C1C1E).copy(alpha = 0.7f)
            Glyph(G.Search, ink, 17.dp, stroke = 2.2f)
            Spacer(Modifier.width(6.dp))
            BasicText("App Library", style = Ios.body.copy(color = ink, fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun LibraryTile(l: Launcher, m: GridMetrics, g: LibGroup, w: Dp) {
    val pad = w * 0.085f
    val gap = w * 0.075f
    val big = (w - pad * 2 - gap) / 2
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(w).glass(w * 0.2f).padding(pad)) {
            val showCluster = g.apps.size > 4
            g.apps.take(if (showCluster) 3 else 4).forEachIndexed { i, app ->
                LibraryIcon(l, m, app, big, Modifier.offset((big + gap) * (i % 2), (big + gap) * (i / 2)))
            }
            if (showCluster) {
                val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
                val small = (big - gap * 0.6f) / 2
                Box(
                    Modifier
                        .offset(big + gap, big + gap)
                        .size(big)
                        .onPlaced { coords.value = it }
                        .tapOnly {
                            val r = coords.value.windowRect() ?: return@tapOnly
                            l.openFolder = OpenFolder(null, g.title, g.apps.map { it.key }, r)
                        },
                ) {
                    g.apps.drop(3).take(4).forEachIndexed { i, app ->
                        IconImage(app, small, Modifier.offset((small + gap * 0.6f) * (i % 2), (small + gap * 0.6f) * (i / 2)))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            g.title, Modifier.width(w),
            style = Ios.footnote.copy(color = Color.White, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, shadow = Ios.iconLabel.shadow),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LibraryIcon(l: Launcher, m: GridMetrics, app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pressed = remember { mutableStateOf(false) }
    val badge = if (l.settings.badges && l.settings.badgesInLibrary) com.fruitlauncher.Badges.counts[app.key.pkg] ?: 0 else 0
    Box(modifier) {
        IconImage(
            app, size,
            Modifier
                .onPlaced { coords.value = it }
                .itemGestures(
                    editMode = { false },
                    onTap = { l.launch(app, coords.value.windowRect()) },
                    onLongPress = {
                        val r = coords.value.windowRect() ?: return@itemGestures
                        l.showMenu(MenuTarget(MenuKind.LibraryApp, r, null, app, iconSize = size))
                    },
                    onDragStart = { local ->
                        val c = coords.value ?: return@itemGestures
                        val r = c.boundsInWindow()
                        val iconPx = with(l.activity.resources.displayMetrics) { m.icon.value * density }
                        // re-centre the ghost on the finger at home-screen icon size
                        val p = c.localToWindow(local)
                        l.drag.start(AppItem(newId(), app.key), p, p - androidx.compose.ui.geometry.Offset(iconPx / 2, iconPx / 2), Size(iconPx, iconPx), external = true)
                        @Suppress("UNUSED_VARIABLE") val unused = r
                    },
                    pressed = pressed,
                ),
            pressed = pressed.value,
        )
        if (badge > 0) NotificationBadge(badge, Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp))
    }
}

// ================================================================== App Library search (A–Z list)

@Composable
fun LibrarySearchOverlay(l: Launcher, m: GridMetrics) {
    AnimatedVisibility(l.librarySearch, enter = fadeIn(tween(180)), exit = fadeOut(tween(150))) {
        var q by remember { mutableStateOf("") }
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(60); runCatching { fr.requestFocus() } }
        DisposableEffect(Unit) { onDispose { l.activity.hideKeyboard() } }
        val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val apps = l.repo.apps
        val filtered = remember(apps, q) { if (q.isBlank()) apps else rank(apps, q) }
        val sections = remember(filtered, q) {
            if (q.isNotBlank()) listOf("" to filtered)
            else filtered.groupBy { sectionOf(it.label) }.toList().sortedBy { if (it.first == "#") "￿" else it.first }
        }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val headerIndex = remember(sections) {
            var idx = 0
            sections.associate { (k, v) -> val at = idx; idx += 1 + v.size; k to at }
        }

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)).tapOnly { })
            Column(Modifier.fillMaxSize().padding(top = m.topInset + 8.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(q, { q = it }, "App Library", fr, Modifier.weight(1f)) {
                        filtered.firstOrNull()?.let { l.launch(it, null) }
                    }
                    Spacer(Modifier.width(14.dp))
                    BasicText("Cancel", Modifier.tapOnly { l.librarySearch = false }, style = Ios.body.copy(color = Color.White))
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.weight(1f)) {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 34.dp, bottom = maxOf(ime, nav) + 20.dp),
                    ) {
                        sections.forEach { (letter, appsIn) ->
                            item(key = "h$letter") {
                                if (letter.isNotEmpty()) BasicText(
                                    letter, Modifier.padding(top = 14.dp, bottom = 4.dp),
                                    style = Ios.headline.copy(color = Color.White, fontSize = 18.sp),
                                )
                            }
                            items(appsIn, key = { it.key.flat() }) { app -> LibraryRow(l, m, app) }
                        }
                    }
                    if (q.isBlank()) {
                        IndexScrubber(
                            letters = sections.map { it.first },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).fillMaxHeight(0.8f),
                        ) { letter ->
                            headerIndex[letter]?.let { scope.launch { list.scrollToItem(it) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(l: Launcher, m: GridMetrics, app: AppInfo) {
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .onPlaced { coords.value = it }
                .itemGestures(
                    editMode = { false },
                    onTap = { l.launch(app, coords.value.windowRect()) },
                    onLongPress = {
                        val r = coords.value.windowRect() ?: return@itemGestures
                        val d = l.activity.resources.displayMetrics.density
                        val ir = androidx.compose.ui.geometry.Rect(r.left, r.top + 10 * d, r.left + 44 * d, r.top + 54 * d)
                        l.showMenu(MenuTarget(MenuKind.LibraryApp, ir, null, app, iconSize = 44.dp))
                    },
                    onDragStart = { },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconImage(app, 44.dp)
            Spacer(Modifier.width(16.dp))
            BasicText(app.label, style = Ios.body.copy(color = Color.White, fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.padding(start = 60.dp).fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.18f)))
    }
}

private fun sectionOf(label: String): String {
    val c = label.firstOrNull()?.uppercaseChar() ?: return "#"
    return if (c in 'A'..'Z') c.toString() else if (c.isLetter()) c.toString() else "#"
}

/** Ranks apps for a query: prefix > word-prefix > substring; ties by label. */
fun rank(apps: List<AppInfo>, q: String): List<AppInfo> {
    val query = q.trim().lowercase()
    if (query.isEmpty()) return apps
    return apps.mapNotNull { a ->
        val label = a.label.lowercase()
        val score = when {
            label.startsWith(query) -> 0
            label.split(' ', '-', '.').any { it.startsWith(query) } -> 1
            label.contains(query) -> 2
            a.key.pkg.contains(query) -> 3
            else -> return@mapNotNull null
        }
        score to a
    }.sortedWith(compareBy({ it.first }, { it.second.label.lowercase() })).map { it.second }
}

@Composable
private fun IndexScrubber(letters: List<String>, modifier: Modifier, onLetter: (String) -> Unit) {
    val all = ('A'..'Z').map { it.toString() } + "#"
    var last by remember { mutableStateOf("") }
    Column(
        modifier
            .width(18.dp)
            .pointerInput(letters) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun pick(y: Float) {
                        val i = (y / size.height * all.size).toInt().coerceIn(0, all.size - 1)
                        // jump to nearest available section at or after this letter
                        val target = all.drop(i).firstOrNull { it in letters } ?: letters.lastOrNull() ?: return
                        if (target != last) { last = target; onLetter(target) }
                    }
                    pick(down.position.y); down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        pick(c.position.y); c.consume()
                    }
                    last = ""
                }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        all.forEach { BasicText(it, style = Ios.caption.copy(color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)) }
    }
}

@Composable
fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    onSubmit: () -> Unit,
) {
    val ink = if (LocalDark.current) Color.White else Color(0xFF1C1C1E)
    Row(
        modifier.height(height).glass(Capsule).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(G.Search, ink.copy(alpha = 0.75f), 18.dp, stroke = 2.2f)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) BasicText(placeholder, style = Ios.body.copy(color = ink.copy(alpha = 0.55f), fontSize = 17.sp))
            BasicTextField(
                value, onChange,
                Modifier.fillMaxWidth().focusRequester(focus),
                textStyle = Ios.body.copy(color = ink, fontSize = 17.sp),
                singleLine = true,
                cursorBrush = SolidColor(Ios.blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(20.dp).background(Color.White.copy(alpha = 0.35f), Capsule.let { androidx.compose.foundation.shape.CircleShape }).tapOnly { onChange("") }, contentAlignment = Alignment.Center) {
                Glyph(G.Close, Color.Black.copy(alpha = 0.6f), 11.dp, stroke = 3f)
            }
        }
    }
}

// ================================================================== Today view

/** Widget page left of the first Home Screen page. Fully editable like a home page (widgets only). */
@Composable
fun TodayPage(l: Launcher, m: GridMetrics) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val side = (m.screenW - m.widgetSize(4, 2).width) / 2
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (l.editMode) l.exitEdit() },
                    onLongPress = { if (!l.editMode) { l.activity.haptic(); l.enterEdit() } },
                )
            }
            .verticalScroll(rememberScrollState())
            .padding(top = m.topInset + 10.dp, bottom = nav + 40.dp),
    ) {
        val ink = if (LocalDark.current) Color.White else Color(0xFF1C1C1E)
        Row(
            Modifier
                .padding(horizontal = side)
                .fillMaxWidth()
                .height(40.dp)
                .graphicsLayer { alpha = if (l.editMode) 0f else 1f }
                .glass(Capsule)
                .tapOnly { if (!l.editMode) l.spotlightOpen = true }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(G.Search, ink.copy(alpha = 0.7f), 16.dp, stroke = 2.3f)
            Spacer(Modifier.width(7.dp))
            BasicText("Search", style = Ios.body.copy(color = ink.copy(alpha = 0.7f)))
        }
        Spacer(Modifier.height(18.dp))
        PageGrid(l, l.store.today, m)
        if (l.store.today.items.isEmpty() && !l.editMode) {
            BasicText(
                "Touch and hold to add widgets",
                Modifier.fillMaxWidth().padding(top = 40.dp),
                style = Ios.callout.copy(color = Color.White.copy(alpha = 0.7f), textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            )
        }
    }
}
