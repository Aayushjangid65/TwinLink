package com.twinlink.app.server

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.data.model.MirroredNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TwinLinkNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        if (item.packageName == packageName) return
        if ((item.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = item.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(item.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(item.packageName)

        val app = applicationContext as TwinLinkApp
        scope.launch {
            val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
            if (mode != DeviceMode.SERVER || app.container.authRepository.currentUser == null) return@launch

            val entry = MirroredNotification(
                id = "${item.packageName}_${item.postTime}".replace(".", "_"),
                appName = appLabel,
                packageName = item.packageName,
                title = title,
                text = text,
                timestamp = item.postTime
            )
            runCatching { app.container.twinLinkRepository.upsertMirroredNotification(entry) }
        }
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val expected = ComponentName(context, TwinLinkNotificationListenerService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
