package com.fruitlauncher.ui

import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.ShortcutInfo
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.fruitlauncher.MainActivity
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.AppKey
import com.fruitlauncher.data.AppRepository
import com.fruitlauncher.data.Cell
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.GRID_COLS
import com.fruitlauncher.data.HomeItem
import com.fruitlauncher.data.LauncherSettings
import com.fruitlauncher.data.LayoutStore
import com.fruitlauncher.data.PageModel
import com.fruitlauncher.data.WeatherRepo
import com.fruitlauncher.data.WidgetHost
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.data.newId
import com.fruitlauncher.glass.GlassEnv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalLauncher = staticCompositionLocalOf<Launcher> { error("no launcher") }

@Immutable
data class GridMetrics(
    val screenW: Dp,
    val screenH: Dp,
    val hPad: Dp,
    val colW: Dp,
    val rowH: Dp,
    val icon: Dp,
    val gridTop: Dp,
    val gridH: Dp,
    val dockH: Dp,
    val dockMargin: Dp,
    val dockBottom: Dp,
    val pillCenterFromBottom: Dp,
    val showLabels: Boolean,
    val topInset: Dp,
) {
    val labelH: Dp get() = if (showLabels) 15.dp else 0.dp
    val iconTop: Dp get() = ((rowH - icon - labelH - (if (showLabels) 5.dp else 0.dp)) / 2).coerceAtLeast(0.dp)
    val dockRadius: Dp get() = (dockH / 2.4f)
    val folderRadius: Dp get() = icon * 0.235f

    fun cellOffset(c: Cell) = DpOffset(hPad + colW * c.x, rowH * c.y)

    fun widgetSize(sx: Int, sy: Int) = DpSize(colW * (sx - 1) + icon, rowH * (sy - 1) + icon)

    /** Offset of the widget's visual box within its block of cells. */
    fun widgetInset() = DpOffset((colW - icon) / 2, iconTop)
}

enum class Sheet { Settings, Customize, AddWidget, EditPages, Wallpaper }

@Immutable
data class AlertButton(val label: String, val destructive: Boolean = false, val bold: Boolean = false, val action: () -> Unit = {})

@Immutable
data class AlertSpec(val title: String, val message: String?, val buttons: List<AlertButton>)

@Immutable
data class OpenFolder(val folder: FolderItem?, val title: String, val apps: List<AppKey>?, val origin: Rect, val renaming: Boolean = false)

enum class MenuKind { App, Folder, Widget, LibraryApp }

@Immutable
data class MenuTarget(
    val kind: MenuKind,
    val bounds: Rect,
    val item: HomeItem? = null,
    val app: AppInfo? = null,
    val shortcuts: List<ShortcutInfo> = emptyList(),
    val inDock: Boolean = false,
    val iconSize: Dp = 60.dp,
)

@Stable
class Launcher(val activity: MainActivity, val scope: CoroutineScope) {
    val settings = LauncherSettings(activity)
    val repo = AppRepository(activity, scope, settings)
    val store = LayoutStore(activity, scope)
    val glass = GlassEnv()
    val widgets = WidgetHost(activity)
    val weather = WeatherRepo(activity, settings)
    val drag = DragController(this)

    var metrics by mutableStateOf<GridMetrics?>(null)
    var editMode by mutableStateOf(false)
    var editMenuOpen by mutableStateOf(false)
    var spotlightOpen by mutableStateOf(false)
    var openFolder by mutableStateOf<OpenFolder?>(null)
    var menu by mutableStateOf<MenuTarget?>(null)
    var librarySearch by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var alert by mutableStateOf<AlertSpec?>(null)

    var pager: PagerState? = null

    /** Composition-bound scope (has a MonotonicFrameClock) for pager/UI animations. */
    var uiScope: CoroutineScope = scope
    val todayOffset: Int get() = if (settings.todayView) 1 else 0

