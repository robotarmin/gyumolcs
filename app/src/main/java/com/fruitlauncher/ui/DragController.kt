package com.fruitlauncher.ui

import com.fruitlauncher.tr
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.AppKey
import com.fruitlauncher.data.Categories
import com.fruitlauncher.data.DOCK_MAX
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.GRID_COLS
import com.fruitlauncher.data.GRID_ROWS
import com.fruitlauncher.data.HomeItem
import com.fruitlauncher.data.PageModel
import com.fruitlauncher.data.WidgetItem
import com.fruitlauncher.data.flowLayout
import com.fruitlauncher.data.newId
import com.fruitlauncher.data.span
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * iOS-style drag & drop. Pointer tracking is done at the root (window coordinates), so the drag
 * survives the source composable leaving composition (page change, folder closing…).
 */
@Stable
class DragController(private val l: Launcher) {
    var item by mutableStateOf<HomeItem?>(null)
        private set
    var pos by mutableStateOf(Offset.Zero)
        private set
    var grab = Offset.Zero
        private set
    var visualSize by mutableStateOf(Size.Zero)
        private set
    var folderTarget by mutableStateOf<String?>(null)
        private set
    var releasing by mutableStateOf(false)
        private set
    var releaseTarget: Offset? = null
        private set

    /** Folder the dragged app came from while that folder is still open. */
    var folderSource: FolderItem? = null
        private set
    var folderPage by mutableIntStateOf(0)

    val active: Boolean get() = item != null

    // geometry registry (live LayoutCoordinates; queried on demand)
    val itemCoords = HashMap<String, LayoutCoordinates>()
    val pageGrids = HashMap<String, LayoutCoordinates>()
    var dockCoords: LayoutCoordinates? = null
    var folderPanel: LayoutCoordinates? = null
    var folderGrid: LayoutCoordinates? = null
    var folderCell = Size.Zero

    private var edgeJob: Job? = null
    private var edgeDir = 0
    private var moveJob: Job? = null
    private var pendingMove: Any? = null
    private var folderJob: Job? = null
    private var pendingFolder: String? = null

    private val density get() = l.activity.resources.displayMetrics.density

    fun start(item: HomeItem, pointer: Offset, visualTopLeft: Offset, size: Size, fromFolder: FolderItem? = null, external: Boolean = false) {
        this.item = item
        pos = pointer
        grab = pointer - visualTopLeft
        visualSize = size
        folderSource = fromFolder
        releasing = false
        folderTarget = null
        l.menu = null
        if (!l.editMode) l.enterEdit()
        if (external) {
            l.librarySearch = false
            l.openFolder = null
            val p = l.pager
            val last = l.todayOffset + l.visiblePages.size - 1
            if (p != null) l.uiScope.launch { p.animateScrollToPage(last); move(pos) }
        }
    }

    fun move(p: Offset) {
        pos = p
        if (releasing) return
        val m = l.metrics ?: return
        var dragged = item ?: return

        // 1) inside an open folder: reorder there; leaving the panel pulls the app out
        val src = folderSource
        if (src != null) {
            val panel = folderPanel?.takeIf { it.isAttached }?.boundsInWindow()
            if (panel != null && panel.contains(p)) {
                reorderInFolder(p, src, (dragged as AppItem).key)
                return
            }
            val key = (dragged as AppItem).key
            src.apps.remove(key)
            when (src.apps.size) {
                0 -> l.store.remove(src.id)
                // a folder with one app left turns back into that app, as on iOS
                1 -> l.store.replace(src, AppItem(newId(), src.apps.first()))
            }
            l.openFolder = null
            folderSource = null
            dragged = AppItem(newId(), key)
            item = dragged
        }

        handleEdge(p)

        val dock = dockCoords?.takeIf { it.isAttached }?.boundsInWindow()
        if (dock != null && dragged !is WidgetItem && p.y >= dock.top - 6 * density) {
            hoverDock(p, dock, dragged)
            return
        }
        val page = l.dropPage(dragged) ?: run { clearFolderHover(); return }
        hoverGrid(p, page, if (page === l.store.today) m.today() else m, dragged)
    }

