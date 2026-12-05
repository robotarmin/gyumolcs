package com.fruitlauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import com.fruitlauncher.Badges
import com.fruitlauncher.I18n
import com.fruitlauncher.data.CalendarData
import com.fruitlauncher.glass.Wallpapers
import com.fruitlauncher.tr

/**
 * Launcher Settings as a regular Android 16 settings page: Material 3 with the system's
 * Material You (wallpaper) colours, a solid background and grouped rounded list items.
 * Only the Home Screen itself copies iOS; settings feel like the rest of Android.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(l: Launcher) {
    val a = l.activity
    // dark Material You page (the launcher is dark-only for now)
    val scheme = remember { dynamicDarkColorScheme(a) }
    // light status bar icons on the dark page, even over a bright wallpaper
    DisposableEffect(Unit) {
        val c = WindowInsetsControllerCompat(a.window, a.window.decorView)
        val before = c.isAppearanceLightStatusBars
        c.isAppearanceLightStatusBars = false
        onDispose { c.isAppearanceLightStatusBars = before }
    }
    MaterialTheme(colorScheme = scheme) {
        val bg = scheme.surfaceContainer
        val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        var confirmReset by remember { mutableStateOf(false) }
        Scaffold(
            modifier = Modifier.fillMaxSize().nestedScroll(bar.nestedScrollConnection),
            containerColor = bg,
            topBar = {
                LargeTopAppBar(
                    title = { Text(tr("Launcher Settings"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = { l.sheet = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = bg, scrolledContainerColor = bg),
                    scrollBehavior = bar,
                )
            },
        ) { pad ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp,
                ),
            ) {
                settingsContent(l, onReset = { confirmReset = true })
            }
        }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                icon = { Icon(Icons.Filled.Refresh, null) },
                title = { Text(tr("Reset Home Screen?")) },
                text = { Text(tr("Your Home Screen will return to its original layout. Apps stay installed.")) },
                confirmButton = {
                    TextButton(onClick = { confirmReset = false; l.store.buildDefault(l.repo); l.sheet = null }) { Text(tr("Reset Home Screen")) }
                },
                dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(tr("Cancel")) } },
            )
        }
    }
}

private fun LazyListScope.settingsContent(l: Launcher, onReset: () -> Unit) {
    val s = l.settings
    val a = l.activity

    if (!a.isDefaultHome()) {
        group(null, listOf {
            NavItem(tr("Set as Default Home App"), tr("Make Gyümölcs open when you press Home."), icon = Icons.Filled.Home) { a.requestHomeRole() }
        })
    }

    group(tr("Appearance"), listOf(
        { NavItem(tr("Icons & Widgets"), tr(s.iconStyle.label), icon = Icons.Filled.Edit) { l.sheet = Sheet.Customize } },
        { NavItem(tr("Wallpaper"), null, glyph = G.Photo) { l.sheet = null; l.openWallpaperEditor() } },
        {
            ValueSliderItem(
                tr("Wallpaper Zoom"), "%.2f×".format(s.wallpaperZoom), s.wallpaperZoom, 1f..1.2f,
                tr("How much the system enlarges the wallpaper on the Home Screen and lock screen. Match it so the glass and blur line up with the wallpaper behind them."),
            ) { s.wallpaperZoom = it; a.setWallpaperZoom(it) }
        },
    ))

    group(tr("Language"), listOf {
        SegmentedItem(listOf(tr("System"), "English", "Magyar"), I18n.choices.indexOf(s.language).coerceAtLeast(0)) { i ->
            I18n.choices[i].let { s.language = it; I18n.apply(it) }
        }
    })

    if (!Wallpapers.canReadSystem()) {
        group(null, listOf {
            NavItem(
                tr("Allow Wallpaper Access"),
                tr("Lets the glass and the blur use your system wallpaper. Android only allows reading it with All files access; nothing else is read."),
                icon = Icons.Filled.Lock,
            ) { a.requestWallpaperAccess() }
        })
    }

    group(tr("Liquid Glass"), listOf(
        {
            SliderItem(
                tr("Clear", "glass"), tr("Tinted"), s.glassTint,
                if (s.reduceTransparency) tr("Reduce Transparency is on, so glass is drawn solid. Moving the slider turns it off.")
                else tr("Adjust how transparent glass looks on the dock, folders, menus and widgets."),
            ) { s.glassTint = it; if (s.reduceTransparency) { s.reduceTransparency = false; a.updateMotion() } }
        },
        { SwitchItem(tr("Motion Highlights"), tr("Light moves across glass as you tilt the phone"), s.motionHighlights) { s.motionHighlights = it; a.updateMotion() } },
        { SwitchItem(tr("Reduce Transparency"), null, s.reduceTransparency) { s.reduceTransparency = it; a.updateMotion() } },
        { SwitchItem(tr("Dim Wallpaper"), null, s.dimWallpaper) { s.dimWallpaper = it } },
    ))

    group(tr("Home Screen"), listOf(
        {
            val opts = (com.fruitlauncher.data.MIN_COLS..com.fruitlauncher.data.MAX_COLS).toList()
            ChoiceItem(tr("Columns"), opts.map { "$it" }, opts.indexOf(s.gridCols).coerceAtLeast(0)) { i ->
                s.gridCols = opts[i]; l.store.setGrid(s.gridCols, s.gridRows)
            }
        },
        {
            val opts = (com.fruitlauncher.data.MIN_ROWS..com.fruitlauncher.data.MAX_ROWS).toList()
            ChoiceItem(
                tr("Rows"), opts.map { "$it" }, opts.indexOf(s.gridRows).coerceAtLeast(0),
                tr("Icons keep their place; anything outside a smaller grid moves to a free spot."),
            ) { i -> s.gridRows = opts[i]; l.store.setGrid(s.gridCols, s.gridRows) }
        },
        { SwitchItem(tr("Show Search Button"), tr("Replaces the page dots above the dock"), s.showSearchButton) { s.showSearchButton = it } },
        { SwitchItem(tr("Large Icons"), tr("Hides app names"), s.largeIcons) { s.largeIcons = it } },
        { SwitchItem(tr("Today View"), tr("Widgets page left of the first Home Screen page"), s.todayView) { s.todayView = it } },
        { SwitchItem(tr("Swipe Down for Notifications"), tr("Otherwise swiping down opens Search"), s.swipeDownNotifications) { s.swipeDownNotifications = it } },
    ))

    group(tr("Newly Downloaded Apps"), listOf {
        SegmentedItem(listOf(tr("Add to Home Screen"), tr("App Library Only")), if (s.addNewAppsToHome) 0 else 1) { s.addNewAppsToHome = it == 0 }
    })

    val badgeRows = mutableListOf<@Composable () -> Unit>(
        { SwitchItem(tr("Show on Home Screen"), null, s.badges) { s.badges = it } },
        { SwitchItem(tr("Show in App Library"), null, s.badgesInLibrary) { s.badgesInLibrary = it } },
    )
    if (!Badges.hasAccess(a)) badgeRows += {
        NavItem(
            tr("Allow Notification Access"),
            tr("Badges need notification access. Gyümölcs only counts notifications, nothing leaves your phone."),
            icon = Icons.Filled.Notifications,
        ) { a.openNotificationAccess() }
    }
    group(tr("Notification Badges"), badgeRows)

    group(tr("Widgets"), listOf(
        {
            SegmentedItem(listOf(tr("Auto"), "°C", "°F"), when (s.useCelsius) { "c" -> 1; "f" -> 2; else -> 0 }) {
                s.useCelsius = listOf("auto", "c", "f")[it]; a.refreshWeather(force = true)
            }
        },
        { NavItem(tr("Location for Weather"), if (l.weather.hasPermission()) tr("Allowed") else tr("Off"), icon = Icons.Filled.LocationOn) { a.requestLocation() } },
        { NavItem(tr("Calendar Events"), if (CalendarData.hasPermission(a)) tr("Allowed") else tr("Off"), icon = Icons.Filled.DateRange) { a.requestCalendar() } },
    ))

    group(null, listOf {
        NavItem(tr("Reset Home Screen Layout"), null, icon = Icons.Filled.Refresh, destructive = true, onClick = onReset)
    })

    item {
        Text(
            tr("Gyümölcs 1.0 · Liquid Glass home screen for Android"),
            Modifier.fillMaxWidth().padding(top = 20.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Android 16 grouped list: a section title, then items that share one rounded card — large
 * corners on the outside of the group, small ones between items, 2dp apart.
 */
