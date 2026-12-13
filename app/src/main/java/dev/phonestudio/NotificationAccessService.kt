package dev.phonestudio

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NotificationEntry(
    val key: String,
    val appName: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val contentIntent: PendingIntent?
)

object NotificationStore {
    const val ACTION_CHANGED = "dev.phonestudio.NOTIFICATIONS_CHANGED"
    private val entries = LinkedHashMap<String, NotificationEntry>()

    @Synchronized
    fun snapshot(): List<NotificationEntry> = entries.values.sortedByDescending { it.postedAt }

    @Synchronized
    fun replace(notifications: Array<StatusBarNotification>, context: Context) {
        entries.clear()
        notifications.forEach { put(it, context) }
    }

    @Synchronized
    fun put(sbn: StatusBarNotification, context: Context) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: sbn.notification.tickerText)?.toString().orEmpty()
        val appName = try {
            val appInfo = context.packageManager.getApplicationInfo(sbn.packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            sbn.packageName
        }
        entries[sbn.key] = NotificationEntry(
            sbn.key, appName, title, text, sbn.postTime, sbn.notification.contentIntent
        )
    }

    @Synchronized
    fun remove(key: String) {
        entries.remove(key)
    }

    fun notifyChanged(context: Context) {
        context.sendBroadcast(Intent(ACTION_CHANGED).setPackage(context.packageName))
    }
}

class NotificationAccessService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationStore.replace(activeNotifications ?: emptyArray(), this)
        NotificationStore.notifyChanged(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        NotificationStore.put(sbn, this)
        NotificationStore.notifyChanged(this)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationStore.remove(sbn.key)
        NotificationStore.notifyChanged(this)
    }

    override fun onListenerDisconnected() {
        NotificationStore.replace(emptyArray(), this)
        NotificationStore.notifyChanged(this)
        super.onListenerDisconnected()
    }

    companion object {
        fun hasAccess(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val component = ComponentName(context, NotificationAccessService::class.java)
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it) == component
            }
        }
    }
}
