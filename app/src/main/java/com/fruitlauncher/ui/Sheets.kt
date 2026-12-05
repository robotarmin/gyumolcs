package com.fruitlauncher.ui

import com.fruitlauncher.tr
import android.appwidget.AppWidgetProviderInfo
import androidx.compose.animation.AnimatedContent
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.glass.SmoothShape
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.fruitlauncher.Badges
import com.fruitlauncher.data.IconStyle
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.Wallpapers
import com.fruitlauncher.glass.glass
import com.fruitlauncher.glass.glassEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SheetHost(l: Launcher, m: GridMetrics) {
    AnimatedContent(
        l.sheet,
        transitionSpec = {
            (slideInVertically(tween(300)) { it / 3 } + fadeIn(tween(220))) togetherWith
                (slideOutVertically(tween(240)) { it / 3 } + fadeOut(tween(180)))
        },
        label = "sheet",
    ) { s ->
        when (s) {
            Sheet.Settings -> SettingsPage(l)
            Sheet.Customize -> CustomizeSheet(l)
            Sheet.AddWidget -> AddWidgetSheet(l, m)
            Sheet.Wallpaper -> WallpaperEditor(l, m)
            Sheet.EditPages -> EditPagesSheet(l, m)
            null -> Box(Modifier)
        }
    }
}

@Composable
private fun SheetFrame(
    l: Launcher,
    title: String?,
    full: Boolean = true,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        Scrim(Color.Black.copy(alpha = if (full) 0.3f else 0f)) { l.sheet = null }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 8.dp, end = 8.dp, bottom = nav + 6.dp)
                .fillMaxWidth()
                .then(if (full) Modifier.fillMaxHeight(0.9f) else Modifier)
                .glass(39.dp, GlassKind.Thick)
                .tapOnly { },
        ) {
            if (title == null) {
                // iOS 26 sheet grabber
                Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(40.dp, 5.dp).background(Ios.label.copy(alpha = 0.3f), CircleShape))
                }
            } else Box(Modifier.fillMaxWidth().padding(14.dp)) {
                Box(
                    Modifier.align(Alignment.CenterStart).size(40.dp).background(Color.White.copy(alpha = 0.12f), CircleShape).tapOnly { l.sheet = null },
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.Close, Ios.label, 16.dp, stroke = 2.3f) }
                BasicText(title, Modifier.align(Alignment.Center), style = Ios.headline.copy(color = Ios.label, fontSize = 17.sp))
                Box(
                    Modifier.align(Alignment.CenterEnd).size(40.dp).background(Ios.blue, CircleShape).tapOnly { l.sheet = null },
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.Check, Color.White, 18.dp, stroke = 2.6f) }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else if (full) Modifier.weight(1f) else Modifier)
                    .padding(bottom = 12.dp),
                content = content,
            )
        }
    }
}

// ================================================================== Settings

// ================================================================== Customize

