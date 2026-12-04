package com.fruitlauncher.ui

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.animation.AnimatedContent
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
import com.fruitlauncher.data.Appearance
import com.fruitlauncher.data.IconStyle
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.Wallpapers
import com.fruitlauncher.glass.glass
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
            Sheet.Settings -> SettingsSheet(l)
            Sheet.Customize -> CustomizeSheet(l)
            Sheet.AddWidget -> AddWidgetSheet(l, m)
            Sheet.Wallpaper -> WallpaperSheet(l)
            Sheet.EditPages -> EditPagesSheet(l, m)
            null -> Box(Modifier)
        }
    }
}

@Composable
private fun SheetFrame(
    l: Launcher,
    title: String,
    full: Boolean = true,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dark = LocalDark.current
    Box(Modifier.fillMaxSize()) {
        Scrim(Color.Black.copy(alpha = if (full) 0.3f else 0f)) { l.sheet = null }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 8.dp, end = 8.dp, bottom = nav + 6.dp)
                .fillMaxWidth()
                .then(if (full) Modifier.fillMaxHeight(0.9f) else Modifier)
                .glass(36.dp, GlassKind.Thick)
                .tapOnly { },
        ) {
            Box(Modifier.fillMaxWidth().padding(14.dp)) {
                Box(
                    Modifier.align(Alignment.CenterStart).size(40.dp).background(if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f), CircleShape).tapOnly { l.sheet = null },
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.Close, Ios.label(dark), 16.dp, stroke = 2.3f) }
                BasicText(title, Modifier.align(Alignment.Center), style = Ios.headline.copy(color = Ios.label(dark), fontSize = 17.sp))
                Box(
                    Modifier.align(Alignment.CenterEnd).size(40.dp).background(Ios.blue, CircleShape).tapOnly { l.sheet = null },
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.Check, Color.White, 18.dp, stroke = 2.6f) }
            }
            Column(
                Modifier.fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(bottom = 12.dp),
                content = content,
            )
        }
    }
}

// ================================================================== Settings

