package com.fruitlauncher.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.fruitlauncher.tr
import com.fruitlauncher.trf
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.provider.AlarmClock
import android.util.SizeF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.fruitlauncher.data.CalEvent
import com.fruitlauncher.data.CalendarData
import com.fruitlauncher.data.IconStyle
import com.fruitlauncher.data.LauncherWidgetView
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.SmoothShape
import com.fruitlauncher.glass.glassEdge
import com.fruitlauncher.glass.glass
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Widget styling follows the icon appearance (Clear/Tinted → glass, Default → dark). */
private enum class WStyle { Dark, Glass }

@Composable
private fun wstyle(): WStyle {
    val l = LocalLauncher.current
    return when (l.settings.iconStyle) {
        IconStyle.Clear, IconStyle.Tinted -> WStyle.Glass
        IconStyle.Default -> WStyle.Dark
    }
}

@Composable
private fun Modifier.widgetBg(radius: Dp, brush: Brush? = null): Modifier = when (wstyle()) {
    WStyle.Glass -> glass(radius, GlassKind.Regular)
    WStyle.Dark -> clip(SmoothShape(radius)).background(brush ?: SolidColor(Color(0xFF1C1C1E)))
}

fun widgetLabel(kind: String) = when (kind) {
    WidgetItem.WEATHER -> tr("Weather")
    WidgetItem.CALENDAR, WidgetItem.CALENDAR_M -> tr("Calendar")
    WidgetItem.CLOCK -> tr("Clock")
    WidgetItem.BATTERY -> tr("Batteries")
    WidgetItem.SUGGESTIONS -> tr("Suggestions")
    else -> ""
}

/** A widget on the home grid: chrome (jiggle, minus, gestures) + label. */
@Composable
fun WidgetCell(item: WidgetItem, m: GridMetrics, modifier: Modifier = Modifier) {
    val l = LocalLauncher.current
    val size = m.widgetSize(item.spanX, item.spanY)
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val jig = LocalJiggle.current
    val hidden = l.drag.item?.id == item.id
    // like iOS, a widget is labelled with its app's name, not the widget's own title
    val label = if (item.kind == WidgetItem.ANDROID) {
        remember(item.widgetId) {
            val pm = l.activity.packageManager
            l.widgets.manager.getAppWidgetInfo(item.widgetId)?.let { info ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
                    .getOrDefault(info.loadLabel(pm))
            } ?: ""
        }
    } else widgetLabel(item.kind)

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.jiggle(jig, item.id, hidden)) {
            val gestures = Modifier.itemGestures(
                editMode = { l.editMode },
                onTap = { if (!l.editMode) widgetTap(l, item) },
                onLongPress = {
                    val r = coords.value.windowRect() ?: return@itemGestures
                    l.showMenu(MenuTarget(MenuKind.Widget, r, item))
                },
                onDragStart = { local ->
                    val c = coords.value ?: return@itemGestures
                    val r = c.boundsInWindow()
                    l.drag.start(item, c.localToWindow(local), r.topLeft, Size(r.width, r.height))
                },
            )
            Box(
                Modifier
                    .size(size)
                    .registerItem(item.id)
                    .onPlaced { coords.value = it }
                    .then(if (item.kind == WidgetItem.ANDROID) Modifier else gestures),
            ) {
                WidgetContent(item, size, m.widgetRadius)
                if (item.kind == WidgetItem.ANDROID && l.editMode) Box(Modifier.fillMaxSize().then(gestures))
            }
            if (l.editMode && !hidden && !LocalThumbnail.current) {
                ResizeHandle(l, item, m, size, m.widgetRadius)
                MinusBadge({ l.askRemove(item) }, Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp))
            }
        }
        if (m.showLabels) {
            Spacer(Modifier.height(5.dp))
            IconLabel(label.toString(), size.width, Modifier.graphicsLayer { alpha = if (hidden) 0f else 1f })
        }
    }
}

/**
 * iOS 26 resize handle: a thick rounded arc hugging the widget's bottom-right corner. Dragging it
 * snaps the widget through the sizes it supports, reflowing the page live.
 */