@Composable
private fun CustomizeSheet(l: Launcher) {
    val s = l.settings
    val ink = Ios.label
    val sc = l.metrics?.scale ?: 1f
    val side = l.metrics?.side ?: 0.dp
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // iOS 26: 9pt from the screen edges (over the gesture bar); clear of 3-button navigation
    val bottom = if (nav <= 32.dp) 9.dp * sc else nav + 6.dp
    val radius = 39.dp * sc
    val sample = remember {
        l.currentPage()?.items?.firstNotNullOfOrNull { (it as? com.fruitlauncher.data.AppItem)?.let { a -> l.app(a.key) } }
            ?: l.store.dock.firstNotNullOfOrNull { (it as? com.fruitlauncher.data.AppItem)?.let { a -> l.app(a.key) } }
            ?: l.repo.apps.firstOrNull()
    }
    Box(Modifier.fillMaxSize()) {
        Scrim { l.sheet = null }
        // proportions measured from the iOS 26 sheet (pt): title centre 35, icons 61 at 88,
        // label pills 28 tall centred at 175, 207 tall without the glass slider
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = side + 9.dp * sc, end = side + 9.dp * sc, bottom = bottom)
                .fillMaxWidth()
                .glass(radius, GlassKind.Thick)
                .contentBackdrop(l, SmoothShape(radius))
                .tapOnly { }
                .padding(start = 16.dp * sc, end = 16.dp * sc, top = 18.dp * sc, bottom = 16.dp * sc),
        ) {
            Box(Modifier.fillMaxWidth().height(34.dp * sc)) {
                BasicText(tr("Customize"), Modifier.align(Alignment.Center), style = Ios.headline.copy(color = ink, fontSize = 17.sp * sc))
                Box(
                    Modifier.align(Alignment.CenterEnd).size(40.dp * sc).tapOnly { s.largeIcons = !s.largeIcons },
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.IconSize, ink.copy(alpha = if (s.largeIcons) 1f else 0.85f), 27.dp * sc, stroke = 1.7f) }
            }
            Spacer(Modifier.height(36.dp * sc))
            // equal-width slots, so the icons are evenly spaced however long the labels are
            Row(Modifier.fillMaxWidth()) {
                IconStyle.entries.forEach { st ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        StylePreview(l, sample, st, s.iconStyle == st, sc) { s.iconStyle = st }
                    }
                }
            }
            if (s.iconStyle == IconStyle.Tinted) {
                Spacer(Modifier.height(10.dp * sc))
                val hues = (0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 1f) }
                ThinSlider(s.tintHue / 360f, { s.tintHue = it * 359f }, sc, track = Brush.horizontalGradient(hues))
                ThinSlider(s.tintSat, { s.tintSat = it.coerceAtLeast(0.05f) }, sc, track = Brush.horizontalGradient(listOf(Color.White, Color.hsv(s.tintHue, 1f, 1f))))
            }
            // Liquid Glass: a small, quiet slider under the choices
            Spacer(Modifier.height(10.dp * sc))
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp * sc), verticalAlignment = Alignment.CenterVertically) {
                val cap = Ios.caption.copy(color = Ios.secondary, fontSize = 12.sp * sc)
                BasicText(tr("Clear", "glass"), style = cap)
                Spacer(Modifier.width(10.dp * sc))
                ThinSlider(
                    s.glassTint,
                    { s.glassTint = it; if (s.reduceTransparency) { s.reduceTransparency = false; l.activity.updateMotion() } },
                    sc, Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp * sc))
                BasicText(tr("Tinted"), style = cap)
            }
            if (s.reduceTransparency) {
                BasicText(
                    tr("Reduce Transparency is on. Moving the slider turns it off."),
                    style = Ios.caption.copy(color = Ios.secondary, fontSize = 12.sp * sc, textAlign = TextAlign.Center),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** One icon-style choice: a real app icon rendered in that style, the label in a soft capsule when selected. */
@Composable
private fun StylePreview(l: Launcher, app: com.fruitlauncher.data.AppInfo?, st: IconStyle, selected: Boolean, sc: Float, onClick: () -> Unit) {
    val size = 61.dp * sc
    val px = with(LocalDensity.current) { size.roundToPx() }
    val tint = android.graphics.Color.HSVToColor(floatArrayOf(l.settings.tintHue, l.settings.tintSat, 1f))
    val bmp by produceState<ImageBitmap?>(null, app?.key, st, tint, px) {
        value = app?.let { l.repo.renderStyled(it, px, com.fruitlauncher.data.IconFactory.Style(st, tint)) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tapOnly(onClick)) {
        // same materials as the icons on the Home Screen: glass for Clear, and the glass edge on all
        Box(
            Modifier
                .size(size)
                .then(if (st != IconStyle.Default) Modifier.glass(size * com.fruitlauncher.glass.Squircle.ICON_RATIO, GlassKind.Clear) else Modifier)
                .then(if (bmp != null) Modifier.glassEdge(com.fruitlauncher.glass.IconShape, size * 0.016f, if (st != IconStyle.Default) 1.4f else 1f) else Modifier),
            contentAlignment = Alignment.Center,
        ) { bmp?.let { Image(it, null, Modifier.fillMaxSize()) } }
        Spacer(Modifier.height(12.dp * sc))
        Box(
            Modifier
                .height(28.dp * sc)
                .then(if (selected) Modifier.background(Color.White.copy(alpha = 0.16f), CircleShape) else Modifier)
                .padding(horizontal = 14.dp * sc),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                tr(st.label),
                style = Ios.body.copy(color = Ios.label, fontSize = 16.sp * sc, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}

// ================================================================== Add widget

private data class BuiltinWidget(val kind: String, val name: String, val sx: Int, val sy: Int, val subtitle: String, val description: String)

private val builtins = listOf(
    BuiltinWidget(WidgetItem.SUGGESTIONS, "Siri Suggestions", 4, 2, "Suggestions", "Apps you are likely to open next, based on how you use your phone."),
    BuiltinWidget(WidgetItem.CALENDAR, "Calendar", 2, 2, "Up Next", "See your upcoming events at a glance."),
    BuiltinWidget(WidgetItem.CLOCK, "Clock", 2, 2, "City", "See the current time."),
    BuiltinWidget(WidgetItem.WEATHER, "Weather", 2, 2, "Forecast", "See the current conditions and forecast for your location."),
    BuiltinWidget(WidgetItem.BATTERY, "Batteries", 2, 2, "Status", "Check the battery level of your phone."),
    BuiltinWidget(WidgetItem.CALENDAR_M, "Calendar", 4, 2, "Up Next", "See your upcoming events and today's date."),
)

/** One page in an app's widget detail view. */
private class WidgetEntry(val title: String, val description: String, val builtin: BuiltinWidget?, val provider: AppWidgetProviderInfo?)

/** An app in the Add Widget list, with all of its widgets. */
private class WidgetApp(val id: String, val name: String, val app: AppInfo?, val builtinKind: String?, val entries: List<WidgetEntry>)

@Composable
fun ScaledPreview(size: DpSize, scale: Float, content: @Composable () -> Unit) {
    Box(Modifier.size(size.width * scale, size.height * scale)) {
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(size)
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) },
        ) { content() }
    }
}

@Composable
private fun AddWidgetSheet(l: Launcher, m: GridMetrics) {
    val ctx = l.activity
    val pm = ctx.packageManager
    val calendarApp = remember { l.repo.findForIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)) }
    val builtinApps = remember(calendarApp) {
        builtins.groupBy { it.name }.map { (name, list) ->
            WidgetApp(
                "builtin:$name", tr(name), if (list.first().kind.startsWith("calendar")) calendarApp else null, list.first().kind,
                list.map { WidgetEntry(tr(it.subtitle), tr(it.description), it, null) },
            )
        }
    }
    val providerApps by produceState(emptyList<WidgetApp>()) {
        value = withContext(Dispatchers.IO) {
            l.widgets.providers().groupBy { it.provider.packageName to it.profile }.map { (k, list) ->
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(k.first, 0)).toString() }.getOrDefault(k.first)
                val app = l.repo.apps.firstOrNull { it.component.packageName == k.first && it.user == k.second }
                WidgetApp(
                    "pkg:${k.first}:${k.second.hashCode()}", app?.label ?: label, app, null,
                    list.sortedBy { val (x, y) = l.spanFor(it); x * y }.map {
                        WidgetEntry(it.loadLabel(pm), runCatching { it.loadDescription(ctx)?.toString() }.getOrNull().orEmpty(), null, it)
                    },
                )
            }
        }
    }
    val allApps = remember(builtinApps, providerApps) { (builtinApps + providerApps).sortedBy { it.name.lowercase() } }
    var detail by remember { mutableStateOf<WidgetApp?>(null) }
    BackHandler(enabled = detail != null) { detail = null }

    SheetFrame(l, null, scroll = false) {
        AnimatedContent(
            detail,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
            label = "widgetDetail",
        ) { d ->
            if (d == null) WidgetGallery(l, m, allApps) { detail = it }
            else WidgetDetail(l, m, d) { detail = null }
        }
    }
}

