package com.fruitlauncher.data

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Home screen pages + dock, persisted as JSON. All lists are snapshot state. */
@Stable
class LayoutStore(private val ctx: Context, private val scope: CoroutineScope) {
    val pages = mutableStateListOf<PageModel>()
    val dock = mutableStateListOf<HomeItem>()
    val today = PageModel("today", defaultToday(), rows = TODAY_ROWS)
    var initialized = false
        private set

    private val file = File(ctx.filesDir, "layout.json")
    private var saveJob: Job? = null

    fun hasSavedLayout() = file.exists()

    fun load(): Boolean {
        if (!file.exists()) return false
        return runCatching {
            val o = JSONObject(file.readText())
            pages.clear(); dock.clear()
            val pa = o.getJSONArray("pages")
            for (i in 0 until pa.length()) {
                val po = pa.getJSONObject(i)
                pages += PageModel(po.optString("id", newId()), parseItems(po.getJSONArray("items")), po.optBoolean("hidden"))
            }
            dock.addAll(parseItems(o.getJSONArray("dock")))
            o.optJSONArray("today")?.let { t ->
                today.items.clear()
                today.items.addAll(parseItems(t).filterIsInstance<WidgetItem>())
            }
            if (pages.isEmpty()) pages += PageModel(newId(), emptyList())
            initialized = true
            true
        }.getOrDefault(false)
    }

    private fun parseItems(a: JSONArray): List<HomeItem> = (0 until a.length()).mapNotNull { i ->
        val o = a.getJSONObject(i)
        val id = o.optString("id", newId())
        when (o.getString("t")) {
            "app" -> AppKey.parse(o.getString("k"))?.let { AppItem(id, it) }
            "folder" -> {
                val ka = o.getJSONArray("apps")
                FolderItem(id, o.optString("name", "Folder"), (0 until ka.length()).mapNotNull { AppKey.parse(ka.getString(it)) })
            }
            "widget" -> WidgetItem(id, o.getString("kind"), o.getInt("sx"), o.getInt("sy"), o.optInt("wid", -1))
            else -> null
        }
    }