    /** Home pages: free placement. Empty cell → goes there; an icon's centre → folder; else make room. */
    private fun hoverGrid(p: Offset, page: PageModel, m: GridMetrics, dragged: HomeItem) {
        if (page === l.store.today) { hoverFlow(p, page, m, dragged); return }
        val gc = pageGrids[page.id]?.takeIf { it.isAttached } ?: return
        val cols = l.store.cols
        val rows = l.store.rows
        val local = p - gc.positionInWindow()
        val d = density
        val colW = m.colW.value * d
        val rowH = m.rowH.value * d
        val hPad = m.hPad.value * d
        if (local.y < -rowH * 0.3f || local.y > rowH * rows) { clearFolderHover(); return }
        val (sx, sy) = dragged.span()
        val iconCenter = p - grab + Offset(visualSize.width / 2f, visualSize.height / 2f) - gc.positionInWindow()
        // widgets by their top-left cell, apps by the centre of the dragged icon (not the finger)
        val probe = if (dragged is WidgetItem) {
            val tl = p - grab - gc.positionInWindow()
            Offset(tl.x + colW / 2 - (colW - m.icon.value * d) / 2, tl.y + rowH / 2)
        } else iconCenter
        val cx = ((probe.x - hPad) / colW).toInt().coerceIn(0, cols - sx)
        val cy = (probe.y / rowH).toInt().coerceIn(0, rows - sy)

        fun cellOf(it: HomeItem) = page.pos[it.id]
        fun covers(it: HomeItem, x: Int, y: Int): Boolean {
            val c = cellOf(it) ?: return false
            val (w, h) = it.span()
            return x >= c.x && x < c.x + w && y >= c.y && y < c.y + h
        }
        val hit = page.items.firstOrNull { it.id != dragged.id && covers(it, cx, cy) }
        if (hit != null && dragged is AppItem && (hit is AppItem || hit is FolderItem)) {
            val c = cellOf(hit)!!
            val center = Offset(hPad + (c.x + 0.5f) * colW, c.y * rowH + (m.iconTop.value + m.icon.value / 2) * d)
            if ((iconCenter - center).getDistance() < m.icon.value * d * 0.55f) {
                requestFolderHover(hit.id); cancelMove(); return
            }
        }
        clearFolderHover()

        val target = com.fruitlauncher.data.Cell(cx, cy)
        if (l.store.pageOf(dragged.id) === page && cellOf(dragged) == target) { cancelMove(); return }
        val blocked = page.items.any { o ->
            o.id != dragged.id && (0 until sx).any { dx -> (0 until sy).any { dy -> covers(o, cx + dx, cy + dy) } }
        }
        // icons only make way after the drag rests a moment, so you can reach one to make a folder
        requestMove(page to target, if (blocked) 280L else 90L) { placeAt(page, target) }
    }

    /** Puts the dragged item at [target]; anything there moves to the item's old cell or the nearest free one. */
    private fun placeAt(page: PageModel, target: com.fruitlauncher.data.Cell) {
        val d = item ?: return
        val store = l.store
        val (sx, sy) = d.span()
        val from = store.pageOf(d.id)
        val oldCell = if (from === page) page.pos[d.id] else null
        fun overlaps(o: HomeItem): Boolean {
            val c = page.pos[o.id] ?: return false
            val (w, h) = o.span()
            return c.x < target.x + sx && target.x < c.x + w && c.y < target.y + sy && target.y < c.y + h
        }
        val occupants = page.items.filter { it.id != d.id && overlaps(it) }
        val occ = com.fruitlauncher.data.Occupancy(store.cols, store.rows)
        page.items.forEach { o ->
            if (o.id == d.id || o in occupants) return@forEach
            val c = page.pos[o.id] ?: return@forEach
            val (w, h) = o.span()
            occ.take(c.x, c.y, w, h)
        }
        if (!occ.free(target.x, target.y, sx, sy)) return
        occ.take(target.x, target.y, sx, sy)
        val moves = HashMap<String, com.fruitlauncher.data.Cell>()
        for (o in occupants) {
            val (w, h) = o.span()
            val c = oldCell?.takeIf { occ.free(it.x, it.y, w, h) } ?: occ.nearestFree(w, h, page.pos[o.id]!!) ?: return
            occ.take(c.x, c.y, w, h)
            moves[o.id] = c
        }
        if (from !== page) {
            store.detach(d.id)
            page.items.add(d)
        }
        page.pos[d.id] = target
        moves.forEach { (id, c) -> page.pos[id] = c }
    }

