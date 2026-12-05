package com.fruitlauncher.ui

import com.fruitlauncher.tr
import com.fruitlauncher.trf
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

/**
 * Home Screen geometry. Everything is derived from iOS measurements on a 375pt-wide iPhone, scaled
 * by [scale] (= screen width / 375): 60pt icons, 87pt column pitch, 95pt row pitch, 155pt small
 * widgets with 19pt gutters and ~22pt continuous corners, a 91pt dock inset 11.4pt from the edges.
 */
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
    val scale: Float = 1f,
    /** Vertical gap between widgets; null = Home Screen layout (room for a label under each widget). */
    val vGap: Dp? = null,
    /** Extra margin on each side when the phone-shaped layout is narrower than the screen (tablets). */
    val side: Dp = 0.dp,
    val cols: Int = GRID_COLS,
    val rows: Int = com.fruitlauncher.data.GRID_ROWS,
) {
    val labelH: Dp get() = if (showLabels) 15.dp else 0.dp
    val iconTop: Dp get() = ((rowH - icon - labelH - (if (showLabels) 5.dp else 0.dp)) / 2).coerceAtLeast(0.dp)
    // corner radii measured on iOS 26 screenshots (pt, continuous corners, see Squircle)
    val dockRadius: Dp get() = 36.dp * scale
    val folderRadius: Dp get() = icon * com.fruitlauncher.glass.Squircle.ICON_RATIO
    val widgetRadius: Dp get() = 28.5.dp * scale
    val pillH: Dp get() = 30.dp * scale

    fun cellOffset(c: Cell) = DpOffset(hPad + colW * c.x, rowH * c.y)

    /** 2×2 → 155pt, 4×2 → 329×155pt, 4×4 → 329×345pt (iOS widget sizes, scaled to this grid). */
    fun widgetSize(sx: Int, sy: Int) = DpSize(colW * (sx - 0.2245f), rowH * sy - (vGap ?: rowH * 0.375f))

    /** Offset of the widget's visual box within its block of cells. */
    fun widgetInset() = DpOffset(colW * 0.11225f, vGap?.div(2) ?: iconTop)

    /**
     * iOS Today view: same widget sizes, but no titles, so rows are packed with the same gap
     * vertically as horizontally.
     */
    fun today(): GridMetrics {
        // always the iPhone's 4 columns, with square small widgets, whatever the Home Screen grid
        val cw = colW * cols / GRID_COLS
        val gap = cw * 0.2245f
        return copy(colW = cw, cols = GRID_COLS, rowH = (cw * (2 - 0.2245f) + gap) / 2, vGap = gap, showLabels = false)
    }
}

enum class Sheet { Settings, Customize, AddWidget, EditPages, Wallpaper }

@Immutable
data class AlertButton(val label: String, val destructive: Boolean = false, val bold: Boolean = false, val action: () -> Unit = {})

/** Wallpaper chooser draft: what the preview shows until Done (or Cancel). */
@Stable
class WallDraft(val before: com.fruitlauncher.glass.WallpaperBitmaps?, blur: Boolean) {
    var blur by mutableStateOf(blur)
    var photo by mutableStateOf<android.graphics.Bitmap?>(null)
    /** Screen-sized bitmap for the system, and its prepared copy for the preview + glass. */
    var bitmap: android.graphics.Bitmap? = null
    var prepared by mutableStateOf<com.fruitlauncher.glass.WallpaperBitmaps?>(null)
}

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
    val widgetOptions: List<WidgetOption> = emptyList(),
    /** App a widget belongs to (the "app icon" choice of a widget's size row). */
    val widgetApp: AppInfo? = null,
)

/** A widget size an app offers, shown as the size picker row of its context menu. */
@Immutable
data class WidgetOption(val spanX: Int, val spanY: Int, val provider: AppWidgetProviderInfo?)

