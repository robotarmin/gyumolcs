package com.fruitlauncher.data

import android.Manifest
import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

// ------------------------------------------------------------------ Android AppWidget hosting

/** Host view that reports long presses itself (child views swallow touches). */
class LauncherWidgetView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val trigger = Runnable { fired = true; onLongPress?.invoke() }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false; downX = ev.x; downY = ev.y
                handler.postDelayed(trigger, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) handler.removeCallbacks(trigger)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(trigger)
        }
        return fired
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(trigger)
        }
        return fired || super.onTouchEvent(event)
    }
}

class WidgetHost(context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host = object : AppWidgetHost(context.applicationContext, 0x4652) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            LauncherWidgetView(context)
    }

    fun providers(): List<AppWidgetProviderInfo> = runCatching {
        manager.installedProviders.filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    }.getOrDefault(emptyList())

    fun start() = runCatching { host.startListening() }
    fun stop() = runCatching { host.stopListening() }
}

// ------------------------------------------------------------------ Weather (Open-Meteo, no API key)

@Immutable
data class Weather(val city: String, val temp: Int, val code: Int, val isDay: Boolean, val high: Int, val low: Int, val updated: Long) {
    val condition: String get() = conditionEn.let { if (it.startsWith("weather|")) com.fruitlauncher.tr(it.removePrefix("weather|"), "weather") else com.fruitlauncher.tr(it) }

    private val conditionEn: String get() = when (code) {
        0 -> if (isDay) "Sunny" else "weather|Clear"
        1 -> "Mostly Clear"
        2 -> "Partly Cloudy"
        3 -> "Cloudy"
        45, 48 -> "Foggy"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 66 -> "Rain"
        65, 67 -> "Heavy Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow Showers"
        95, 96, 99 -> "Thunderstorms"
        else -> "—"
    }

    fun toJson(): String = JSONObject().put("city", city).put("t", temp).put("c", code).put("d", isDay).put("h", high).put("l", low).put("u", updated).toString()

    companion object {
        fun fromJson(s: String?): Weather? = runCatching {
            val o = JSONObject(s!!)
            Weather(o.getString("city"), o.getInt("t"), o.getInt("c"), o.getBoolean("d"), o.getInt("h"), o.getInt("l"), o.getLong("u"))
        }.getOrNull()
    }
}

@Stable
class WeatherRepo(private val ctx: Context, private val settings: LauncherSettings) {
    var weather by mutableStateOf(Weather.fromJson(settings.weatherCache))
        private set
    var needsPermission by mutableStateOf(!hasPermission())

    fun hasPermission() = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun fahrenheit(): Boolean = when (settings.useCelsius) {
        "c" -> false
        "f" -> true
        else -> Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")
    }

    suspend fun refresh(force: Boolean = false) {
        needsPermission = !hasPermission()
        if (needsPermission) return
        val w = weather
        if (!force && w != null && System.currentTimeMillis() - w.updated < 30 * 60_000) return
        val loc = location() ?: return
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val unit = if (fahrenheit()) "&temperature_unit=fahrenheit" else ""
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=${"%.3f".format(Locale.US, loc.latitude)}" +
                        "&longitude=${"%.3f".format(Locale.US, loc.longitude)}" +
                        "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto$unit",
                )
                val con = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
                val body = con.inputStream.bufferedReader().use { it.readText() }
                con.disconnect()
                val o = JSONObject(body)
                val cur = o.getJSONObject("current")
                val daily = o.getJSONObject("daily")
                Weather(
                    city = cityName(loc),
                    temp = Math.round(cur.getDouble("temperature_2m")).toInt(),
                    code = cur.getInt("weather_code"),
                    isDay = cur.getInt("is_day") == 1,
                    high = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                    low = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
                    updated = System.currentTimeMillis(),
                )
            }.getOrNull()
        }
        if (result != null) {
            weather = result
            settings.weatherCache = result.toJson()
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun location(): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val last = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 3 * 3600_000) return last
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER).firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            ?: return last
        return suspendCancellableCoroutine { cont ->
            runCatching {
                lm.getCurrentLocation(provider, null, ctx.mainExecutor) { l -> if (cont.isActive) cont.resume(l ?: last) }
            }.onFailure { if (cont.isActive) cont.resume(last) }
        }
    }

    private suspend fun cityName(loc: Location): String = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext ""
        suspendCancellableCoroutine { cont ->
            runCatching {
                Geocoder(ctx).getFromLocation(loc.latitude, loc.longitude, 1) { list ->
                    val a = list.firstOrNull()
                    if (cont.isActive) cont.resume(a?.locality ?: a?.subAdminArea ?: a?.adminArea ?: "")
                }
            }.onFailure { if (cont.isActive) cont.resume("") }
        }
    }
}

// ------------------------------------------------------------------ Calendar

@Immutable
data class CalEvent(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int)

object CalendarData {
    fun hasPermission(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Remaining events for today (and the rest of tomorrow if [days] = 2). */
    suspend fun upcoming(ctx: Context, days: Int = 1): List<CalEvent> = withContext(Dispatchers.IO) {
        if (!hasPermission(ctx)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val end = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days - 1)
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
        }.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, now - 12 * 3600_000)
            android.content.ContentUris.appendId(it, end)
        }.build()
        val out = ArrayList<CalEvent>()
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR),
                "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val ev = CalEvent(c.getString(0) ?: "(No title)", c.getLong(1), c.getLong(2), c.getInt(3) == 1, c.getInt(4))
                    if (ev.end >= now) out += ev
                }
            }
        }
        out
    }
}
