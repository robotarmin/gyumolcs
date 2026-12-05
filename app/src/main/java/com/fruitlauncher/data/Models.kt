package com.fruitlauncher.data

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

@Immutable
data class AppKey(val pkg: String, val cls: String, val user: Long) {
    fun flat() = "$pkg/$cls#$user"

    companion object {
        fun parse(s: String): AppKey? {
            val slash = s.indexOf('/')
            val hash = s.lastIndexOf('#')
            if (slash <= 0 || hash <= slash) return null
            return AppKey(s.substring(0, slash), s.substring(slash + 1, hash), s.substring(hash + 1).toLongOrNull() ?: 0L)
        }
    }
}

@Immutable
class AppInfo(
    val key: AppKey,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val category: String,
    val installTime: Long,
    val isWork: Boolean,
    val info: LauncherActivityInfo,
)

@Stable
sealed class HomeItem {
    abstract val id: String
}

@Immutable
data class AppItem(override val id: String, val key: AppKey) : HomeItem()

@Stable
class FolderItem(override val id: String, name: String, apps: List<AppKey>) : HomeItem() {
    var name by mutableStateOf(name)
    val apps = mutableStateListOf<AppKey>().apply { addAll(apps) }
}

/** Built-in widget kinds, or [ANDROID] for a hosted AppWidget. */
@Immutable
data class WidgetItem(
    override val id: String,
    val kind: String,
    val spanX: Int,
    val spanY: Int,
    val widgetId: Int = -1,
) : HomeItem() {
    companion object {
        const val WEATHER = "weather"
        const val CALENDAR = "calendar"
        const val CLOCK = "clock"
        const val BATTERY = "battery"
        const val CALENDAR_M = "calendar_m"
        const val SUGGESTIONS = "suggestions"
        const val ANDROID = "android"
    }
}

@Stable
class PageModel(val id: String, items: List<HomeItem>, hidden: Boolean = false, val rows: Int = GRID_ROWS) {
    val items = mutableStateListOf<HomeItem>().apply { addAll(items) }
    var hidden by mutableStateOf(hidden)
    /** Home pages: each item's top-left cell (icons go anywhere). The Today view flows instead. */
    val pos = mutableStateMapOf<String, Cell>()
}

fun newId(): String = UUID.randomUUID().toString().substring(0, 8)

fun HomeItem.span(): Pair<Int, Int> = if (this is WidgetItem) spanX to spanY else 1 to 1

/** Default grid, and the width of "wide" widgets. */
const val GRID_COLS = 4
const val GRID_ROWS = 6
const val MIN_COLS = 4
const val MAX_COLS = 6
const val MIN_ROWS = 4
const val MAX_ROWS = 8
const val DOCK_MAX = 4
/** The Today view is a scrolling widget page; this caps how far it can grow. */
const val TODAY_ROWS = 40

data class Cell(val x: Int, val y: Int)

/**
 * iOS-style flow placement: items fill the grid row by row, widgets take the first block of free
 * cells that fits (2-wide widgets snap to even columns). Items that do not fit get null.
 */
fun flowLayout(items: List<HomeItem>, cols: Int = GRID_COLS, rows: Int = GRID_ROWS): List<Cell?> {
    val occ = BooleanArray(cols * rows)
    return items.map { item ->
        val (sx, sy) = item.span()
        var placed: Cell? = null
        loop@ for (pos in 0 until cols * rows) {
            val x = pos % cols
            val y = pos / cols
            if (x + sx > cols || y + sy > rows) continue
            if (sx == 2 && x % 2 != 0) continue
            for (dy in 0 until sy) for (dx in 0 until sx) if (occ[(y + dy) * cols + x + dx]) continue@loop
            for (dy in 0 until sy) for (dx in 0 until sx) occ[(y + dy) * cols + x + dx] = true
            placed = Cell(x, y)
            break
        }
        placed
    }
}

/** Which cells of a [cols]×[rows] grid are taken. */
class Occupancy(val cols: Int, val rows: Int) {
    private val occ = BooleanArray(cols * rows)

    fun free(x: Int, y: Int, sx: Int, sy: Int): Boolean {
        if (x < 0 || y < 0 || x + sx > cols || y + sy > rows) return false
        for (dy in 0 until sy) for (dx in 0 until sx) if (occ[(y + dy) * cols + x + dx]) return false
        return true
    }

    fun take(x: Int, y: Int, sx: Int, sy: Int) {
        for (dy in 0 until sy) for (dx in 0 until sx) occ[(y + dy) * cols + x + dx] = true
    }

    /** First free block in reading order. */
    fun firstFree(sx: Int, sy: Int): Cell? {
        for (y in 0..rows - sy) for (x in 0..cols - sx) if (free(x, y, sx, sy)) return Cell(x, y)
        return null
    }

    /** Free block closest to [near]. */
    fun nearestFree(sx: Int, sy: Int, near: Cell): Cell? {
        var best: Cell? = null
        var bestD = Int.MAX_VALUE
        for (y in 0..rows - sy) for (x in 0..cols - sx) if (free(x, y, sx, sy)) {
            val d = (x - near.x) * (x - near.x) + (y - near.y) * (y - near.y)
            if (d < bestD) { bestD = d; best = Cell(x, y) }
        }
        return best
    }

    companion object {
        /** Cells taken on [page], leaving out [except]. */
        fun of(page: PageModel, cols: Int, rows: Int, except: String? = null): Occupancy {
            val o = Occupancy(cols, rows)
            page.items.forEach { item ->
                if (item.id == except) return@forEach
                val c = page.pos[item.id] ?: return@forEach
                val (sx, sy) = item.span()
                if (o.free(c.x, c.y, sx, sy)) o.take(c.x, c.y, sx, sy)
            }
            return o
        }
    }
}

/**
 * Free placement: items keep their cell; items without a valid one (new, or outside a smaller
 * grid, or overlapping) take the first free block. [first] is placed before everything else.
 * Returns the items that do not fit (their positions are dropped; the caller moves them on).
 */
fun PageModel.arrange(cols: Int, rows: Int, first: String? = null): List<HomeItem> {
    val occ = Occupancy(cols, rows)
    val placed = HashMap<String, Cell>()
    val pending = ArrayList<HomeItem>()
    val ordered = items.toList().sortedBy { if (it.id == first) 0 else 1 }
    for (item in ordered) {
        val (sx, sy) = item.span()
        // kept inside the grid (a widget that grew, or a grid that shrank) as close as possible
        val c = pos[item.id]?.let { Cell(it.x.coerceIn(0, maxOf(0, cols - sx)), it.y.coerceIn(0, maxOf(0, rows - sy))) }
        if (c != null && occ.free(c.x, c.y, sx, sy)) { occ.take(c.x, c.y, sx, sy); placed[item.id] = c } else pending += item
    }
    val overflow = ArrayList<HomeItem>()
    for (item in pending) {
        val (sx, sy) = item.span()
        val c = occ.firstFree(sx, sy)
        if (c != null) { occ.take(c.x, c.y, sx, sy); placed[item.id] = c } else overflow += item
    }
    pos.keys.filter { it !in placed }.forEach { pos.remove(it) }
    placed.forEach { (k, v) -> if (pos[k] != v) pos[k] = v }
    return overflow
}