@Stable
class Launcher(val activity: MainActivity, val scope: CoroutineScope) {
    val settings = LauncherSettings(activity)
    val repo = AppRepository(activity, scope, settings)
    val store = LayoutStore(activity, scope).also { it.setGrid(settings.gridCols, settings.gridRows) }
    val glass = GlassEnv()
    val widgets = WidgetHost(activity)
    val weather = WeatherRepo(activity, settings)
    val drag = DragController(this)
    val homeGesture = HomeGestureAnimator(this)

    var metrics by mutableStateOf<GridMetrics?>(null)
    var editMode by mutableStateOf(false)
    var editMenuOpen by mutableStateOf(false)
    var spotlightOpen by mutableStateOf(false)
    var openFolder by mutableStateOf<OpenFolder?>(null)
    var menu by mutableStateOf<MenuTarget?>(null)
    var librarySearch by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var alert by mutableStateOf<AlertSpec?>(null)

    /** Wallpaper chooser state while it is open. */
    var wallDraft by mutableStateOf<WallDraft?>(null)
    /**
     * Wallpaper the launcher paints itself, over the system one: the chooser preview, and a newly
     * chosen wallpaper until the system has switched to it. Null = the system wallpaper shows.
     */
    var wallOverride by mutableStateOf<com.fruitlauncher.glass.WallpaperBitmaps?>(null)
    /** True while a wallpaper chosen here is being handed to the system. */
    var wallApplying by mutableStateOf(false)

    var pager: PagerState? = null

    /**
     * The Home Screen content (pages, dock, search pill) recorded as a layer each frame, so glass
     * panels above it (context menus, alerts) can show it blurred, like iOS. See [contentBackdrop].
     */
    var homeLayer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
    /** Where the recorded Home Screen content sits (including its blur zoom), for backdrops. */
    var homeCoords: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** Changes whenever the Home Screen content moves or scales, so backdrops redraw. */
    var homeBounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    /**
     * Everything drawn below menus, alerts and sheets: the Home Screen plus open folders, the
     * App Library list and Spotlight. Menus blur this, so they show what is really behind them.
     */
    var sceneLayer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
    var sceneCoords: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** Composition-bound scope (has a MonotonicFrameClock) for pager/UI animations. */
    var uiScope: CoroutineScope = scope
    val todayOffset: Int get() = if (settings.todayView) 1 else 0

    /** Home pages that are currently shown (hidden pages are skipped, like iOS "Edit Pages"). */
    val visiblePages: List<PageModel> get() = store.pages.filter { !it.hidden }

    val overlayActive: Boolean
        get() = spotlightOpen || openFolder != null || menu != null || sheet != null || alert != null || librarySearch || editMenuOpen

    /** Blur the home screen behind these overlays (context menus, alerts, sheets and the edit menu don't, as on iOS 26). */
    val blurHome: Boolean
        get() = spotlightOpen || openFolder != null || librarySearch

    // ------------------------------------------------------------------ navigation

