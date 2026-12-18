package com.twinlink.app.fcm

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.server.ServerForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TwinLinkMessagingService : FirebaseMessagingService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as TwinLinkApp
        scope.launch {
            val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
            if (app.container.authRepository.currentUser != null && mode != DeviceMode.UNSET) {
                runCatching {
                    app.container.twinLinkRepository.saveFcmToken(token, mode.name)
                }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val app = applicationContext as TwinLinkApp
        scope.launch {
            val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
            if (mode == DeviceMode.SERVER && app.container.authRepository.currentUser != null) {
                ServerForegroundService.start(applicationContext)
            }
        }
    }
}
