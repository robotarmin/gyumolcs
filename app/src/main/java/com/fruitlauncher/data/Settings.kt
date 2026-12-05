package com.fruitlauncher.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** iOS icon appearances (the launcher is dark-only, so there is no separate Dark style). */
enum class IconStyle(val label: String) { Default("Default"), Clear("Clear"), Tinted("Tinted") }

/** Persistent, observable launcher settings. Every property is Compose state. */
@Stable
class LauncherSettings(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var iconStyle by EnumPref("icon_style", IconStyle.Default, IconStyle::valueOf)
    var tintHue by FloatPref("tint_hue", 32f)
    var tintSat by FloatPref("tint_sat", 0.75f)
    var largeIcons by BoolPref("large_icons", false)
    /** "system", "en" or "hu" (see I18n). */
    var language by StringPref("language", "system")

    /** iOS 27 Liquid Glass slider: 0 = clear … 1 = tinted. */
    var glassTint by FloatPref("glass_tint", 0.3f)
    var motionHighlights by BoolPref("motion_highlights", true)
    var reduceTransparency by BoolPref("reduce_transparency", false)
    /** Darken the wallpaper slightly, like iOS in Dark Mode. */
    var dimWallpaper by BoolPref("dim_wallpaper_dark", true)

    /**
     * How much larger than a plain centre-crop the system draws the wallpaper behind the launcher
     * (its own zoom, as on the lock screen). The glass and blur copies use it to line up.
     */
    var wallpaperZoom by FloatPref("wallpaper_zoom", 1.067f)
    /** iOS "Blur": the Home Screen shows a blurred copy of the wallpaper (lock screen stays sharp). */
    var blurHomeWallpaper by BoolPref("blur_home_wallpaper", false)

    var addNewAppsToHome by BoolPref("add_new_apps_home", true)
    var badges by BoolPref("badges", true)
    var badgesInLibrary by BoolPref("badges_library", false)
    var swipeDownNotifications by BoolPref("swipe_down_notifications", false)
    var showSearchButton by BoolPref("search_button", true)
    var todayView by BoolPref("today_view", true)
    var useCelsius by StringPref("temp_unit", "auto")
    /** Home Screen grid size (widgets are up to 4×4, so neither goes below 4). */
    var gridCols by IntPref("grid_cols", GRID_COLS)
    var gridRows by IntPref("grid_rows", GRID_ROWS)

    // ---- usage stats for Suggestions ----
    private val usage: MutableMap<String, Pair<Int, Long>> = loadUsage()
    val usageVersion = mutableStateOf(0)

    fun recordLaunch(key: AppKey) {
        val k = key.flat()
        val cur = usage[k]
        usage[k] = ((cur?.first ?: 0) + 1) to System.currentTimeMillis()
        usageVersion.value++
        val o = JSONObject()
        usage.forEach { (key2, v) -> o.put(key2, "${v.first},${v.second}") }
        sp.edit { putString("usage", o.toString()) }
    }

    /** Frecency score: launch count decayed by age. */
    fun score(key: AppKey): Double {
        val u = usage[key.flat()] ?: return 0.0
        val days = (System.currentTimeMillis() - u.second) / 86_400_000.0
        return u.first / (1.0 + days / 3.0) + 2.0 / (1.0 + days * 4)
    }

    private fun loadUsage(): MutableMap<String, Pair<Int, Long>> {
        val m = HashMap<String, Pair<Int, Long>>()
        runCatching {
            val o = JSONObject(sp.getString("usage", "{}")!!)
            o.keys().forEach { k ->
                val parts = o.getString(k).split(',')
                m[k] = parts[0].toInt() to parts[1].toLong()
            }
        }
        return m
    }

    var knownApps: Set<String>
        get() = sp.getStringSet("known_apps", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("known_apps", v) }

    var weatherCache: String?
        get() = sp.getString("weather_cache", null)
        set(v) = sp.edit { putString("weather_cache", v) }

    // ---- delegates ----
    private inner class BoolPref(val key: String, def: Boolean) : ReadWriteProperty<Any?, Boolean> {
        val s: MutableState<Boolean> = mutableStateOf(sp.getBoolean(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            s.value = value; sp.edit { putBoolean(key, value) }
        }
    }

    private inner class IntPref(val key: String, def: Int) : ReadWriteProperty<Any?, Int> {
        val s: MutableState<Int> = mutableStateOf(sp.getInt(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            s.value = value; sp.edit { putInt(key, value) }
        }
    }

    private inner class FloatPref(val key: String, def: Float) : ReadWriteProperty<Any?, Float> {
        val s: MutableState<Float> = mutableStateOf(sp.getFloat(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) {
            s.value = value; sp.edit { putFloat(key, value) }
        }
    }

    private inner class StringPref(val key: String, def: String) : ReadWriteProperty<Any?, String> {
        val s: MutableState<String> = mutableStateOf(sp.getString(key, def) ?: def)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            s.value = value; sp.edit { putString(key, value) }
        }
    }

    private inner class EnumPref<E : Enum<E>>(val key: String, def: E, parse: (String) -> E) : ReadWriteProperty<Any?, E> {
        val s: MutableState<E> = mutableStateOf(runCatching { parse(sp.getString(key, def.name)!!) }.getOrDefault(def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: E) {
            s.value = value; sp.edit { putString(key, value.name) }
        }
    }
}