    fun onBack(): Boolean {
        when {
            alert != null -> alert = null
            editMenuOpen -> editMenuOpen = false
            sheet == Sheet.Wallpaper -> closeWallpaperEditor(apply = false)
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
        if (wallDraft != null) closeWallpaperEditor(apply = false)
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

    // ------------------------------------------------------------------ wallpaper chooser

    fun openWallpaperEditor() {
        if (editMode) exitEdit()
        editMenuOpen = false
        val current = glass.wallpaper
        wallDraft = WallDraft(current, settings.blurHomeWallpaper)
        wallOverride = current
        sheet = Sheet.Wallpaper
    }

    fun closeWallpaperEditor(apply: Boolean) {
        val d = wallDraft ?: return
        wallDraft = null
        sheet = null
        if (apply) {
            settings.blurHomeWallpaper = d.blur
            val bmp = d.bitmap
            val prepared = d.prepared
            if (bmp != null) {
                wallApplying = true
                activity.setSystemWallpaper(bmp, prepared)
                return
            }
        }
        glass.wallpaper = d.before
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
        var t = if (target.app != null) target.copy(shortcuts = repo.shortcuts(target.app)) else target
        val item = t.item
        if (t.kind == MenuKind.App && item is AppItem && !t.inDock && t.app != null) {
            t = t.copy(widgetOptions = widgetOptionsFor(t.app.key.pkg, t.app.user, null))
        }
        if (t.kind == MenuKind.Widget && item is WidgetItem) {
            when (item.kind) {
                WidgetItem.ANDROID -> {
                    val info = runCatching { widgets.manager.getAppWidgetInfo(item.widgetId) }.getOrNull()
                    if (info != null) t = t.copy(
                        widgetOptions = widgetOptionsFor(info.provider.packageName, info.profile, info),
                        widgetApp = repo.apps.firstOrNull { it.component.packageName == info.provider.packageName && it.user == info.profile },
                    )
                }
                WidgetItem.CALENDAR, WidgetItem.CALENDAR_M -> t = t.copy(
                    widgetOptions = listOf(WidgetOption(2, 2, null), WidgetOption(GRID_COLS, 2, null)),
                    widgetApp = repo.findForIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)),
                )
            }
        }
        menu = t
    }

    private val sizeChoices = listOf(2 to 2, GRID_COLS to 2, GRID_COLS to 4)

    /**
     * Sizes a package's home-screen widgets can take: each provider's natural size plus any size it
     * can be resized to. [current]'s sizes win, so switching size keeps the same widget when possible.
     */
    private fun widgetOptionsFor(pkg: String, user: android.os.UserHandle, current: AppWidgetProviderInfo?): List<WidgetOption> {
        val providers = runCatching { widgets.manager.getInstalledProvidersForPackage(pkg, user) }.getOrNull().orEmpty()
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
        val ordered = listOfNotNull(current) + providers.filter { it.provider != current?.provider }
        val natural = ordered.map { p -> spanFor(p).let { WidgetOption(it.first, it.second, p) } }
        val resized = ordered.flatMap { p -> sizeChoices.filter { fits(p, it) }.map { WidgetOption(it.first, it.second, p) } }
        return (natural + resized).distinctBy { it.spanX to it.spanY }.sortedBy { it.spanX * 10 + it.spanY }
    }

    /** Widget size row on a widget's menu: resize in place, or swap to the app's widget of that size. */
    fun changeWidgetSize(w: WidgetItem, opt: WidgetOption) {
        menu = null
        val p = opt.provider
        val sameProvider = w.kind == WidgetItem.ANDROID && p != null &&
            runCatching { widgets.manager.getAppWidgetInfo(w.widgetId)?.provider == p.provider }.getOrDefault(false)
        if (p == null || sameProvider) resizeWidget(w, opt.spanX, opt.spanY)
        else addAndroidWidget(p, PendingPlacement(w, opt.spanX to opt.spanY))
    }

    /** "App icon" choice on a widget's menu: the widget turns back into its app. */
    fun convertWidgetToApp(w: WidgetItem, app: AppInfo) {
        menu = null
        val list = store.findContainer(w.id) ?: return
        val idx = list.indexOfFirst { it.id == w.id }
        if (idx < 0) return
        if (list === store.today.items) return
        if (w.kind == WidgetItem.ANDROID && w.widgetId >= 0) runCatching { widgets.host.deleteAppWidgetId(w.widgetId) }
        store.replace(w, AppItem(newId(), app.key))
        store.save()
    }

    /** "Edit Widget": reopen the provider's configuration screen. */
    fun reconfigureWidget(w: WidgetItem) {
        menu = null
        runCatching { widgets.host.startAppWidgetConfigureActivityForResult(activity, w.widgetId, 0, REQ_RECONFIG, null) }
    }

    fun canReconfigure(w: WidgetItem): Boolean = w.kind == WidgetItem.ANDROID &&
        runCatching { widgets.manager.getAppWidgetInfo(w.widgetId)?.configure != null }.getOrDefault(false)

