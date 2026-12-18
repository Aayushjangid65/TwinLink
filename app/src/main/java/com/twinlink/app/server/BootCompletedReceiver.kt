package com.twinlink.app.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val validActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
        if (intent.action !in validActions) return

        val pendingResult = goAsync()
        val app = context.applicationContext as TwinLinkApp

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                val signedIn = app.container.authRepository.currentUser != null
                if (mode == DeviceMode.SERVER && signedIn) {
                    ServerForegroundService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
