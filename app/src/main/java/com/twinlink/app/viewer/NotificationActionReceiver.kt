package com.twinlink.app.viewer

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        if (notifId != -1) {
            NotificationManagerCompat.from(context).cancel(notifId)
        }

        when (intent.action) {
            ACTION_COPY_OTP -> {
                val otp = intent.getStringExtra(EXTRA_OTP_CODE).orEmpty()
                if (otp.isNotBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("OTP Code", otp))
                    Toast.makeText(context, "Copied OTP: $otp", Toast.LENGTH_SHORT).show()
                }
            }

            ACTION_QUICK_CALL_BACK -> {
                val number = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty()
                if (number.isBlank()) return
                val pendingResult = goAsync()
                val app = context.applicationContext as TwinLinkApp
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                        if (mode == DeviceMode.VIEWER && app.container.authRepository.currentUser != null) {
                            app.container.twinLinkRepository.sendCallBackCommand(number)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
                Toast.makeText(context, "Calling back via A30s...", Toast.LENGTH_SHORT).show()
            }

            ACTION_QUICK_REPLY_LATER -> {
                val number = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty()
                if (number.isBlank()) return
                val customBody = intent.getStringExtra(EXTRA_SMS_BODY)?.takeIf { it.isNotBlank() }
                    ?: "I'll call you back shortly."
                val pendingResult = goAsync()
                val app = context.applicationContext as TwinLinkApp
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                        if (mode == DeviceMode.VIEWER && app.container.authRepository.currentUser != null) {
                            app.container.twinLinkRepository.sendSmsCommand(
                                targetNumber = number,
                                smsText = customBody
                            )
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
                Toast.makeText(context, "Sent quick SMS via A30s", Toast.LENGTH_SHORT).show()
            }

            ACTION_SILENCE_RINGER -> {
                val pendingResult = goAsync()
                val app = context.applicationContext as TwinLinkApp
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                        if (mode == DeviceMode.VIEWER && app.container.authRepository.currentUser != null) {
                            app.container.twinLinkRepository.sendSilenceRingerCommand()
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
                Toast.makeText(context, "Silencing A30s ringer...", Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val ACTION_COPY_OTP = "com.twinlink.app.ACTION_COPY_OTP"
        const val ACTION_QUICK_CALL_BACK = "com.twinlink.app.ACTION_QUICK_CALL_BACK"
        const val ACTION_QUICK_REPLY_LATER = "com.twinlink.app.ACTION_QUICK_REPLY_LATER"
        const val ACTION_SILENCE_RINGER = "com.twinlink.app.ACTION_SILENCE_RINGER"
        const val EXTRA_OTP_CODE = "extra_otp_code"
        const val EXTRA_PHONE_NUMBER = "extra_phone_number"
        const val EXTRA_SMS_BODY = "extra_sms_body"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