@Composable
private fun SettingsSheet(l: Launcher) {
    val s = l.settings
    val a = l.activity
    val dark = LocalDark.current
    SheetFrame(l, "Launcher Settings") {
        if (!a.isDefaultHome()) {
            Group(footer = "Make Fruit Launcher open when you press Home.") {
                NavRow("Set as Default Home App", glyph = G.Home, color = Ios.blue) { a.requestHomeRole() }
            }
        }
        Group("Appearance") {
            PaddedRow { Segmented(Appearance.entries.map { it.label }, s.appearance.ordinal, { s.appearance = Appearance.entries[it] }) }
            Divider()
            NavRow("Icons & Widgets", s.iconStyle.label, glyph = G.Brush, color = Color(0xFF5E5CE6)) { l.sheet = Sheet.Customize }
            Divider(58)
            NavRow("Wallpaper", glyph = G.Photo, color = Color(0xFF32ADE6)) { l.sheet = Sheet.Wallpaper }
        }
        Group(
            "Liquid Glass",
            footer = if (s.reduceTransparency) "Reduce Transparency is on, so glass is drawn solid. Moving the slider turns it off."
            else "Adjust how transparent glass looks on the dock, folders, menus and widgets.",
        ) {
            PaddedRow {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        BasicText("Clear", Modifier.weight(1f), style = Ios.footnote.copy(color = Ios.secondary(dark)))
                        BasicText("Tinted", style = Ios.footnote.copy(color = Ios.secondary(dark)))
                    }
                    Slider(s.glassTint, { s.glassTint = it; if (s.reduceTransparency) { s.reduceTransparency = false; l.activity.updateMotion() } })
                }
            }
            Divider()
            ToggleRow("Motion Highlights", s.motionHighlights, "Light moves across glass as you tilt the phone") {
                s.motionHighlights = it; a.updateMotion()
            }
            Divider()
            ToggleRow("Reduce Transparency", s.reduceTransparency) { s.reduceTransparency = it; a.updateMotion() }
            Divider()
            ToggleRow("Dim Wallpaper in Dark Mode", s.dimWallpaperInDark) { s.dimWallpaperInDark = it }
        }
        Group("Home Screen") {
            ToggleRow("Show Search Button", s.showSearchButton, "Replaces the page dots above the dock") { s.showSearchButton = it }
            Divider()
            ToggleRow("Large Icons", s.largeIcons, "Hides app names") { s.largeIcons = it }
            Divider()
            ToggleRow("Today View", s.todayView, "Widgets page left of the first Home Screen page") {
                s.todayView = it
            }
            Divider()
            ToggleRow("Swipe Down for Notifications", s.swipeDownNotifications, "Otherwise swiping down opens Search") { s.swipeDownNotifications = it }
        }
        Group("Newly Downloaded Apps") {
            PaddedRow {
                Segmented(listOf("Add to Home Screen", "App Library Only"), if (s.addNewAppsToHome) 0 else 1, { s.addNewAppsToHome = it == 0 })
            }
        }
        Group("Notification Badges", footer = if (!Badges.hasAccess(a)) "Badges need notification access. Fruit Launcher only counts notifications, nothing leaves your phone." else null) {
            ToggleRow("Show on Home Screen", s.badges) { s.badges = it }
            Divider()
            ToggleRow("Show in App Library", s.badgesInLibrary) { s.badgesInLibrary = it }
            if (!Badges.hasAccess(a)) {
                Divider()
                NavRow("Allow Notification Access", color = Ios.blue, chevron = true) { a.openNotificationAccess() }
            }
        }
        Group("Widgets") {
            PaddedRow {
                Segmented(listOf("Auto", "°C", "°F"), when (s.useCelsius) { "c" -> 1; "f" -> 2; else -> 0 }, {
                    s.useCelsius = listOf("auto", "c", "f")[it]; a.refreshWeather(force = true)
                })
            }
            Divider()
            NavRow("Location for Weather", if (l.weather.hasPermission()) "Allowed" else "Off") { a.requestLocation() }
            Divider()
            NavRow("Calendar Events", if (com.fruitlauncher.data.CalendarData.hasPermission(a)) "Allowed" else "Off") { a.requestCalendar() }
        }
        Group {
            NavRow("Reset Home Screen Layout", color = Ios.red, chevron = false) {
                l.alert = AlertSpec(
                    "Reset Home Screen?", "Your Home Screen will return to its original layout. Apps stay installed.",
                    listOf(AlertButton("Reset Home Screen", destructive = true) { l.store.buildDefault(l.repo); l.sheet = null }, AlertButton("Cancel", bold = true)),
                )
            }
        }
        BasicText(
            "Fruit Launcher 1.0 · Liquid Glass home screen for Android",
            Modifier.fillMaxWidth().padding(8.dp),
            style = Ios.footnote.copy(color = Ios.secondary(dark), textAlign = TextAlign.Center),
        )
    }
}

// ================================================================== Customize