    private fun fits(p: AppWidgetProviderInfo, span: Pair<Int, Int>): Boolean {
        val m = metrics ?: return false
        val natural = spanFor(p)
        val d = activity.resources.displayMetrics.density
        val sz = m.widgetSize(span.first, span.second)
        val h = p.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val v = p.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        if (!h && span.first != natural.first) return false
        if (!v && span.second != natural.second) return false
        val minW = if (p.minResizeWidth > 0) p.minResizeWidth else p.minWidth
        val minH = if (p.minResizeHeight > 0) p.minResizeHeight else p.minHeight
        if (minW > sz.width.value * d * 1.05f || minH > sz.height.value * d * 1.05f) return false
        if (p.maxResizeWidth > 0 && p.maxResizeWidth < sz.width.value * d * 0.6f) return false
        if (p.maxResizeHeight > 0 && p.maxResizeHeight < sz.height.value * d * 0.6f) return false
        return true
    }

    /** Sizes the resize handle can cycle through for a widget (empty = not resizable). */
    fun resizeOptions(w: WidgetItem): List<Pair<Int, Int>> = when (w.kind) {
        WidgetItem.CALENDAR, WidgetItem.CALENDAR_M -> listOf(2 to 2, GRID_COLS to 2)
        WidgetItem.ANDROID -> {
            val p = runCatching { widgets.manager.getAppWidgetInfo(w.widgetId) }.getOrNull()
            if (p == null || p.resizeMode == 0) emptyList()
            else (sizeChoices.filter { fits(p, it) } + (w.spanX to w.spanY)).distinct()
        }
        else -> emptyList()
    }

    fun resizeWidget(w: WidgetItem, sx: Int, sy: Int) {
        val list = store.findContainer(w.id) ?: return
        val idx = list.indexOfFirst { it.id == w.id }
        if (idx < 0) return
        val kind = when (w.kind) {
            WidgetItem.CALENDAR, WidgetItem.CALENDAR_M -> if (sx == 2) WidgetItem.CALENDAR else WidgetItem.CALENDAR_M
            else -> w.kind
        }
        list[idx] = w.copy(kind = kind, spanX = sx, spanY = sy)
        // the resized widget keeps its cell; whatever it now covers moves to free cells
        val pi = store.pages.indexOfFirst { it.items === list }
        if (pi >= 0) store.reflowOverflow(pi, first = w.id)
        store.save()
    }

    /** Context-menu size picker: the app icon turns into one of its widgets, in place. */
    fun convertAppToWidget(item: AppItem, opt: WidgetOption) {
        menu = null
        addAndroidWidget(opt.provider ?: return, PendingPlacement(item, opt.spanX to opt.spanY))
    }

    fun askRemove(item: HomeItem) {
        when (item) {
            is AppItem -> {
                val app = app(item.key)
                val name = app?.label ?: tr("App")
                alert = AlertSpec(
                    trf("Remove “%s”?", name),
                    tr("Removing from Home Screen will keep the app in your App Library."),
                    listOfNotNull(
                        AlertButton(tr("Remove from Home Screen")) { store.remove(item.id) },
                        app?.let { AlertButton(tr("Delete App"), destructive = true) { repo.uninstall(it) } },
                        AlertButton(tr("Cancel")),
                    ),
                )
            }
            is FolderItem -> alert = AlertSpec(
                trf("Remove “%s”?", item.name),
                tr("The apps in this folder will stay in your App Library."),
                listOf(AlertButton(tr("Remove Folder"), destructive = true) { store.remove(item.id) }, AlertButton(tr("Cancel"))),
            )
            is WidgetItem -> alert = AlertSpec(
                tr("Remove Widget?"),
                tr("Removing this widget will not delete any data."),
                listOf(AlertButton(tr("Remove"), destructive = true) { removeWidget(item) }, AlertButton(tr("Cancel"))),
            )
        }
    }

