package com.fruitlauncher

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateMapOf

/** Global badge counts (package name → count), fed by [BadgeService]. */
object Badges {
    val counts = mutableStateMapOf<String, Int>()

    fun hasAccess(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(ctx, BadgeService::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }
}

/** Counts clearable, non-summary notifications per app, like iOS app badges. */
class BadgeService : NotificationListenerService() {
    override fun onListenerConnected() = recount()
    override fun onListenerDisconnected() { Badges.counts.clear() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = recount()

    private fun recount() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val m = HashMap<String, Int>()
        for (n in active) {
            if (n.isOngoing || !n.isClearable) continue
            if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
            val num = n.notification.number.takeIf { it > 0 } ?: 1
            m[n.packageName] = (m[n.packageName] ?: 0) + num
        }
        Badges.counts.keys.retainAll(m.keys)
        Badges.counts.putAll(m)
    }
}