@Composable
private fun CustomizeSheet(l: Launcher) {
    val s = l.settings
    val dark = LocalDark.current
    SheetFrame(l, "Customize", full = false) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconStyle.entries.forEach { st ->
                val sel = s.iconStyle == st
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tapOnly { s.iconStyle = st }) {
                    val tint = Color.hsv(s.tintHue, s.tintSat, 1f)
                    val swatch: Modifier = when (st) {
                        IconStyle.Default -> Modifier.background(Brush.linearGradient(listOf(Color(0xFFFF9F0A), Color(0xFFFF375F), Color(0xFF5E5CE6))), RoundedCornerShape(16.dp))
                        IconStyle.Dark -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF3A3A3C), Color(0xFF0E0E10))), RoundedCornerShape(16.dp))
                        IconStyle.Clear -> Modifier.glass(16.dp, GlassKind.Clear)
                        IconStyle.Tinted -> Modifier.background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), Color(0xFF101012))), RoundedCornerShape(16.dp))
                    }
                    Box(
                        Modifier
                            .size(62.dp)
                            .then(if (sel) Modifier.border(2.5.dp, Ios.blue, RoundedCornerShape(19.dp)).padding(5.dp) else Modifier.padding(5.dp))
                            .then(swatch),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(G.Grid, if (st == IconStyle.Default) Color.White else if (st == IconStyle.Tinted) tint else Color.White, 22.dp)
                    }
                    Spacer(Modifier.height(5.dp))
                    BasicText(st.label, style = Ios.footnote.copy(color = Ios.label(dark), fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 24.dp)) {
            Segmented(listOf("Small", "Large"), if (s.largeIcons) 1 else 0, { s.largeIcons = it == 1 })
            if (s.iconStyle == IconStyle.Tinted) {
                Spacer(Modifier.height(10.dp))
                val hues = (0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 1f) }
                Slider(s.tintHue / 360f, { s.tintHue = it * 359f }, track = Brush.horizontalGradient(hues))
                Slider(s.tintSat, { s.tintSat = it.coerceAtLeast(0.05f) }, track = Brush.horizontalGradient(listOf(Color.White, Color.hsv(s.tintHue, 1f, 1f))))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                BasicText("Clear", Modifier.weight(1f), style = Ios.footnote.copy(color = Ios.secondary(dark)))
                BasicText("Liquid Glass", Modifier.weight(1f), style = Ios.footnote.copy(color = Ios.secondary(dark), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold))
                BasicText("Tinted", Modifier.weight(1f), style = Ios.footnote.copy(color = Ios.secondary(dark), textAlign = TextAlign.End))
            }
            Slider(s.glassTint, { s.glassTint = it; if (s.reduceTransparency) { s.reduceTransparency = false; l.activity.updateMotion() } })
            if (s.reduceTransparency) {
                BasicText(
                    "Reduce Transparency is on. Moving the slider turns it off.",
                    style = Ios.footnote.copy(color = Ios.secondary(dark), textAlign = TextAlign.Center),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ================================================================== Add widget

private data class BuiltinWidget(val kind: String, val name: String, val sx: Int, val sy: Int)

private val builtins = listOf(
    BuiltinWidget(WidgetItem.WEATHER, "Weather", 2, 2),
    BuiltinWidget(WidgetItem.CALENDAR, "Calendar", 2, 2),
    BuiltinWidget(WidgetItem.CLOCK, "Clock", 2, 2),
    BuiltinWidget(WidgetItem.BATTERY, "Batteries", 2, 2),
    BuiltinWidget(WidgetItem.CALENDAR_M, "Up Next", 4, 2),
    BuiltinWidget(WidgetItem.SUGGESTIONS, "Suggestions", 4, 2),
)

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
    val dark = LocalDark.current
    val providers by produceState(emptyList<AppWidgetProviderInfo>()) {
        value = withContext(Dispatchers.IO) { l.widgets.providers().sortedBy { it.loadLabel(l.activity.packageManager).lowercase() } }
    }
    SheetFrame(l, "Add Widget") {
        BasicText("Fruit Widgets", Modifier.padding(start = 24.dp, bottom = 8.dp), style = Ios.title2.copy(color = Ios.label(dark)))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CompositionLocalProvider(LocalThumbnail provides true) {
                builtins.forEach { b ->
                    val sz = m.widgetSize(b.sx, b.sy)
                    val scale = 150.dp / sz.height
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tapOnly { l.addBuiltinWidget(b.kind, b.sx, b.sy) }) {
                        ScaledPreview(sz, scale) { WidgetContent(WidgetItem("preview-${b.kind}", b.kind, b.sx, b.sy), sz, m.icon * 0.37f) }
                        Spacer(Modifier.height(6.dp))
                        BasicText(b.name, style = Ios.footnote.copy(color = Ios.label(dark), fontWeight = FontWeight.SemiBold))
                        BasicText(if (b.sx == 2) "Small" else "Medium", style = Ios.footnote.copy(color = Ios.secondary(dark)))
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        if (providers.isNotEmpty()) {
            Group("Android Widgets") {
                providers.forEachIndexed { i, p ->
                    if (i > 0) Divider(66)
                    ProviderRow(l, p)
                }
            }
        }
    }
}

@Composable
private fun ProviderRow(l: Launcher, p: AppWidgetProviderInfo) {
    val dark = LocalDark.current
    val density = LocalDensity.current
    val icon by produceState<ImageBitmap?>(null, p) {
        value = withContext(Dispatchers.IO) {
            runCatching { p.loadIcon(l.activity, density.density.toInt() * 160)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
        }
    }
    val pm = l.activity.packageManager
    val appLabel = remember(p) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p.provider.packageName, 0)).toString() }.getOrDefault("") }
    val cells = if (p.targetCellWidth > 0) "${p.targetCellWidth}×${p.targetCellHeight}" else ""
    Row(
        Modifier.fillMaxWidth().height(62.dp).tapOnly { l.addAndroidWidget(p) }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(9.dp))) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(p.loadLabel(pm), style = Ios.body.copy(color = Ios.label(dark)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(listOf(appLabel, cells).filter { it.isNotEmpty() }.joinToString(" · "), style = Ios.footnote.copy(color = Ios.secondary(dark)), maxLines = 1)
        }
        Glyph(G.Plus, Ios.blue, 20.dp, stroke = 2.4f)
    }
}