    /** Home pages that are currently shown (hidden pages are skipped, like iOS "Edit Pages"). */
    val visiblePages: List<PageModel> get() = store.pages.filter { !it.hidden }

    val overlayActive: Boolean
        get() = spotlightOpen || openFolder != null || menu != null || sheet != null || alert != null || librarySearch || editMenuOpen

    /** Blur the home screen behind these overlays (sheets and edit menu don't). */
    val blurHome: Boolean
        get() = spotlightOpen || openFolder != null || menu != null || librarySearch || alert != null

    // ------------------------------------------------------------------ navigation

    fun onBack(): Boolean {
        when {
            alert != null -> alert = null
            editMenuOpen -> editMenuOpen = false
            sheet != null -> sheet = null
            menu != null -> menu = null
            openFolder != null -> openFolder = null
            librarySearch -> librarySearch = false
            spotlightOpen -> spotlightOpen = false
            editMode -> exitEdit()
            else -> return false
        }
        return true
    }

    fun closeAll(): Boolean {
        val had = overlayActive
        alert = null; editMenuOpen = false; sheet = null; menu = null; openFolder = null; librarySearch = false; spotlightOpen = false
        return had
    }

    fun onHomePressed(alreadyOnHome: Boolean) {
        if (drag.active) return
        val hadOverlay = closeAll()
        if (editMode) { exitEdit(); return }
        if (alreadyOnHome && !hadOverlay) scrollToFirstHome()
    }

    fun scrollToFirstHome() {
        val p = pager ?: return
        uiScope.launch { p.animateScrollToPage(todayOffset) }
    }

    fun enterEdit() {
        menu = null
        editMode = true
    }

    fun exitEdit() {
        editMode = false
        editMenuOpen = false
        store.removeEmptyPages(null)
        store.save()
    }

    /** Pager index → home page model (null for Today / App Library). */
    fun pageAt(index: Int): PageModel? = visiblePages.getOrNull(index - todayOffset)

    fun currentPage(): PageModel? = pager?.let { pageAt(it.currentPage) }

    val onToday: Boolean get() = todayOffset == 1 && pager?.currentPage == 0

    /** Page that accepts [item] at the current pager position (Today only takes widgets). */
    fun dropPage(item: HomeItem?): PageModel? =
        if (onToday) store.today.takeIf { item is WidgetItem } else currentPage()

    // ------------------------------------------------------------------ apps

    fun app(key: AppKey): AppInfo? = repo.byKey[key]