    /** Minus button on an app inside an open folder (iOS: the app goes back to the App Library). */
    fun askRemoveFromFolder(folder: com.fruitlauncher.data.FolderItem, key: AppKey) {
        val app = app(key)
        alert = AlertSpec(
            trf("Remove “%s”?", app?.label ?: tr("App")),
            tr("Removing from Home Screen will keep the app in your App Library."),
            listOfNotNull(
                AlertButton(tr("Remove from Home Screen")) {
                    folder.apps.remove(key)
                    when (folder.apps.size) {
                        0 -> { store.remove(folder.id); openFolder = null }
                        // a folder with one app left turns back into that app, as on iOS
                        1 -> {
                            store.replace(folder, AppItem(com.fruitlauncher.data.newId(), folder.apps.first()))
                            openFolder = null
                        }
                    }
                    store.save()
                },
                app?.let { AlertButton(tr("Delete App"), destructive = true) { repo.uninstall(it) } },
                AlertButton(tr("Cancel")),
            ),
        )
    }

    fun askDelete(app: AppInfo) {
        alert = AlertSpec(
            trf("Delete “%s”?", app.label),
            tr("Deleting this app will also delete its data."),
            listOf(AlertButton(tr("Delete"), destructive = true) { repo.uninstall(app) }, AlertButton(tr("Cancel"))),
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
        // the first free spot that fits; on a full page it takes the top-left and pushes icons on
        val free = com.fruitlauncher.data.Occupancy.of(page, store.cols, store.rows, except = w.id).firstFree(w.spanX, w.spanY)
        page.pos[w.id] = free ?: com.fruitlauncher.data.Cell(0, 0)
        store.reflowOverflow(store.pages.indexOf(page), first = w.id)
        store.save()
        scrollToPageModel(page)
    }

    private fun scrollToPageModel(page: PageModel) {
        val idx = visiblePages.indexOf(page)
        val p = pager ?: return
        if (idx >= 0) uiScope.launch { p.animateScrollToPage(idx + todayOffset) }
    }

    /** Where a widget being bound should go: replacing [replace] (an app icon or another widget), at [span]. */
    class PendingPlacement(val replace: HomeItem?, val span: Pair<Int, Int>?)

    private var pendingWidget: Pair<Int, AppWidgetProviderInfo>? = null
    private var pendingPlacement: PendingPlacement? = null

    fun addAndroidWidget(info: AppWidgetProviderInfo, placement: PendingPlacement? = null) {
        pendingPlacement = placement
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

    /** Grid span for a provider's default size. */
    fun spanFor(info: AppWidgetProviderInfo): Pair<Int, Int> {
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
        return sx to sy
    }

    private fun placeAndroidWidget(id: Int, info: AppWidgetProviderInfo) {
        pendingWidget = null
        val placement = pendingPlacement
        pendingPlacement = null
        val (sx, sy) = placement?.span ?: spanFor(info)
        val w = WidgetItem(newId(), WidgetItem.ANDROID, sx, sy, id)
        val r = placement?.replace
        if (r != null) {
            val list = store.findContainer(r.id)
            val idx = list?.indexOfFirst { it.id == r.id } ?: -1
            if (list != null && idx >= 0 && list !== store.dock) {
                if (r is WidgetItem && r.kind == WidgetItem.ANDROID && r.widgetId >= 0) runCatching { widgets.host.deleteAppWidgetId(r.widgetId) }
                store.replace(r, w)
                store.save()
                return
            }
        }
        insertWidget(w)
    }

    fun removeWidget(w: WidgetItem) {
        if (w.kind == WidgetItem.ANDROID && w.widgetId >= 0) runCatching { widgets.host.deleteAppWidgetId(w.widgetId) }
        store.remove(w.id)
    }

    companion object {
        const val REQ_BIND = 0x51
        const val REQ_CONFIG = 0x52
        const val REQ_RECONFIG = 0x53
    }
}