    /** Today view: widgets flow in order, like iOS. */
    private fun hoverFlow(p: Offset, page: PageModel, m: GridMetrics, dragged: HomeItem) {
        val gc = pageGrids[page.id]?.takeIf { it.isAttached } ?: return
        val local = p - gc.positionInWindow()
        val d = density
        val colW = m.colW.value * d
        val rowH = m.rowH.value * d
        val hPad = m.hPad.value * d
        if (local.y < -rowH * 0.3f || local.y > rowH * page.rows) { clearFolderHover(); return }
        // widgets are positioned by their top-left cell; apps by the centre of the dragged icon
        // (not the finger), so dropping an icon onto another lands where it looks like it does
        val iconCenter = p - grab + Offset(visualSize.width / 2f, visualSize.height / 2f) - gc.positionInWindow()
        val probe = if (dragged is WidgetItem) {
            val tl = p - grab - gc.positionInWindow()
            Offset(tl.x + colW / 2 - (colW - m.icon.value * d) / 2, tl.y + rowH / 2)
        } else iconCenter
        val cx = ((probe.x - hPad) / colW).toInt().coerceIn(0, GRID_COLS - 1)
        val cy = (probe.y / rowH).toInt().coerceIn(0, page.rows - 1)

        val items = page.items
        val placement = flowLayout(items, rows = page.rows)
        var hitIdx = -1
        for (i in items.indices) {
            val c = placement[i] ?: continue
            val (sx, sy) = items[i].span()
            if (cx >= c.x && cx < c.x + sx && cy >= c.y && cy < c.y + sy) { hitIdx = i; break }
        }
        val hit = items.getOrNull(hitIdx)
        if (hit != null && hit.id == dragged.id) { clearFolderHover(); cancelMove(); return }

        if (hit != null && dragged is AppItem && (hit is AppItem || hit is FolderItem)) {
            val c = placement[hitIdx]!!
            val center = Offset(hPad + (c.x + 0.5f) * colW, c.y * rowH + (m.iconTop.value + m.icon.value / 2) * d)
            if ((iconCenter - center).getDistance() < m.icon.value * d * 0.55f) {
                requestFolderHover(hit.id); cancelMove(); return
            }
        }
        clearFolderHover()

        val target = if (hit != null) hitIdx else {
            val cellIndex = cy * GRID_COLS + cx
            items.indices.count { i ->
                val c = placement[i]
                items[i].id != dragged.id && c != null && c.y * GRID_COLS + c.x < cellIndex
            }
        }
        // icons only make room after the drag rests a moment, so you can reach one to make a folder
        requestMove(page to target, if (hit != null) 280L else 110L) { performPageMove(page, target) }
    }

    private fun performPageMove(page: PageModel, target: Int) {
        val dragged = item ?: return
        val src = l.store.findContainer(dragged.id)
        if (src === page.items) {
            val cur = src.indexOfFirst { it.id == dragged.id }
            if (cur == target || cur < 0) return
            src.removeAt(cur)
            src.add(target.coerceIn(0, src.size), dragged)
        } else {
            l.store.detach(dragged.id)
            var i = target.coerceIn(0, page.items.size)
            val full = flowLayout(page.items + dragged, rows = page.rows).any { it == null }
            if (full && i >= page.items.size) i = (page.items.size - 1).coerceAtLeast(0)
            page.items.add(i, dragged)
        }
        l.store.reflowOverflow(l.store.pages.indexOf(page))
    }

    private fun hoverDock(p: Offset, dock: Rect, dragged: HomeItem) {
        val items = l.store.dock
        // folder creation on dock icons
        if (dragged is AppItem) {
            for (it in items) {
                if (it.id == dragged.id || it is WidgetItem) continue
                val b = itemCoords[it.id]?.takeIf { c -> c.isAttached }?.boundsInWindow() ?: continue
                val c = p - grab + Offset(visualSize.width / 2f, visualSize.height / 2f)
                if ((c - b.center).getDistance() < b.width * 0.55f) { requestFolderHover(it.id); cancelMove(); return }
            }
        }
        clearFolderHover()
        val inDock = items.any { it.id == dragged.id }
        if (!inDock && items.size >= DOCK_MAX) return
        val n = items.size + if (inDock) 0 else 1
        val idx = ((p.x - dock.left) / (dock.width / n)).toInt().coerceIn(0, n - 1)
        requestMove("dock" to idx, 220L) {
            val d = item ?: return@requestMove
            val cur = items.indexOfFirst { it.id == d.id }
            if (cur >= 0) {
                if (cur != idx) { items.removeAt(cur); items.add(idx.coerceIn(0, items.size), d) }
            } else if (items.size < DOCK_MAX) {
                l.store.detach(d.id)
                items.add(idx.coerceIn(0, items.size), d)
            }
        }
    }

    private fun reorderInFolder(p: Offset, f: FolderItem, key: AppKey) {
        val grid = folderGrid?.takeIf { it.isAttached } ?: return
        if (folderCell.width <= 0f) return
        val local = p - grid.positionInWindow()
        val col = (local.x / folderCell.width).toInt().coerceIn(0, 2)
        val row = (local.y / folderCell.height).toInt().coerceIn(0, 2)
        val idx = (folderPage * 9 + row * 3 + col).coerceIn(0, f.apps.size - 1)
        requestMove(f to idx) {
            val cur = f.apps.indexOf(key)
            if (cur >= 0 && cur != idx) { f.apps.removeAt(cur); f.apps.add(idx, key) }
        }
    }

    private var pendingAction: (() -> Unit)? = null

    private fun requestMove(key: Any, wait: Long = 110L, action: () -> Unit) {
        if (pendingMove == key && moveJob?.isActive == true) return
        moveJob?.cancel()
        pendingMove = key
        pendingAction = action
        moveJob = l.uiScope.launch {
            delay(wait)
            pendingAction = null
            action()
            pendingMove = null
        }
    }

