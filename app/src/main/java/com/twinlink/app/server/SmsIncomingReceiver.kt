package com.twinlink.app.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsIncomingReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val bundle = intent.extras ?: return
        val pdus = bundle.get("pdus") as? Array<*> ?: return
        val format = bundle.getString("format")

        val pendingResult = goAsync()
        val app = context.applicationContext as TwinLinkApp

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                if (mode != DeviceMode.SERVER) return@launch
                if (app.container.authRepository.currentUser == null) return@launch

                val messagesBySender = linkedMapOf<String, StringBuilder>()
                var latestTimestamp = System.currentTimeMillis()

                for (pdu in pdus) {
                    val bytes = pdu as? ByteArray ?: continue
                    val sms = SmsMessage.createFromPdu(bytes, format) ?: continue
                    val sender = sms.displayOriginatingAddress.orEmpty().trim()
                    val bodyPart = sms.displayMessageBody.orEmpty()
                    latestTimestamp = sms.timestampMillis.takeIf { it > 0L } ?: latestTimestamp
                    messagesBySender.getOrPut(sender) { StringBuilder() }.append(bodyPart)
                }

                val subId = bundle.getInt("subscription", -1)
                messagesBySender.forEach { (sender, fullBody) ->
                    app.container.smsSyncManager.uploadSingleIncomingSms(
                        address = sender,
                        body = fullBody.toString(),
                        timestamp = latestTimestamp,
                        subscriptionId = subId
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