// ================================================================== Wallpaper

@Composable
private fun WallpaperSheet(l: Launcher) {
    val s = l.settings
    val a = l.activity
    val dark = LocalDark.current
    val density = LocalDensity.current
    val thumbs by produceState<Map<String, ImageBitmap>>(emptyMap()) {
        value = withContext(Dispatchers.Default) {
            val w = with(density) { 96.dp.roundToPx() }
            val h = with(density) { 200.dp.roundToPx() }
            Wallpapers.presets.associate { it.id to Wallpapers.generate(it, w, h).asImageBitmap() }
        }
    }
    SheetFrame(l, "Wallpaper") {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Wallpapers.presets.forEach { p ->
                val sel = !s.customWallpaper && s.wallpaperPreset == p.id
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tapOnly {
                    s.wallpaperPreset = p.id; s.customWallpaper = false; a.reloadWallpaper()
                }) {
                    Box(
                        Modifier
                            .size(96.dp, 200.dp)
                            .then(if (sel) Modifier.border(3.dp, Ios.blue, RoundedCornerShape(20.dp)) else Modifier)
                            .padding(if (sel) 4.dp else 0.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(Color.Gray.copy(alpha = 0.3f)),
                    ) { thumbs[p.id]?.let { Image(it, null, Modifier.fillMaxSize()) } }
                    Spacer(Modifier.height(6.dp))
                    BasicText(p.name, style = Ios.footnote.copy(color = Ios.label(dark)))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Group {
            NavRow("Choose Photo…", if (s.customWallpaper) "In Use" else null, glyph = G.Photo, color = Color(0xFF32ADE6)) { a.pickWallpaper() }
        }
        Group(footer = "Also applies the wallpaper to your lock screen and the system, so app transitions match.") {
            ToggleRow("Set as System Wallpaper", s.applyToSystem) { s.applyToSystem = it; if (it) a.applySystemWallpaper() }
            Divider()
            ToggleRow("Dim in Dark Mode", s.dimWallpaperInDark) { s.dimWallpaperInDark = it }
        }
    }
}

// ================================================================== Edit pages

@Composable
private fun EditPagesSheet(l: Launcher, m: GridMetrics) {
    val pages = l.store.pages
    val scale = 0.36f
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        Scrim(Color.Black.copy(alpha = 0.45f)) { l.sheet = null }
        Column(Modifier.fillMaxSize().padding(top = m.topInset + 8.dp, bottom = nav)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                GlassPillButton("Done", Modifier.align(Alignment.CenterEnd), bold = true) { l.sheet = null; l.store.save() }
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                pages.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { page ->
                            val toggle = {
                                if (page.hidden || l.visiblePages.size > 1) {
                                    page.hidden = !page.hidden
                                    l.store.save()
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tapOnly(toggle)) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Color.White.copy(alpha = if (page.hidden) 0.05f else 0.14f))
                                        .graphicsLayer { alpha = if (page.hidden) 0.45f else 1f }
                                        .padding(vertical = 10.dp),
                                ) {
                                    CompositionLocalProvider(LocalThumbnail provides true, LocalJiggle provides null) {
                                        ScaledPreview(DpSize(m.screenW, m.rowH * 6), scale) { PageGrid(l, page, m, register = false) }
                                    }
                                    Box(Modifier.matchParentSize().tapOnly(toggle))
                                }
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    Modifier.size(26.dp).then(
                                        if (page.hidden) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                                        else Modifier.background(Ios.blue, CircleShape),
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) { if (!page.hidden) Glyph(G.Check, Color.White, 15.dp, stroke = 3f) }
                            }
                        }
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused: Dp = 0.dp
}