    private fun cancelMove() {
        moveJob?.cancel(); pendingMove = null; pendingAction = null
    }

    private fun requestFolderHover(id: String) {
        if (folderTarget == id || pendingFolder == id) return
        folderJob?.cancel()
        pendingFolder = id
        folderJob = l.uiScope.launch {
            delay(260)
            folderTarget = id
            l.activity.haptic()
        }
    }

    private fun clearFolderHover() {
        folderJob?.cancel(); pendingFolder = null; folderTarget = null
    }

    private fun handleEdge(p: Offset) {
        // turn the page when the finger is near an edge, or when a dragged icon touches it
        // (iOS-like; the old 20dp finger-only zone made it hard to reach)
        // on wide screens the layout is centred, so its edges are where pages turn
        val side = (l.metrics?.side?.value ?: 0f) * density
        val zone = side + 24 * density
        val w = l.glass.screenW
        val icon = item !is WidgetItem
        val left = p.x - grab.x
        val right = left + visualSize.width
        val dir = when {
            p.x < zone || (icon && left < side + 12 * density) -> -1
            p.x > w - zone || (icon && right > w - side - 12 * density) -> 1
            else -> 0
        }
        if (dir == 0) { edgeJob?.cancel(); edgeJob = null; edgeDir = 0; return }
        if (edgeJob?.isActive == true && edgeDir == dir) return
        edgeDir = dir
        edgeJob?.cancel()
        edgeJob = l.uiScope.launch {
            var first = true
            while (true) {
                delay(if (first) 380 else 750)
                first = false
                val pager = l.pager ?: break
                val cur = pager.currentPage
                val firstHome = l.todayOffset
                val lastHome = firstHome + l.visiblePages.size - 1
                val target = cur + dir
                val toToday = target == 0 && l.todayOffset == 1 && item is WidgetItem
                if (target < firstHome && !toToday) break
                if (target > lastHome) {
                    val curPage = l.pageAt(cur) ?: break
                    if (curPage.items.none { it.id != item?.id }) break
                    l.store.pages.add(l.store.pages.indexOf(curPage) + 1, PageModel(newId(), emptyList()))
                    delay(48) // let the pager pick up the new page count
                }
                pager.animateScrollToPage(target)
                move(pos)
            }
        }
    }

    fun end() {
        val dragged = item ?: return
        // released before a pending move ran (e.g. straight onto an empty cell): do it now
        if (moveJob?.isActive == true && folderTarget == null && pendingFolder == null) pendingAction?.invoke()
        edgeJob?.cancel(); moveJob?.cancel(); folderJob?.cancel()
        // released right on top of an icon: make the folder even if the hover hadn't settled yet
        val ft = folderTarget ?: pendingFolder
        pendingMove = null; pendingFolder = null
        if (folderSource == null && ft != null && dragged is AppItem) {
            val container = l.store.findContainer(ft)
            val target = container?.firstOrNull { it.id == ft }
            l.store.detach(dragged.id)
            when (target) {
                is AppItem -> l.store.replace(target, FolderItem(newId(), folderName(target.key, dragged.key), listOf(target.key, dragged.key)))
                is FolderItem -> if (dragged.key !in target.apps) target.apps.add(dragged.key)
                else -> {}
            }
            releaseTarget = itemCoords[ft]?.takeIf { it.isAttached }?.positionInWindow()
            folderTarget = null
            l.store.save()
            releasing = true
            return
        }
        if (folderSource == null && l.store.findContainer(dragged.id) == null) {
            // dropped somewhere that never accepted it (e.g. still over the App Library) → place on current/last page
            val page = l.dropPage(dragged)
            if (page != null) {
                page.items.add(dragged)
                l.store.reflowOverflow(l.store.pages.indexOf(page))
            } else l.store.addToHome(dragged)
        }
        folderTarget = null
        releaseTarget = itemCoords[dragged.id]?.takeIf { it.isAttached }?.positionInWindow()
        l.store.save()
        releasing = true
    }

    /** Called by the drag overlay when the drop animation has finished. */
    fun finish() {
        item = null
        releasing = false
        releaseTarget = null
        folderSource = null
    }

    private fun folderName(a: AppKey, b: AppKey): String {
        val ca = l.app(a)?.category
        val cb = l.app(b)?.category
        val c = if (ca == cb) ca else ca ?: cb
        return when (c) {
            null, Categories.OTHER -> tr("Folder")
            Categories.PRODUCTIVITY -> tr("Productivity")
            Categories.INFO -> tr("Reading")
            Categories.SHOPPING -> tr("Shopping")
            Categories.HEALTH -> tr("Health")
            else -> c
        }
    }
}