    private fun itemsJson(items: List<HomeItem>) = JSONArray().apply {
        items.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id)
                when (item) {
                    is AppItem -> { put("t", "app"); put("k", item.key.flat()) }
                    is FolderItem -> {
                        put("t", "folder"); put("name", item.name)
                        put("apps", JSONArray().apply { item.apps.forEach { put(it.flat()) } })
                    }
                    is WidgetItem -> {
                        put("t", "widget"); put("kind", item.kind); put("sx", item.spanX); put("sy", item.spanY); put("wid", item.widgetId)
                    }
                }
            })
        }
    }

    /** Debounced save; call after any mutation. */
    fun save() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(400)
            val json = JSONObject().apply {
                put("pages", JSONArray().apply {
                    pages.forEach { p -> put(JSONObject().apply { put("id", p.id); put("hidden", p.hidden); put("items", itemsJson(p.items.toList())) }) }
                })
                put("dock", itemsJson(dock.toList()))
                put("today", itemsJson(today.items.toList()))
            }.toString()
            withContext(Dispatchers.IO) {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(json)
                tmp.renameTo(file)
            }
        }
    }

    // ------------------------------------------------------------------ default layout

    private fun defaultToday(): List<HomeItem> = listOf(
        WidgetItem(newId(), WidgetItem.WEATHER, 2, 2),
        WidgetItem(newId(), WidgetItem.CALENDAR, 2, 2),
        WidgetItem(newId(), WidgetItem.SUGGESTIONS, 4, 2),
        WidgetItem(newId(), WidgetItem.CLOCK, 2, 2),
        WidgetItem(newId(), WidgetItem.BATTERY, 2, 2),
        WidgetItem(newId(), WidgetItem.CALENDAR_M, 4, 2),
    )

    fun buildDefault(repo: AppRepository) {
        pages.clear(); dock.clear()
        today.items.clear(); today.items.addAll(defaultToday())
        val used = HashSet<AppKey>()
        fun pick(app: AppInfo?): AppItem? = app?.takeIf { used.add(it.key) }?.let { AppItem(newId(), it.key) }

        fun sel(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)
        val dial = repo.findForIntent(Intent(Intent.ACTION_DIAL))
        val browser = repo.findForIntent(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")))
        val sms = repo.findForIntent(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")))
        val music = repo.findForIntent(sel(Intent.CATEGORY_APP_MUSIC)) ?: repo.findPackage("com.google.android.apps.youtube.music") ?: repo.findPackage("com.spotify.music")
        listOf(dial, browser, sms, music).forEach { a -> pick(a)?.let { dock += it } }

        val first = mutableListOf<HomeItem>(
            WidgetItem(newId(), WidgetItem.WEATHER, 2, 2),
            WidgetItem(newId(), WidgetItem.CALENDAR, 2, 2),
        )
        val candidates = listOf(
            repo.findForIntent(sel(Intent.CATEGORY_APP_CALENDAR)),
            repo.findForIntent(Intent(MediaStore.ACTION_IMAGE_CAPTURE)) ?: repo.findForIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            repo.findForIntent(sel(Intent.CATEGORY_APP_GALLERY)) ?: repo.findPackage("com.google.android.apps.photos"),
            repo.findForIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS)),
            repo.findForIntent(sel(Intent.CATEGORY_APP_EMAIL)) ?: repo.findPackage("com.google.android.gm"),
            repo.findForIntent(sel(Intent.CATEGORY_APP_MAPS)) ?: repo.findPackage("com.google.android.apps.maps"),
            repo.findPackage("com.google.android.keep"),
            repo.findForIntent(sel(Intent.CATEGORY_APP_CONTACTS)),
            repo.findPackage("com.google.android.youtube"),
            repo.findForIntent(sel(Intent.CATEGORY_APP_CALCULATOR)),
            repo.findForIntent(sel(Intent.CATEGORY_APP_FILES)),
            repo.findPackage("com.android.vending"),
            repo.findPackage("com.google.android.apps.wellbeing") ?: repo.findPackage("com.google.android.apps.fitness"),
            repo.findPackage("com.google.android.apps.walletnfcrel"),
            repo.findPackage(ctx.packageName),
            repo.findPackage("com.android.settings"),
        )
        candidates.forEach { a -> if (first.size < 2 + 16) pick(a)?.let { first += it } }
        pages += PageModel(newId(), first)

        val rest = repo.apps.filter { it.key !in used }
        rest.chunked(GRID_COLS * GRID_ROWS).forEach { chunk ->
            pages += PageModel(newId(), chunk.map { AppItem(newId(), it.key) })
        }
        initialized = true
        save()
    }

    // ------------------------------------------------------------------ sync with installed apps

    fun allKeys(): Set<AppKey> {
        val s = HashSet<AppKey>()
        fun add(items: List<HomeItem>) = items.forEach {
            when (it) {
                is AppItem -> s += it.key
                is FolderItem -> s += it.apps
                else -> {}
            }
        }
        pages.forEach { add(it.items) }
        add(dock)
        return s
    }

    /** Removes uninstalled apps, adds newly installed ones (if enabled). */
    fun sync(installed: List<AppInfo>, newApps: List<AppInfo>, addNew: Boolean) {
        val valid = installed.mapTo(HashSet()) { it.key }
        var changed = false
        fun clean(list: MutableList<HomeItem>) {
            list.filterIsInstance<FolderItem>().forEach { f -> if (f.apps.removeAll { it !in valid }) changed = true }
            if (list.removeAll { (it is AppItem && it.key !in valid) || (it is FolderItem && it.apps.isEmpty()) }) changed = true
        }
        pages.forEach { clean(it.items) }
        clean(dock)
        if (addNew) {
            val present = allKeys()
            newApps.filter { it.key !in present }.forEach { addToHome(AppItem(newId(), it.key)); changed = true }
        }
        if (changed) save()
    }

    /** Appends to the first page (from the end) with free space, or a new page. */
    fun addToHome(item: HomeItem) {
        val target = pages.lastOrNull { p -> !p.hidden && flowLayout(p.items + item).all { it != null } }
        if (target != null) target.items += item else pages += PageModel(newId(), listOf(item))
        save()
    }

    fun findContainer(id: String): MutableList<HomeItem>? {
        if (dock.any { it.id == id }) return dock
        if (today.items.any { it.id == id }) return today.items
        return pages.firstOrNull { p -> p.items.any { it.id == id } }?.items
    }

    fun remove(id: String) {
        findContainer(id)?.removeAll { it.id == id }
        save()
    }

    /** Pushes items that no longer fit on a page onto the next page (cascading), like iOS. */
    fun reflowOverflow(fromPage: Int) {
        var i = fromPage
        while (i in pages.indices) {
            val p = pages[i]
            val placement = flowLayout(p.items)
            val overflow = p.items.filterIndexed { idx, _ -> placement[idx] == null }
            if (overflow.isEmpty()) break
            p.items.removeAll(overflow.toSet())
            if (i + 1 >= pages.size) pages += PageModel(newId(), emptyList())
            pages[i + 1].items.addAll(0, overflow)
            i++
        }
    }

    fun removeEmptyPages(keep: PageModel?) {
        val empties = pages.filter { it.items.isEmpty() && it !== keep }
        for (p in empties) if (pages.size > 1) pages.remove(p)
    }
}
