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
import com.fruitlauncher.ui.Launcher
import com.fruitlauncher.ui.LauncherRoot
import com.fruitlauncher.ui.Sheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)!!.use { input ->
                        Wallpapers.customFile(this@MainActivity).outputStream().use { input.copyTo(it) }
                    }
                }.isSuccess
            }
            if (ok) {
                launcher.settings.customWallpaper = true
                reloadWallpaper()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        launcher = Launcher(this, lifecycleScope)
        motion = MotionLight(this, launcher.glass)

        // A launcher must never finish on Back.
        onBackPressedDispatcher.addCallback(this) { }

        val bounds = windowManager.currentWindowMetrics.bounds
        launcher.glass.screenW = bounds.width().toFloat()
        launcher.glass.screenH = bounds.height().toFloat()
        reloadWallpaper()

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
            val alreadyOnHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0
            launcher.onHomePressed(alreadyOnHome)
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

    override fun onResume() {
        super.onResume()
        updateMotion()
        refreshWeather()
    }

    override fun onPause() {
        super.onPause()
        motion.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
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

    fun pickWallpaper() = photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    fun reloadWallpaper() {
        wallpaperJob?.cancel()
        val s = launcher.settings
        val w = launcher.glass.screenW.toInt()
        val h = launcher.glass.screenH.toInt()
        wallpaperJob = lifecycleScope.launch {
            val wp = withContext(Dispatchers.Default) { Wallpapers.load(this@MainActivity, s.wallpaperPreset, s.customWallpaper, w, h) }
            launcher.glass.wallpaper = wp
            WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = wp.luminance > 0.72f
            if (s.applyToSystem) applySystemWallpaper()
        }
    }

    fun applySystemWallpaper() {
        val wp = launcher.glass.wallpaper ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                WallpaperManager.getInstance(this@MainActivity)
                    .setBitmap(wp.sharp.asAndroidBitmap(), null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
            }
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
