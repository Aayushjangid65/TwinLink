package com.twinlink.app.viewer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.twinlink.app.R
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class HotspotAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as TwinLinkApp
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val active = app.container.userPreferencesRepository.lastKnownHotspotActiveOnce()
                appWidgetIds.forEach { id ->
                    updateAppWidget(context, appWidgetManager, id, active)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val turnOn = when (intent.action) {
            ACTION_WIDGET_HOTSPOT_ON -> true
            ACTION_WIDGET_HOTSPOT_OFF -> false
            else -> return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as TwinLinkApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                if (mode == DeviceMode.VIEWER && app.container.authRepository.currentUser != null) {
                    val timerMins = app.container.userPreferencesRepository.hotspotTimerMinutesFlow.first()
                    app.container.twinLinkRepository.sendHotspotCommand(turnOn, timerMins)
                    app.container.userPreferencesRepository.setLastKnownHotspotActive(turnOn)
                    refreshAllWidgets(context, turnOn)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_HOTSPOT_ON = "com.twinlink.app.WIDGET_HOTSPOT_ON"
        const val ACTION_WIDGET_HOTSPOT_OFF = "com.twinlink.app.WIDGET_HOTSPOT_OFF"

        fun refreshAllWidgets(context: Context, active: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HotspotAppWidgetProvider::class.java))
            ids.forEach { updateAppWidget(context, manager, it, active) }
        }

        private fun updateAppWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            active: Boolean
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_hotspot)
            views.setTextViewText(
                R.id.widget_status_text,
                if (active) "A30s Hotspot: ON" else "A30s Hotspot: OFF"
            )

            val onIntent = Intent(context, HotspotAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_HOTSPOT_ON
            }
            val offIntent = Intent(context, HotspotAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_HOTSPOT_OFF
            }

            views.setOnClickPendingIntent(
                R.id.widget_btn_on,
                PendingIntent.getBroadcast(
                    context, 201, onIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_off,
                PendingIntent.getBroadcast(
                    context, 202, offIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )

            manager.updateAppWidget(widgetId, views)
        }
    }
}