@Composable
private fun BoxScope.ResizeHandle(l: Launcher, item: WidgetItem, m: GridMetrics, size: DpSize, radius: Dp) {
    val options = remember(item.kind, item.widgetId) { l.resizeOptions(item) }
    if (options.size < 2) return
    val cur = rememberUpdatedState(item)
    Canvas(Modifier.matchParentSize()) {
        val r = radius.toPx()
        val ring = r + 7.dp.toPx()
        val c = Offset(this.size.width - r, this.size.height - r)
        val sw = 11.dp.toPx()
        val tl = Offset(c.x - ring, c.y - ring)
        val sz = Size(ring * 2, ring * 2)
        drawArc(Color.Black.copy(alpha = 0.25f), 8f, 74f, false, tl + Offset(0f, 1.dp.toPx()), sz, style = Stroke(sw + 1.dp.toPx(), cap = StrokeCap.Round))
        drawArc(Color(0xFF575B64), 8f, 74f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        drawArc(Color.White.copy(alpha = 0.22f), 12f, 66f, false, tl + Offset(-1.5f, -1.5f), sz, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
    }
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .offset(12.dp, 12.dp)
            .size(48.dp)
            .pointerInput(item.id) {
                var start = 2 to 2
                var acc = Offset.Zero
                detectDragGestures(
                    onDragStart = { start = cur.value.spanX to cur.value.spanY; acc = Offset.Zero },
                    onDrag = { ch, d ->
                        ch.consume()
                        acc += d
                        val s0 = m.widgetSize(start.first, start.second)
                        val tw = s0.width.toPx() + acc.x
                        val th = s0.height.toPx() + acc.y
                        val best = options.minBy { (sx, sy) ->
                            val z = m.widgetSize(sx, sy)
                            kotlin.math.abs(z.width.toPx() - tw) + kotlin.math.abs(z.height.toPx() - th)
                        }
                        val now = cur.value
                        if (best != now.spanX to now.spanY) {
                            l.activity.haptic()
                            l.resizeWidget(now, best.first, best.second)
                        }
                    },
                )
            },
    )
}

fun widgetTap(l: Launcher, item: WidgetItem) {
    val a = l.activity
    when (item.kind) {
        WidgetItem.WEATHER -> if (!l.weather.hasPermission()) a.requestLocation() else a.refreshWeather(force = true)
        WidgetItem.CALENDAR, WidgetItem.CALENDAR_M ->
            if (!CalendarData.hasPermission(a)) a.requestCalendar()
            else a.safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        WidgetItem.CLOCK -> a.safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        WidgetItem.BATTERY -> a.safeStart(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    }
}

/** Renders the visual of a widget (also used in previews and the Today view). */
@Composable
fun WidgetContent(item: WidgetItem, size: DpSize, radius: Dp) {
    val s = LocalLauncher.current.settings
    // same glass edge as app icons; glass-style widgets already get one from the glass shader
    val edge = if (wstyle() != WStyle.Glass) Modifier.glassEdge(SmoothShape(radius), 1.dp, strength = 0.55f) else Modifier
    // Tinted: the whole widget (its glass too) in the tint colour, like the tinted icons
    val tint = if (s.iconStyle == IconStyle.Tinted) remember(s.tintHue, s.tintSat) { tintEffect(s.tintHue, s.tintSat) } else null
    // A denser grid makes widgets smaller than their content was laid out for: lay built-in widgets
    // out at the size they would have on the standard 4×6 grid and scale them down to fit.
    val m = LocalLauncher.current.metrics
    val k = if (m == null || item.kind == WidgetItem.ANDROID) 1f else {
        val refW = m.colW * m.cols / com.fruitlauncher.data.GRID_COLS * (item.spanX - 0.2245f)
        val refH = m.rowH * (m.rows - 0.5f) / 5.5f * (item.spanY - 0.375f)
        minOf(1f, size.width / refW, size.height / refH)
    }
    Box(
        Modifier
            .size(size)
            .then(if (tint != null) Modifier.graphicsLayer { renderEffect = tint } else Modifier)
            .then(edge),
        contentAlignment = Alignment.Center,
    ) {
        if (k < 0.995f) {
            val inner = DpSize(size.width / k, size.height / k)
            Box(Modifier.requiredSize(inner).graphicsLayer { scaleX = k; scaleY = k }) { WidgetBody(item, inner, radius / k) }
        } else WidgetBody(item, size, radius)
    }
}

/** Maps brightness onto the tint colour: white content → light tint, see-through glass → dark tinted glass. */
private fun tintEffect(hue: Float, sat: Float): androidx.compose.ui.graphics.RenderEffect {
    val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat * 0.55f, 1f))
    val r = android.graphics.Color.red(c) / 255f
    val g = android.graphics.Color.green(c) / 255f
    val b = android.graphics.Color.blue(c) / 255f
    val m = android.graphics.ColorMatrix(
        floatArrayOf(
            0.2126f * r, 0.7152f * r, 0.0722f * r, 0f, 0f,
            0.2126f * g, 0.7152f * g, 0.0722f * g, 0f, 0f,
            0.2126f * b, 0.7152f * b, 0.0722f * b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    return android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(m)).asComposeRenderEffect()
}

@Composable
private fun WidgetBody(item: WidgetItem, size: DpSize, radius: Dp) {
    when (item.kind) {
        WidgetItem.WEATHER -> WeatherWidget(size, radius)
        WidgetItem.CALENDAR -> CalendarWidget(size, radius, medium = false)
        WidgetItem.CALENDAR_M -> CalendarWidget(size, radius, medium = true)
        WidgetItem.CLOCK -> ClockWidget(size, radius)
        WidgetItem.BATTERY -> BatteryWidget(size, radius)
        WidgetItem.SUGGESTIONS -> SuggestionsWidget(size, radius)
        WidgetItem.ANDROID -> if (LocalThumbnail.current) {
            Box(Modifier.size(size).glass(radius))
        } else AndroidWidget(item, size, radius)
    }
}

// ------------------------------------------------------------------ weather

@Composable
private fun WeatherWidget(size: DpSize, radius: Dp) {
    val l = LocalLauncher.current
    val w = l.weather.weather
    LaunchedEffect(Unit) { l.weather.refresh() }
    val (top, bottom) = when {
        w == null -> Color(0xFF3B7FD0) to Color(0xFF68A9E8)
        !w.isDay && w.code >= 2 -> Color(0xFF3A404D) to Color(0xFF2F3440)
        !w.isDay -> Color(0xFF0C1631) to Color(0xFF2B3D6B)
        w.code in 51..99 -> Color(0xFF4B5B70) to Color(0xFF7489A3)
        w.code in 2..48 -> Color(0xFF5D7894) to Color(0xFF94ADC6)
        else -> Color(0xFF2F7DD3) to Color(0xFF6BB0EC)
    }
    val white = Color.White
    // iOS keeps the weather sky in Dark Mode, slightly deeper
    val deep = { c: Color -> androidx.compose.ui.graphics.lerp(c, Color.Black, 0.15f) }
    Column(
        Modifier
            .size(size)
            .widgetBg(radius, Brush.verticalGradient(listOf(deep(top), deep(bottom))))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                w?.city?.ifEmpty { tr("My Location") } ?: tr("Weather"),
                Modifier.weight(1f, fill = false),
                style = Ios.headline.copy(color = white, fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (w != null) Glyph(G.Arrow, white, 11.dp, modifier = Modifier.padding(start = 3.dp))
        }
        if (w == null) {
            Spacer(Modifier.weight(1f))
            BasicText(
                if (l.weather.needsPermission) tr("Tap to allow location access") else tr("Loading…"),
                style = Ios.footnote.copy(color = white, fontWeight = FontWeight.Medium),
            )
            return@Column
        }
        BasicText("${w.temp}°", style = TextStyle(fontFamily = Inter, fontSize = 44.sp, fontWeight = FontWeight.Light, color = white, letterSpacing = (-1).sp))
        Spacer(Modifier.weight(1f))
        val g = when {
            !w.isDay && w.code <= 1 -> G.Moon
            w.code <= 1 -> G.Sun
            w.code in 71..86 -> G.Snow
            w.code >= 51 -> G.Rain
            else -> G.Cloud
        }
        Glyph(g, if (g == G.Sun) Color(0xFFFFD84D) else white, 15.dp)
        Spacer(Modifier.height(3.dp))
        BasicText(w.condition, style = Ios.footnote.copy(color = white, fontWeight = FontWeight.SemiBold))
        BasicText(trf("H:%s° L:%s°", w.high, w.low), style = Ios.footnote.copy(color = white, fontWeight = FontWeight.Medium))
    }
}

// ------------------------------------------------------------------ calendar

@Composable
private fun rememberMinuteTick(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun CalendarWidget(size: DpSize, radius: Dp, medium: Boolean) {
    val ctx = LocalContext.current
    val now = rememberMinuteTick()
    val day = remember(now / 3_600_000) { Calendar.getInstance() }
    val events by produceState(emptyList<CalEvent>(), now / 300_000) { value = CalendarData.upcoming(ctx, if (medium) 2 else 1) }
    val style = wstyle()
    val fg = Color.White
    val sub = Color.White.copy(alpha = 0.7f)
    val accent = if (style == WStyle.Glass) Color.White else Ios.red
    val dayName = SimpleDateFormat("EEEE", com.fruitlauncher.I18n.locale).format(day.time).uppercase()
    val timeFmt = android.text.format.DateFormat.getTimeFormat(ctx)

    Row(Modifier.size(size).widgetBg(radius).padding(14.dp)) {
        Column(if (medium) Modifier.width(size.width * 0.36f) else Modifier.fillMaxWidth()) {
            BasicText(dayName, style = Ios.caption.copy(color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.3.sp))
            BasicText(
                day.get(Calendar.DAY_OF_MONTH).toString(),
                style = TextStyle(fontFamily = Inter, fontSize = 42.sp, fontWeight = FontWeight.Normal, color = fg, letterSpacing = (-1).sp),
            )
            if (!medium) {
                Spacer(Modifier.weight(1f))
                if (!CalendarData.hasPermission(ctx)) {
                    BasicText(tr("Tap to show events"), style = Ios.footnote.copy(color = sub, fontWeight = FontWeight.Medium))
                } else if (events.isEmpty()) {
                    BasicText(tr("No Events Today"), style = Ios.footnote.copy(color = sub, fontWeight = FontWeight.Medium))
                } else {
                    events.take(2).forEach { e -> EventRow(e, fg, sub, timeFmt) }
                }
            }
        }
        if (medium) {
            Column(Modifier.fillMaxHeight().padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    !CalendarData.hasPermission(ctx) -> BasicText(tr("Tap to show your events"), style = Ios.footnote.copy(color = sub))
                    events.isEmpty() -> BasicText(tr("No more events today"), style = Ios.footnote.copy(color = sub))
                    else -> events.take(3).forEach { e -> EventRow(e, fg, sub, timeFmt) }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: CalEvent, fg: Color, sub: Color, fmt: java.text.DateFormat) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Box(Modifier.width(3.dp).height(30.dp).background(Color(e.color or 0xFF000000.toInt()), RoundedCornerShape(2.dp)))
        Column(Modifier.padding(start = 5.dp)) {
            BasicText(e.title, style = Ios.footnote.copy(color = fg, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(if (e.allDay) tr("All-day") else fmt.format(Date(e.begin)), style = Ios.footnote.copy(color = sub, fontSize = 12.sp), maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ clock

@Composable
private fun ClockWidget(size: DpSize, radius: Dp) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000 - System.currentTimeMillis() % 1000)
            now = System.currentTimeMillis()
        }
    }
    val style = wstyle()
    val face = Color(0xFF111113)
    val ink = Color.White
    Box(Modifier.size(size).widgetBg(radius).padding(12.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = min(this.size.width, this.size.height) / 2f
            val c = Offset(this.size.width / 2, this.size.height / 2)
            if (style != WStyle.Glass) drawCircle(face, r, c)
            for (i in 0 until 60) {
                val a = (i / 60f) * 2 * Math.PI
                val long = i % 5 == 0
                val r1 = r * (if (long) 0.86f else 0.90f)
                val r2 = r * 0.95f
                drawLine(
                    ink.copy(alpha = if (long) 0.85f else 0.35f),
                    Offset(c.x + (sin(a) * r1).toFloat(), c.y - (cos(a) * r1).toFloat()),
                    Offset(c.x + (sin(a) * r2).toFloat(), c.y - (cos(a) * r2).toFloat()),
                    if (long) 2.2f else 1.1f,
                )
            }
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val sec = cal.get(Calendar.SECOND)
            val min = cal.get(Calendar.MINUTE) + sec / 60f
            val hr = cal.get(Calendar.HOUR) + min / 60f
            fun hand(angleDeg: Float, len: Float, w: Float, col: Color, tail: Float = 0.12f) = rotate(angleDeg, c) {
                drawLine(col, Offset(c.x, c.y + r * tail), Offset(c.x, c.y - r * len), w, StrokeCap.Round)
            }
            hand(hr * 30f, 0.5f, 6f, ink)
            hand(min * 6f, 0.78f, 4.5f, ink)
            hand(sec * 6f, 0.86f, 1.6f, Ios.orange, 0.2f)
            drawCircle(Ios.orange, 4f, c)
            drawCircle(face, 1.6f, c)
        }
    }
}

// ------------------------------------------------------------------ battery

@Composable
private fun BatteryWidget(size: DpSize, radius: Dp) {
    val ctx = LocalContext.current
    var level by remember { mutableStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                i ?: return
                val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                level = if (lv >= 0) lv * 100 / sc else -1
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        ctx.registerReceiver(rcv, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { rcv.onReceive(ctx, it) }
        onDispose { runCatching { ctx.unregisterReceiver(rcv) } }
    }
    val style = wstyle()
    val ink = Color.White
    val ring = when {
        level in 0..20 && !charging -> Ios.red
        else -> Ios.green
    }
    Column(
        Modifier.size(size).widgetBg(radius).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(min(size.width.value, size.height.value).dp * 0.55f)) {
                val sw = this.size.minDimension * 0.12f
                drawArc(ink.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(sw))
                drawArc(ring, -90f, 360f * (level.coerceAtLeast(0) / 100f), false, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Glyph(if (charging) G.Bolt else G.Home, ink, 22.dp, stroke = 2f)
        }
        BasicText(
            if (level >= 0) "$level%" else "—",
            style = TextStyle(fontFamily = Inter, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ink),
        )
    }
}

// ------------------------------------------------------------------ suggestions

@Composable
private fun SuggestionsWidget(size: DpSize, radius: Dp) {
    val l = LocalLauncher.current
    @Suppress("UNUSED_VARIABLE") val v = l.settings.usageVersion.value
    val apps = suggestedApps(l, 8)
    val icon = (size.height - 32.dp) / 2 - 18.dp
    Column(
        Modifier.size(size).glass(radius).padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        for (row in 0 until 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (col in 0 until 4) {
                    val app = apps.getOrNull(row * 4 + col)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size.width / 4 - 4.dp)) {
                        if (app != null) {
                            val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
                            IconImage(
                                app, icon,
                                Modifier.onPlaced { coords.value = it }
                                    .then(if (l.editMode) Modifier else Modifier.tapOnly { l.launch(app, coords.value.windowRect()) }),
                            )
                            Spacer(Modifier.height(3.dp))
                            IconLabel(app.label, size.width / 4 - 6.dp)
                        }
                    }
                }
            }
        }
    }
}

fun suggestedApps(l: Launcher, n: Int) = l.repo.apps
    .sortedByDescending { l.settings.score(it.key) }
    .take(n)

// ------------------------------------------------------------------ Android AppWidgets

@Composable
private fun AndroidWidget(item: WidgetItem, size: DpSize, radius: Dp) {
    val l = LocalLauncher.current
    val info = remember(item.widgetId) { l.widgets.manager.getAppWidgetInfo(item.widgetId) }
    if (info == null) {
        Box(Modifier.size(size).glass(radius), contentAlignment = Alignment.Center) {
            BasicText(tr("Widget unavailable"), style = Ios.footnote.copy(color = Color.White))
        }
        return
    }
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    AndroidView(
        factory = { ctx ->
            (l.widgets.host.createView(ctx, item.widgetId, info) as LauncherWidgetView).apply {
                setPadding(0, 0, 0, 0)
                updateAppWidgetSize(Bundle(), listOf(SizeF(size.width.value, size.height.value)))
            }
        },
        update = { v ->
            // keep the provider informed when the widget is resized from the handle
            val tag = "${size.width.value}x${size.height.value}"
            if (v.tag != tag) {
                if (v.tag != null) v.updateAppWidgetSize(Bundle(), listOf(SizeF(size.width.value, size.height.value)))
                v.tag = tag
            }
            v.onLongPress = {
                coords.value.windowRect()?.let { r -> l.showMenu(MenuTarget(MenuKind.Widget, r, item)) }
            }
        },
        modifier = Modifier.size(size).onPlaced { coords.value = it }.clip(SmoothShape(radius)),
    )
}