@Composable
private fun WidgetGallery(l: Launcher, m: GridMetrics, apps: List<WidgetApp>, onOpen: (WidgetApp) -> Unit) {
    val sc = m.scale
    var q by remember { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    val query = q.trim().lowercase()
    fun matches(vararg t: String) = query.isEmpty() || t.any { it.lowercase().contains(query) }
    val shown = builtins.filter { matches(tr(it.name), tr(it.subtitle)) }
    val shownApps = apps.filter { a -> matches(a.name) || a.entries.any { matches(it.title) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SearchField(q, { q = it }, tr("Search Widgets"), fr, Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { }
        Spacer(Modifier.height(18.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val gap = 14.dp
            val fullW = maxWidth
            val colW = (fullW - gap) / 2
            // wide widgets get a full row, small ones pair up, as in the iOS gallery
            val rows = mutableListOf<List<BuiltinWidget>>()
            val pending = mutableListOf<BuiltinWidget>()
            shown.sortedBy { if (it.sx == 2) 1 else 0 }.forEach { b ->
                if (b.sx == 2) { pending += b; if (pending.size == 2) { rows += pending.toList(); pending.clear() } } else rows += listOf(b)
            }
            if (pending.isNotEmpty()) rows += pending.toList()
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                CompositionLocalProvider(LocalThumbnail provides true) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { b ->
                                val sz = m.widgetSize(b.sx, b.sy)
                                val w = if (b.sx == 2) colW else fullW
                                Column(
                                    Modifier.width(w).tapOnly { l.addBuiltinWidget(b.kind, b.sx, b.sy) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    ScaledPreview(sz, w / sz.width) { WidgetContent(WidgetItem("preview-${b.kind}", b.kind, b.sx, b.sy), sz, m.widgetRadius) }
                                    Spacer(Modifier.height(10.dp))
                                    BasicText(tr(b.name), style = Ios.headline.copy(color = Ios.label, fontSize = 16.sp))
                                    BasicText(tr(b.subtitle), style = Ios.subhead.copy(color = Ios.secondary))
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        // every app that has widgets, as on iOS
        shownApps.forEachIndexed { i, a ->
            Row(
                Modifier.fillMaxWidth().height(70.dp * sc).tapOnly { onOpen(a) }.padding(start = 17.dp * sc),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetAppIcon(a, 46.dp * sc)
                Spacer(Modifier.width(20.dp * sc))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    BasicText(
                        a.name, Modifier.align(Alignment.CenterStart).padding(end = 16.dp),
                        style = Ios.body.copy(color = Ios.label, fontSize = 18.sp * sc, fontWeight = FontWeight.Medium),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (i < shownApps.lastIndex) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(0.5.dp).background(Ios.separator))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** iOS widget detail: app header, swipeable widget pages, blue Add Widget button. */
@Composable
private fun WidgetDetail(l: Launcher, m: GridMetrics, a: WidgetApp, onClose: () -> Unit) {
    val sc = m.scale
    val pager = rememberPagerState { a.entries.size }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp * sc, end = 14.dp * sc), verticalAlignment = Alignment.CenterVertically) {
            WidgetAppIcon(a, 28.dp * sc)
            Spacer(Modifier.width(10.dp * sc))
            BasicText(
                a.name, Modifier.weight(1f),
                style = Ios.headline.copy(color = Ios.label, fontSize = 16.sp * sc),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.size(36.dp * sc).tapOnly(onClose), contentAlignment = Alignment.Center) {
                Glyph(G.Close, Ios.label, 20.dp * sc, stroke = 2f)
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            val e = a.entries[page]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(30.dp * sc))
                BasicText(
                    e.title, Modifier.padding(horizontal = 24.dp * sc),
                    style = Ios.title1.copy(color = Ios.label, fontSize = 27.sp * sc, textAlign = TextAlign.Center),
                )
                if (e.description.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp * sc))
                    BasicText(
                        e.description, Modifier.padding(horizontal = 26.dp * sc),
                        style = Ios.body.copy(color = Ios.secondary, fontSize = 15.5.sp * sc, textAlign = TextAlign.Center, lineHeight = 21.sp * sc),
                        maxLines = 4,
                    )
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(16.dp * sc), contentAlignment = Alignment.Center) {
                    val (sx, sy) = e.builtin?.let { it.sx to it.sy } ?: l.spanFor(e.provider!!)
                    val sz = m.widgetSize(sx, sy)
                    val fit = minOf(1f, maxWidth / sz.width, maxHeight / sz.height)
                    if (e.builtin != null) {
                        CompositionLocalProvider(LocalThumbnail provides true) {
                            ScaledPreview(sz, fit) { WidgetContent(WidgetItem("preview-${e.builtin.kind}", e.builtin.kind, sx, sy), sz, m.widgetRadius) }
                        }
                    } else ProviderPreview(l, a, e.provider!!, DpSize(sz.width * fit, sz.height * fit), m.widgetRadius * fit)
                }
            }
        }
        if (a.entries.size > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp * sc, Alignment.CenterHorizontally)) {
                repeat(a.entries.size) { i ->
                    Box(Modifier.size(7.dp * sc).background(Ios.label.copy(alpha = if (i == pager.currentPage) 0.9f else 0.3f), CircleShape))
                }
            }
        }
        Spacer(Modifier.height(18.dp * sc))
        Row(
            Modifier
                .padding(horizontal = 24.dp * sc)
                .fillMaxWidth()
                .height(50.dp * sc)
                .background(Ios.blue, CircleShape)
                .tapOnly {
                    val e = a.entries[pager.currentPage]
                    if (e.builtin != null) l.addBuiltinWidget(e.builtin.kind, e.builtin.sx, e.builtin.sy)
                    else e.provider?.let { l.addAndroidWidget(it) }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(19.dp * sc).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Glyph(G.Plus, Ios.blue, 13.dp * sc, stroke = 3.4f)
            }
            Spacer(Modifier.width(7.dp * sc))
            BasicText(tr("Add Widget"), style = Ios.body.copy(color = Color.White, fontSize = 17.sp * sc, fontWeight = FontWeight.Medium))
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** App icon for the widget list; built-in widgets get a matching glyph tile. */
@Composable
private fun WidgetAppIcon(a: WidgetApp, size: Dp) {
    if (a.app != null) { IconImage(a.app, size); return }
    val (bg, g) = when (a.builtinKind) {
        WidgetItem.WEATHER -> Brush.verticalGradient(listOf(Color(0xFF5AB8F5), Color(0xFF2C6FD6))) to G.Cloud
        WidgetItem.BATTERY -> Brush.verticalGradient(listOf(Color(0xFF5EDB6E), Color(0xFF2FB344))) to G.Bolt
        WidgetItem.CLOCK -> Brush.verticalGradient(listOf(Color(0xFF2C2C2E), Color(0xFF000000))) to G.Info
        WidgetItem.SUGGESTIONS -> Brush.linearGradient(listOf(Color(0xFF7D5CFF), Color(0xFFFF5CA8), Color(0xFFFFB04A))) to G.Grid
        else -> Brush.verticalGradient(listOf(Color.White, Color(0xFFEDEDED))) to G.Pages
    }
    Box(Modifier.size(size).clip(SmoothShape(size * com.fruitlauncher.glass.Squircle.ICON_RATIO)).background(bg), contentAlignment = Alignment.Center) {
        Glyph(g, if (a.builtinKind == WidgetItem.CALENDAR) Ios.red else Color.White, size * 0.56f, stroke = 2f)
    }
}

/** Provider preview image (or the app icon on glass when the app ships none). */
@Composable
private fun ProviderPreview(l: Launcher, a: WidgetApp, p: AppWidgetProviderInfo, size: DpSize, radius: Dp) {
    val density = LocalDensity.current
    val img by produceState<ImageBitmap?>(null, p) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d = p.loadPreviewImage(l.activity, density.density.toInt() * 160) ?: return@runCatching null
                val wPx = with(density) { size.width.roundToPx() }
                val ratio = d.intrinsicHeight.toFloat() / d.intrinsicWidth.coerceAtLeast(1)
                d.toBitmap(wPx, (wPx * ratio).toInt().coerceAtLeast(1)).asImageBitmap()
            }.getOrNull()
        }
    }
    val i = img
    if (i != null) {
        Image(i, null, Modifier.size(size), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    } else {
        Box(Modifier.size(size).glass(radius, GlassKind.Regular), contentAlignment = Alignment.Center) {
            WidgetAppIcon(a, minOf(size.width, size.height) * 0.4f)
        }
    }
}

// ================================================================== Edit pages

@Composable
private fun EditPagesSheet(l: Launcher, m: GridMetrics) {
    val pages = l.store.pages
    val cardW = m.screenW * 0.37f
    val scale = cardW / m.screenW
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val done = { l.sheet = null; l.store.save() }
    Box(Modifier.fillMaxSize()) {
        Scrim(onTap = done)
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = m.topInset + 52.dp, bottom = nav + 12.dp)) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
            ) {
                pages.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.screenW * 0.06f, Alignment.CenterHorizontally)) {
                        row.forEach { page ->
                            val toggle = {
                                if (page.hidden || l.visiblePages.size > 1) {
                                    page.hidden = !page.hidden
                                    l.store.save()
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .graphicsLayer { alpha = if (page.hidden) 0.5f else 1f }
                                        .glass(30.dp * scale / 0.37f, GlassKind.Regular)
                                        .padding(vertical = 16.dp),
                                ) {
                                    CompositionLocalProvider(LocalThumbnail provides true, LocalJiggle provides null) {
                                        ScaledPreview(DpSize(m.screenW, m.rowH * m.rows), scale) { PageGrid(l, page, m, register = false) }
                                    }
                                    Box(Modifier.matchParentSize().tapOnly(toggle))
                                }
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    Modifier.size(42.dp).glass(com.fruitlauncher.glass.Capsule, GlassKind.Regular).tapOnly(toggle),
                                    contentAlignment = Alignment.Center,
                                ) { if (!page.hidden) Glyph(G.Check, Color.White, 22.dp, stroke = 2.6f) }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = m.topInset + 4.dp, start = m.side + 25.dp * m.scale, end = m.side + 25.dp * m.scale)) {
            GlassIconPill(G.Check, Modifier.align(Alignment.CenterEnd), m.scale, onClick = done)
        }
    }
}
