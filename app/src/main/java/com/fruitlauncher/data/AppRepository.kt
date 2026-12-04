package com.fruitlauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

@Stable
class AppRepository(private val ctx: Context, private val scope: CoroutineScope, private val settings: LauncherSettings) {
    val launcherApps: LauncherApps = ctx.getSystemService(LauncherApps::class.java)
    private val userManager: UserManager = ctx.getSystemService(UserManager::class.java)

    var apps by mutableStateOf<List<AppInfo>>(emptyList())
        private set
    var byKey: Map<AppKey, AppInfo> = emptyMap()
        private set
    var loaded by mutableStateOf(false)
        private set

    /** Bumped whenever cached icons become invalid (style / tint / package update). */
    var iconVersion by mutableIntStateOf(0)
        private set

    /** Packages installed since the last load (consumed by the layout to add new apps). */
    var onAppsChanged: ((List<AppInfo>) -> Unit)? = null

    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private var loadJob: Job? = null
    var iconStyle: IconFactory.Style = IconFactory.Style(IconStyle.Default, 0, false)
        private set

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) {
            invalidateIcons(); reload()
        }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {}
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = reload()
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = reload()
    }

    fun start() {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    fun stop() = launcherApps.unregisterCallback(callback)

    fun setStyle(style: IconFactory.Style) {
        if (style == iconStyle) return
        iconStyle = style
        invalidateIcons()
    }

    fun invalidateIcons() {
        cache.evictAll()
        iconVersion++
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = scope.launch(Dispatchers.IO) {
            val collator = Collator.getInstance()
            val own = ctx.packageName
            val list = ArrayList<AppInfo>()
            for (user in userManager.userProfiles) {
                val serial = userManager.getSerialNumberForUser(user)
                val isWork = user != android.os.Process.myUserHandle()
                for (lai in launcherApps.getActivityList(null, user)) {
                    val cn = lai.componentName
                    // our own HOME activity is not a LAUNCHER activity; the settings alias is kept on purpose
                    val ai = lai.applicationInfo
                    list += AppInfo(
                        key = AppKey(cn.packageName, cn.className, serial),
                        label = lai.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName },
                        component = cn,
                        user = user,
                        category = if (cn.packageName == own) "Utilities" else Categories.of(ai),
                        installTime = runCatching { ctx.packageManager.getPackageInfo(cn.packageName, 0).firstInstallTime }.getOrDefault(0L),
                        isWork = isWork,
                        info = lai,
                    )
                }
            }
            list.sortWith { a, b -> collator.compare(a.label, b.label) }
            withContext(Dispatchers.Main) {
                apps = list
                byKey = list.associateBy { it.key }
                loaded = true
                onAppsChanged?.invoke(list)
            }
        }
    }

    // ---------------- icons ----------------

    private fun cacheKey(key: AppKey, size: Int) = "${key.flat()}@$size"

    fun cachedIcon(app: AppInfo, size: Int): ImageBitmap? = cache.get(cacheKey(app.key, size))

    suspend fun loadIcon(app: AppInfo, size: Int): ImageBitmap = withContext(Dispatchers.Default) {
        cache.get(cacheKey(app.key, size)) ?: run {
            val d = rawIcon(app)
            val bmp = IconFactory.render(d, size, iconStyle).asImageBitmap()
            cache.put(cacheKey(app.key, size), bmp)
            bmp
        }
    }

    /** Uncached render of an app icon in an explicit style (Customize previews). */
    suspend fun renderStyled(app: AppInfo, size: Int, style: IconFactory.Style): ImageBitmap = withContext(Dispatchers.Default) {
        IconFactory.render(rawIcon(app), size, style).asImageBitmap()
    }

    private fun rawIcon(app: AppInfo): Drawable {
        val dpi = ctx.resources.displayMetrics.densityDpi
        val d = runCatching { app.info.getIcon(dpi) }.getOrNull() ?: ctx.packageManager.defaultActivityIcon
        return if (app.isWork) ctx.packageManager.getUserBadgedIcon(d, app.user) else d
    }

    fun shortcutIcon(si: ShortcutInfo, size: Int): ImageBitmap? = runCatching {
        val d = launcherApps.getShortcutIconDrawable(si, ctx.resources.displayMetrics.densityDpi) ?: return null
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        b.asImageBitmap()
    }.getOrNull()

    // ---------------- actions ----------------

    fun launch(app: AppInfo, bounds: Rect?, opts: Bundle?) {
        settings.recordLaunch(app.key)
        runCatching { launcherApps.startMainActivity(app.component, app.user, bounds, opts) }
    }

    fun shortcuts(app: AppInfo): List<ShortcutInfo> = runCatching {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(app.component.packageName)
            .setActivity(app.component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        launcherApps.getShortcuts(q, app.user).orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .take(4)
    }.getOrDefault(emptyList())

    fun startShortcut(si: ShortcutInfo, bounds: Rect?, opts: Bundle?) {
        runCatching { launcherApps.startShortcut(si, bounds, opts) }
    }

    fun appInfo(app: AppInfo, bounds: Rect?) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, bounds, null) }
    }

    fun uninstall(app: AppInfo) {
        val i = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.component.packageName, null))
            .putExtra(Intent.EXTRA_USER, app.user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    fun isSystemApp(app: AppInfo) = (app.info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

    /** Resolves the default handler package for an intent, then finds its launcher activity. */
    fun findForIntent(intent: Intent): AppInfo? {
        val ri = runCatching { ctx.packageManager.resolveActivity(intent, 0) }.getOrNull() ?: return null
        val pkg = ri.activityInfo?.packageName ?: return null
        if (pkg == "android") return null // chooser
        return apps.firstOrNull { it.component.packageName == pkg && !it.isWork }
    }

    fun findPackage(pkg: String): AppInfo? = apps.firstOrNull { it.component.packageName == pkg && !it.isWork }

    fun component(key: AppKey): ComponentName = ComponentName(key.pkg, key.cls)
}
