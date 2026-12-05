package com.fruitlauncher.ui

import android.content.ComponentName
import android.content.Intent
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import com.fruitlauncher.data.AppItem
import com.fruitlauncher.data.AppKey
import com.fruitlauncher.data.FolderItem
import com.fruitlauncher.data.HomeItem
import kotlin.math.roundToInt

/**
 * Receiving side of Launcher3's GestureNavContract (no root needed).
 *
 * When a third-party launcher is the default home, the recents provider (Trebuchet / Quickstep)
 * adds a bundle to the HOME intent it sends at the end of a swipe-up-to-home gesture. Replying
 * with the app icon's screen rect, plus a surface that shows the icon, makes the closing app
 * window shrink into its icon. With no reply, the window falls back to shrinking toward the center.
 */
class GestureNavContract private constructor(
    val component: ComponentName,
    val user: UserHandle,
    private val callback: Message,
) {
    fun sendEndPosition(rect: RectF, surface: SurfaceControl?, onFinish: Message) {
        val data = Bundle().apply {
            putParcelable(EXTRA_ICON_POSITION, rect)
            putParcelable(EXTRA_ICON_SURFACE, surface)
            putParcelable(EXTRA_ON_FINISH_CALLBACK, onFinish)
        }
        val src = callback
        val msg = Message.obtain().apply { copyFrom(src); setData(data) }
        runCatching { callback.replyTo.send(msg) }.onFailure { Log.w(TAG, "send failed", it) }
    }

    companion object {
        const val TAG = "GyumolcsGesture"
        private const val EXTRA_GESTURE_CONTRACT = "gesture_nav_contract_v1"
        private const val EXTRA_ICON_POSITION = "gesture_nav_contract_icon_position"
        private const val EXTRA_ICON_SURFACE = "gesture_nav_contract_surface_control"
        private const val EXTRA_REMOTE_CALLBACK = "android.intent.extra.REMOTE_CALLBACK"
        private const val EXTRA_ON_FINISH_CALLBACK = "gesture_nav_contract_finish_callback"

        @Suppress("DEPRECATION")
        fun from(intent: Intent): GestureNavContract? = runCatching {
            val extras = intent.getBundleExtra(EXTRA_GESTURE_CONTRACT) ?: return null
            intent.removeExtra(EXTRA_GESTURE_CONTRACT)
            val cn = extras.getParcelable<ComponentName>(Intent.EXTRA_COMPONENT_NAME)
            val user = extras.getParcelable<UserHandle>(Intent.EXTRA_USER)
            val cb = extras.getParcelable<Message>(EXTRA_REMOTE_CALLBACK)
            if (cn != null && user != null && cb?.replyTo != null) GestureNavContract(cn, user, cb) else null
        }.onFailure { Log.w(TAG, "bad contract", it) }.getOrNull()
    }
}

/** Places a floating copy of the target icon and answers the contract. */
class HomeGestureAnimator(private val l: Launcher) : SurfaceHolder.Callback, Handler.Callback {
    /** Home item whose real icon is hidden while the window lands on its floating copy. */
    var hiddenId by mutableStateOf<String?>(null)
        private set

    private val handler = Handler(Looper.getMainLooper(), this)
    private val messenger = Messenger(handler)
    private var surfaceView: SurfaceView? = null
    private var pending: Pending? = null
    private var generation = 0

    private class Pending(val contract: GestureNavContract, val rect: RectF, val bitmap: android.graphics.Bitmap?)

    fun handle(c: GestureNavContract) {
        close()
        val target = findTarget(c)
        if (target == null) {
            Log.d(TAG, "no icon on this page for ${c.component.packageName}")
            return
        }
        val (item, r) = target
        val rect = RectF(r.left, r.top, r.right, r.bottom)
        generation++
        handler.sendMessageDelayed(handler.obtainMessage(MSG_TIMEOUT, generation, 0), 2500)

        val app = (item as? AppItem)?.let { l.app(it.key) }
        if (app == null) {
            // folder: the window lands on the folder tile, which stays visible
            c.sendEndPosition(rect, null, finishMessage())
            return
        }
        val px = rect.width().roundToInt()
        val bmp = l.repo.cachedIcon(app, px)?.asAndroidBitmap()
        // answer right away so the spring heads for the icon from the start; the surface
        // carrying the icon follows once it exists (the provider just retargets)
        c.sendEndPosition(rect, null, finishMessage())
        pending = Pending(c, rect, bmp)
        hiddenId = item.id

        val sv = SurfaceView(l.activity).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            holder.addCallback(this@HomeGestureAnimator)
        }
        val lp = FrameLayout.LayoutParams(px, rect.height().roundToInt()).apply {
            leftMargin = rect.left.roundToInt()
            topMargin = rect.top.roundToInt()
        }
        (l.activity.window.decorView as ViewGroup).addView(sv, lp)
        surfaceView = sv
    }

    private fun finishMessage(): Message = Message.obtain().apply {
        what = MSG_FINISHED
        arg1 = generation
        replyTo = messenger
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val p = pending ?: return
        pending = null
        draw(holder, p.bitmap)
        p.contract.sendEndPosition(p.rect, surfaceView?.surfaceControl, finishMessage())
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {}

    private fun draw(holder: SurfaceHolder, bmp: android.graphics.Bitmap?) {
        val c = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: return
        try {
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            if (bmp != null) {
                val dst = android.graphics.Rect(0, 0, c.width, c.height)
                c.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        } finally {
            holder.unlockCanvasAndPost(c)
        }
    }

    override fun handleMessage(msg: Message): Boolean {
        if (msg.what == MSG_FINISHED || msg.what == MSG_TIMEOUT) {
            if (msg.arg1 == generation) close()
            return true
        }
        return false
    }

    fun close() {
        handler.removeMessages(MSG_TIMEOUT)
        pending = null
        hiddenId = null
        surfaceView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        surfaceView = null
    }

    /** Matching app (or folder holding it) on the visible Home Screen page or in the dock. */
    private fun findTarget(c: GestureNavContract): Pair<HomeItem, androidx.compose.ui.geometry.Rect>? {
        val page = l.currentPage() ?: return null
        val pager = l.pager
        if (pager != null && (pager.isScrollInProgress || kotlin.math.abs(pager.currentPageOffsetFraction) > 0.01f)) return null
        val serial = l.activity.getSystemService(UserManager::class.java).getSerialNumberForUser(c.user)
        val pkg = c.component.packageName
        val cls = c.component.className
        fun exact(k: AppKey) = k.pkg == pkg && k.cls == cls && k.user == serial
        fun loose(k: AppKey) = k.pkg == pkg && k.user == serial
        val items = l.store.dock + page.items
        val item = items.firstOrNull { it is AppItem && exact(it.key) }
            ?: items.firstOrNull { it is AppItem && loose(it.key) }
            ?: items.firstOrNull { it is FolderItem && it.apps.any(::exact) }
            ?: items.firstOrNull { it is FolderItem && it.apps.any(::loose) }
            ?: return null
        val r = l.drag.itemCoords[item.id].windowRect() ?: return null
        val m = l.metrics ?: return null
        val d = l.activity.resources.displayMetrics.density
        if (r.width < 4 || r.height < 4 || r.right <= 0 || r.left >= m.screenW.value * d) return null
        return item to r
    }

    private companion object {
        const val TAG = GestureNavContract.TAG
        const val MSG_FINISHED = 1
        const val MSG_TIMEOUT = 2
    }
}