private fun LazyListScope.group(title: String?, rows: List<@Composable () -> Unit>) {
    item {
        if (title != null) Text(
            title,
            Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        ) else Spacer(Modifier.height(20.dp))
    }
    rows.forEachIndexed { i, row ->
        item {
            val big = 24.dp
            val small = 4.dp
            val shape = RoundedCornerShape(
                topStart = if (i == 0) big else small, topEnd = if (i == 0) big else small,
                bottomStart = if (i == rows.lastIndex) big else small, bottomEnd = if (i == rows.lastIndex) big else small,
            )
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth().padding(bottom = if (i == rows.lastIndex) 0.dp else 2.dp),
            ) { row() }
        }
    }
}

@Composable
private fun itemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun LeadingIcon(icon: ImageVector?, glyph: G?, tint: Color) {
    when {
        icon != null -> Icon(icon, null, tint = tint)
        glyph != null -> Glyph(glyph, tint, 24.dp, stroke = 2f)
    }
}

@Composable
private fun NavItem(
    title: String,
    summary: String?,
    icon: ImageVector? = null,
    glyph: G? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val tint = if (destructive) cs.error else cs.onSurfaceVariant
    ListItem(
        headlineContent = { Text(title, color = if (destructive) cs.error else cs.onSurface) },
        supportingContent = summary?.let { { Text(it) } },
        leadingContent = if (icon != null || glyph != null) ({ LeadingIcon(icon, glyph, tint) }) else null,
        colors = itemColors(),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SwitchItem(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        colors = itemColors(),
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SegmentedItem(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** A titled choice between a few values (segmented buttons). */
@Composable
private fun ChoiceItem(title: String, options: List<String>, selected: Int, summary: String? = null, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
        Spacer(Modifier.size(10.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(label, maxLines = 1) }
            }
        }
        if (summary != null) {
            Spacer(Modifier.size(8.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun SliderItem(start: String, end: String, value: Float, summary: String, onChange: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(start, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            Text(end, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange)
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        Spacer(Modifier.size(2.dp))
    }
}

@Composable
private fun ValueSliderItem(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    summary: String,
    onChange: (Float) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
    }
}
