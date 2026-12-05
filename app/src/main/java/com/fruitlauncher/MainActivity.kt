package com.fruitlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.fruitlauncher.glass.MotionLight
import com.fruitlauncher.glass.Wallpapers
import com.fruitlauncher.ui.GestureNavContract
import com.fruitlauncher.ui.Launcher
import com.fruitlauncher.ui.LauncherRoot
import com.fruitlauncher.ui.Sheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    lateinit var launcher: Launcher
        private set
    private lateinit var motion: MotionLight
    private var wallpaperJob: Job? = null

    private val locationPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshWeather(force = true) }
    private val calendarPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    private var photoCallback: ((android.graphics.Bitmap?) -> Unit)? = null
    private val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val cb = photoCallback ?: return@registerForActivityResult
        photoCallback = null
        if (uri == null) return@registerForActivityResult
        val w = launcher.glass.screenW.toInt()
        val h = launcher.glass.screenH.toInt()
        lifecycleScope.launch {
            cb(withContext(Dispatchers.IO) { Wallpapers.decodeUri(this@MainActivity, uri, w, h) })
        }
    }

    private val wm by lazy { WallpaperManager.getInstance(this) }
    /**
     * The wallpaper gets its own thread: on the shared pool it queued behind rendering every app
     * icon at startup, and the glass showed a flat fallback for seconds.
     */
    private val wallpaperDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "wallpaper").apply { priority = Thread.MAX_PRIORITY }
    }.asCoroutineDispatcher()
    /** System wallpaper id the glass bitmap was made from; a change means the user set a new one. */
    private var wallpaperId = Int.MIN_VALUE
    private var wallpaperReadable = false
    /** Wallpaper this launcher set, kept for the glass if the system pixels can't be read back. */
    private var ownWallpaper: Pair<Int, com.fruitlauncher.glass.WallpaperBitmaps>? = null
    /** Screen-sized wallpaper before zooming, so a zoom change only re-prepares it. */
    private var rawWallpaper: android.graphics.Bitmap? = null
    private var zoomJob: Job? = null
    private val colorsListener = WallpaperManager.OnColorsChangedListener { _, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) reloadWallpaper()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        launcher = Launcher(this, lifecycleScope)
        I18n.apply(launcher.settings.language)
        Wallpapers.zoom = launcher.settings.wallpaperZoom
        motion = MotionLight(this, launcher.glass)

        // A launcher must never finish on Back.
        onBackPressedDispatcher.addCallback(this) { }

        val bounds = windowManager.currentWindowMetrics.bounds
        launcher.glass.screenW = bounds.width().toFloat()
        launcher.glass.screenH = bounds.height().toFloat()
        reloadWallpaper()
        wm.addOnColorsChangedListener(colorsListener, android.os.Handler(mainLooper))
        window.decorView.post { centerWallpaper() }

        launcher.repo.onAppsChanged = { list -> onAppsLoaded(list) }
        launcher.repo.start()

        setContent { LauncherRoot(launcher) }
        handleIntent(intent, fromNewIntent = false)
    }

    private fun onAppsLoaded(list: List<com.fruitlauncher.data.AppInfo>) {
        if (list.isEmpty()) return
        val s = launcher.settings
        val store = launcher.store
        val known = s.knownApps
        val keys = list.mapTo(HashSet()) { it.key.flat() }
        if (!store.initialized) {
            if (!store.load()) {
                store.buildDefault(launcher.repo)
                s.knownApps = keys
                return
            }
        }
        val fresh = if (known.isEmpty()) emptyList() else list.filter { it.key.flat() !in known }
        store.sync(list, fresh, s.addNewAppsToHome)
        s.knownApps = keys
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, fromNewIntent = true)
    }

    private fun handleIntent(intent: Intent?, fromNewIntent: Boolean) {
        intent ?: return
        if (intent.component?.className?.endsWith("SettingsAlias") == true) {
            launcher.sheet = Sheet.Settings
            return
        }
        if (fromNewIntent && intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            // set by the recents provider (Trebuchet) when returning home with a swipe-up gesture
            val contract = GestureNavContract.from(intent)
            val alreadyOnHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0
            launcher.onHomePressed(alreadyOnHome && contract == null)
            if (contract != null) launcher.homeGesture.handle(contract)
        }
    }

    override fun onStart() {
        super.onStart()
        launcher.widgets.start()
    }

    override fun onStop() {
        super.onStop()
        launcher.widgets.stop()
        if (launcher.drag.active) launcher.drag.end()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // "System" language follows a system locale change
        I18n.apply(launcher.settings.language)
    }

    override fun onResume() {
        super.onResume()
        val id = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
        if (id != wallpaperId || Wallpapers.canReadSystem() != wallpaperReadable) reloadWallpaper()
        centerWallpaper()
        updateMotion()
        refreshWeather()
    }

    override fun onPause() {
        super.onPause()
        motion.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        wm.removeOnColorsChangedListener(colorsListener)
        launcher.repo.stop()
    }

    @Deprecated("AppWidgetHost still reports through onActivityResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        launcher.onActivityResult(requestCode, resultCode == RESULT_OK)
    }

    // ------------------------------------------------------------------ helpers used by the UI

    fun haptic() {
        window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    fun safeStart(i: Intent): Boolean = try {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    fun updateMotion() {
        if (launcher.settings.motionHighlights && !launcher.settings.reduceTransparency) motion.start() else motion.stop()
    }

    fun refreshWeather(force: Boolean = false) {
        lifecycleScope.launch { launcher.weather.refresh(force) }
    }

    fun requestLocation() {
        if (launcher.weather.hasPermission()) refreshWeather(force = true)
        else locationPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    fun requestCalendar() = calendarPerm.launch(Manifest.permission.READ_CALENDAR)

    fun pickPhoto(cb: (android.graphics.Bitmap?) -> Unit) {
        photoCallback = cb
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    /** Opens the "All files access" page so the launcher can read the system wallpaper. */
    fun requestWallpaperAccess() {
        safeStart(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:$packageName")))
    }

    /** The system draws the wallpaper behind the window; iOS has no parallax, so keep it centred. */
    private fun centerWallpaper() {
        val token = window.decorView.windowToken ?: return
        runCatching {
            wm.setWallpaperOffsetSteps(0f, 0f)
            wm.setWallpaperOffsets(token, 0.5f, 0.5f)
        }
    }

    /** Re-reads the system wallpaper for the glass (the window itself shows the real one). */
    fun reloadWallpaper() {
        wallpaperJob?.cancel()
        val w = launcher.glass.screenW.toInt()
        val h = launcher.glass.screenH.toInt()
        val id = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
        wallpaperId = id
        wallpaperReadable = Wallpapers.canReadSystem()
        wallpaperJob = lifecycleScope.launch {
            // instant: the blur cached for this wallpaper (only the small file, a few ms)
            if (launcher.glass.wallpaper == null) {
                withContext(wallpaperDispatcher) { Wallpapers.loadCache(this@MainActivity, id) }?.let { launcher.glass.wallpaper = it }
            }
            val own = ownWallpaper?.takeIf { it.first == id }?.second
            // right after a wallpaper change the system may still be writing the file: retry a few
            // times (keeping the current blur) before falling back to the colour stand-in
            val readable = Wallpapers.canReadSystem() && wm.wallpaperInfo == null
            var sys: com.fruitlauncher.glass.WallpaperBitmaps? = null
            for (attempt in 0 until (if (readable) 4 else 1)) {
                if (attempt > 0) kotlinx.coroutines.delay(700L * attempt)
                sys = withContext(wallpaperDispatcher) {
                    Wallpapers.loadSystem(this@MainActivity, w, h)?.let { raw ->
                        rawWallpaper = raw
                        Wallpapers.prepare(raw).also { Wallpapers.saveCache(this@MainActivity, id, it) }
                    }
                }
                if (sys != null) break
            }
            val wp = sys ?: own ?: withContext(wallpaperDispatcher) { Wallpapers.prepare(Wallpapers.fromSystemColors(this@MainActivity, w, h)) }
            launcher.glass.wallpaper = wp
            WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = wp.luminance > 0.72f
        }
    }

    /** Wallpaper zoom slider: re-prepares the glass/blur copy at the new zoom (debounced). */
    fun setWallpaperZoom(z: Float) {
        Wallpapers.zoom = z
        val raw = rawWallpaper ?: return reloadWallpaper()
        zoomJob?.cancel()
        zoomJob = lifecycleScope.launch {
            kotlinx.coroutines.delay(60)
            val wp = withContext(wallpaperDispatcher) { Wallpapers.prepare(raw) }
            launcher.glass.wallpaper = wp
            withContext(wallpaperDispatcher) { Wallpapers.saveCache(this@MainActivity, wallpaperId, wp) }
        }
    }

    /** Wallpaper chosen in the launcher becomes the system home + lock screen wallpaper. */
    fun setSystemWallpaper(bmp: android.graphics.Bitmap, prepared: com.fruitlauncher.glass.WallpaperBitmaps?) {
        wallpaperJob?.cancel()
        lifecycleScope.launch {
            rawWallpaper = bmp
            val wp = prepared ?: withContext(Dispatchers.Default) { Wallpapers.prepare(bmp) }
            launcher.glass.wallpaper = wp
            val id = withContext(Dispatchers.IO) {
                runCatching {
                    wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                }.onFailure { android.util.Log.w("GyumolcsWallpaper", "setBitmap failed", it) }.getOrDefault(-1)
            }
            ownWallpaper = id to wp
            wallpaperId = id
            // give the system a moment to draw the new wallpaper before the launcher stops covering it
            kotlinx.coroutines.delay(450)
            launcher.wallApplying = false
        }
    }

    @SuppressLint("WrongConstant")
    fun expandNotifications() {
        runCatching {
            val sb = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        }
    }

    fun isDefaultHome(): Boolean {
        val rm = getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleHeld(RoleManager.ROLE_HOME)
    }

    fun requestHomeRole() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
            roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } else safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun openNotificationAccess() {
        safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}