    fun launch(app: AppInfo, bounds: Rect?) {
        val b = bounds?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
        val opts = b?.let {
            ActivityOptions.makeScaleUpAnimation(activity.window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
        }
        repo.launch(app, b, opts)
        scope.launch {
            delay(400)
            spotlightOpen = false; librarySearch = false; openFolder = null; menu = null
        }
    }

    fun launchShortcut(si: ShortcutInfo, bounds: Rect?) {
        val b = bounds?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
        repo.startShortcut(si, b, null)
        menu = null
    }

    fun showMenu(target: MenuTarget) {
        val withShortcuts = if (target.app != null) target.copy(shortcuts = repo.shortcuts(target.app)) else target
        menu = withShortcuts
    }

    fun askRemove(item: HomeItem) {
        when (item) {
            is AppItem -> {
                val app = app(item.key)
                val name = app?.label ?: "App"
                alert = AlertSpec(
                    "Remove “$name”?",
                    "Removing from Home Screen will keep the app in your App Library.",
                    listOfNotNull(
                        app?.let { AlertButton("Delete App", destructive = true) { repo.uninstall(it) } },
                        AlertButton("Remove from Home Screen") { store.remove(item.id) },
                        AlertButton("Cancel", bold = true),
                    ),
                )
            }
            is FolderItem -> alert = AlertSpec(
                "Remove “${item.name}”?",
                "The apps in this folder will stay in your App Library.",
                listOf(AlertButton("Remove Folder", destructive = true) { store.remove(item.id) }, AlertButton("Cancel", bold = true)),
            )
            is WidgetItem -> alert = AlertSpec(
                "Remove Widget?",
                "Removing this widget will not delete any data.",
                listOf(AlertButton("Remove", destructive = true) { removeWidget(item) }, AlertButton("Cancel", bold = true)),
            )
        }
    }

    fun askDelete(app: AppInfo) {
        alert = AlertSpec(
            "Delete “${app.label}”?",
            "Deleting this app will also delete its data.",
            listOf(AlertButton("Delete", destructive = true) { repo.uninstall(app) }, AlertButton("Cancel", bold = true)),
        )
    }

    fun isOnHome(key: AppKey) = key in store.allKeys()

    fun addToHome(key: AppKey) {
        store.addToHome(AppItem(newId(), key))
    }

    // ------------------------------------------------------------------ widgets

    fun addBuiltinWidget(kind: String, sx: Int, sy: Int) {
        insertWidget(WidgetItem(newId(), kind, sx, sy))
    }

    private fun insertWidget(w: WidgetItem) {
        sheet = null
        if (onToday) {
            store.today.items.add(0, w)
            store.save()
            return
        }
        val page = currentPage() ?: visiblePages.firstOrNull() ?: return
        page.items.add(0, w)
        store.reflowOverflow(store.pages.indexOf(page))
        store.save()
        scrollToPageModel(page)
    }

    private fun scrollToPageModel(page: PageModel) {
        val idx = visiblePages.indexOf(page)
        val p = pager ?: return
        if (idx >= 0) uiScope.launch { p.animateScrollToPage(idx + todayOffset) }
    }

    private var pendingWidget: Pair<Int, AppWidgetProviderInfo>? = null

    fun addAndroidWidget(info: AppWidgetProviderInfo) {
        val id = widgets.host.allocateAppWidgetId()
        val ok = runCatching { widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (ok) configureOrPlace(id, info) else {
            pendingWidget = id to info
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            @Suppress("DEPRECATION")
            activity.startActivityForResult(i, REQ_BIND)
        }
    }

    private fun configureOrPlace(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            pendingWidget = id to info
            runCatching { widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, null) }
                .onFailure { placeAndroidWidget(id, info) }
        } else placeAndroidWidget(id, info)
    }

    fun onActivityResult(requestCode: Int, ok: Boolean) {
        val (id, info) = pendingWidget ?: return
        when (requestCode) {
            REQ_BIND -> if (ok) configureOrPlace(id, info) else { widgets.host.deleteAppWidgetId(id); pendingWidget = null }
            REQ_CONFIG -> {
                pendingWidget = null
                if (ok) placeAndroidWidget(id, info) else widgets.host.deleteAppWidgetId(id)
            }
        }
    }

    private fun placeAndroidWidget(id: Int, info: AppWidgetProviderInfo) {
        pendingWidget = null
        val m = metrics
        val density = activity.resources.displayMetrics.density
        var sx = 2
        var sy = 2
        if (info.targetCellWidth > 0) {
            sx = if (info.targetCellWidth <= 2) 2 else GRID_COLS
            sy = if (info.targetCellHeight <= 2) 2 else 4
        } else if (m != null) {
            val small = m.widgetSize(2, 2)
            if (info.minWidth > small.width.value * density * 1.05f) sx = GRID_COLS
            if (info.minHeight > small.height.value * density * 1.05f) sy = 4
        }
        insertWidget(WidgetItem(newId(), WidgetItem.ANDROID, sx, sy, id))
    }

    fun removeWidget(w: WidgetItem) {
        if (w.kind == WidgetItem.ANDROID && w.widgetId >= 0) runCatching { widgets.host.deleteAppWidgetId(w.widgetId) }
        store.remove(w.id)
    }

    companion object {
        const val REQ_BIND = 0x51
        const val REQ_CONFIG = 0x52
    }
}
