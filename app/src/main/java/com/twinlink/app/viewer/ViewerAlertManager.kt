package com.twinlink.app.viewer

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.twinlink.app.MainActivity
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.CallDirection
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ViewerAlertManager(
    private val context: Context,
    private val repository: TwinLinkRepository,
    private val preferencesRepository: UserPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var smsMonitorJob: Job? = null
    private var callMonitorJob: Job? = null
    private var notifMirrorJob: Job? = null
    private var statusSyncJob: Job? = null
    private var wasLowBatteryAlerted = false
    private var wasCriticalBatteryAlerted = false
    private var wasFullChargeAlerted = false
    private var lastSimAlertNotified = ""

    fun startMonitoring() {
        if (smsMonitorJob?.isActive == true) return

        smsMonitorJob = scope.launch {
            var initialized = false
            var lastAlertedTs = preferencesRepository.getLastAlertedSmsTimestamp()

            repository.observeSmsMessages(limit = 30).collectLatest { messages ->
                val incoming = messages.filter { !it.isOutgoing }
                val newest = incoming.maxByOrNull { it.timestamp } ?: return@collectLatest

                if (!initialized) {
                    initialized = true
                    if (lastAlertedTs == 0L) {
                        lastAlertedTs = newest.timestamp
                        preferencesRepository.setLastAlertedSmsTimestamp(lastAlertedTs)
                        return@collectLatest
                    }
                }

                if (newest.timestamp > lastAlertedTs) {
                    lastAlertedTs = newest.timestamp
                    preferencesRepository.setLastAlertedSmsTimestamp(lastAlertedTs)
                    val detectedOtp = OtpExtractor.extractOtp(newest.body)
                    val vipList = preferencesRepository.vipContactsFlow.first()
                    val isVip = UserPreferencesRepository.isVipMatch(vipList, newest.contactName, newest.address)
                    val quiet = isQuietNow()
                    if (!quiet || detectedOtp != null || isVip) {
                        val simBadge = if (newest.simSlot.isNotBlank()) " (${newest.simSlot})" else ""
                        val vipPrefix = if (isVip) "★ VIP: " else ""
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_SMS,
                            notificationId = (newest.timestamp % Int.MAX_VALUE).toInt(),
                            title = "${vipPrefix}New SMS from ${newest.displaySender}$simBadge",
                            body = newest.body,
                            otpCode = detectedOtp
                        )
                    }
                }
            }
        }

        callMonitorJob = scope.launch {
            var initialized = false
            var lastAlertedTs = preferencesRepository.getLastAlertedMissedCallTimestamp()

            repository.observeCallLogs(limit = 30).collectLatest { calls ->
                val missed = calls.filter { it.direction == CallDirection.MISSED }
                val newest = missed.maxByOrNull { it.timestamp } ?: return@collectLatest

                if (!initialized) {
                    initialized = true
                    if (lastAlertedTs == 0L) {
                        lastAlertedTs = newest.timestamp
                        preferencesRepository.setLastAlertedMissedCallTimestamp(lastAlertedTs)
                        return@collectLatest
                    }
                }

                if (newest.timestamp > lastAlertedTs) {
                    lastAlertedTs = newest.timestamp
                    preferencesRepository.setLastAlertedMissedCallTimestamp(lastAlertedTs)
                    val vipList = preferencesRepository.vipContactsFlow.first()
                    val isVip = UserPreferencesRepository.isVipMatch(vipList, newest.contactName, newest.number)
                    val templates = preferencesRepository.quickReplyTemplatesFlow.first()
                    val defaultReply = templates.firstOrNull() ?: "I'll call you back shortly."
                    val simBadge = if (newest.simSlot.isNotBlank()) " (${newest.simSlot})" else ""
                    val vipPrefix = if (isVip) "★ VIP: " else ""
                    showNotification(
                        channelId = TwinLinkApp.CHANNEL_VIEWER_MISSED_CALL,
                        notificationId = ((newest.timestamp % 100_000L) + 50_000L).toInt(),
                        title = "${vipPrefix}Missed call on A30s$simBadge",
                        body = "Missed call from ${newest.displayName}",
                        missedCallNumber = newest.number.takeIf { it.isNotBlank() },
                        quickReplyText = defaultReply
                    )
                }
            }
        }

        notifMirrorJob = scope.launch {
            var initialized = false
            var lastAlertedTs = preferencesRepository.getLastAlertedNotifTimestamp()

            repository.observeMirroredNotifications(limit = 20).collectLatest { items ->
                val newest = items.maxByOrNull { it.timestamp } ?: return@collectLatest

                if (!initialized) {
                    initialized = true
                    if (lastAlertedTs == 0L) {
                        lastAlertedTs = newest.timestamp
                        preferencesRepository.setLastAlertedNotifTimestamp(lastAlertedTs)
                        return@collectLatest
                    }
                }

                if (newest.timestamp > lastAlertedTs) {
                    lastAlertedTs = newest.timestamp
                    preferencesRepository.setLastAlertedNotifTimestamp(lastAlertedTs)
                    if (!isQuietNow()) {
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_MIRROR,
                            notificationId = ((newest.timestamp % 100_000L) + 150_000L).toInt(),
                            title = "[A30s ${newest.appName}] ${newest.title}",
                            body = newest.text
                        )
                    }
                }
            }
        }

        statusSyncJob = scope.launch {
            repository.observeDeviceStatus().collectLatest { status ->
                val current = status ?: return@collectLatest
                current.hotspotActive?.let { active ->
                    preferencesRepository.setLastKnownHotspotActive(active)
                    HotspotAppWidgetProvider.refreshAllWidgets(context, active)
                }

                // Live incoming call ringing alert on A34
                if (current.incomingCallActive) {
                    val lastCallTs = preferencesRepository.getLastAlertedIncomingCallTimestamp()
                    if (current.incomingCallStartedAt > lastCallTs) {
                        preferencesRepository.setLastAlertedIncomingCallTimestamp(current.incomingCallStartedAt)
                        val callerLabel = current.incomingCallerName.ifBlank {
                            current.incomingCallerNumber.ifBlank { "Incoming Caller" }
                        }
                        val vipList = preferencesRepository.vipContactsFlow.first()
                        val isVip = UserPreferencesRepository.isVipMatch(vipList, current.incomingCallerName, current.incomingCallerNumber)
                        val templates = preferencesRepository.quickReplyTemplatesFlow.first()
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_CALL_RINGING,
                            notificationId = LIVE_RINGING_NOTIF_ID,
                            title = if (isVip) "★ VIP Ringing Now" else "A30s Ringing Now",
                            body = "Incoming call from $callerLabel${if (current.incomingCallSim.isNotBlank()) " (${current.incomingCallSim})" else ""}",
                            liveRingingNumber = current.incomingCallerNumber,
                            quickReplyText = templates.firstOrNull() ?: "I'll call you back shortly."
                        )
                    }
                } else {
                    NotificationManagerCompat.from(context).cancel(LIVE_RINGING_NOTIF_ID)
                }

                // SIM removal / swap security alert
                if (current.simStateAlert.isNotBlank() && current.simStateAlert != lastSimAlertNotified) {
                    lastSimAlertNotified = current.simStateAlert
                    showNotification(
                        channelId = TwinLinkApp.CHANNEL_VIEWER_BATTERY,
                        notificationId = SIM_ALERT_NOTIF_ID,
                        title = "SIM Security Alert on A30s",
                        body = current.simStateAlert
                    )
                } else if (current.simStateAlert.isBlank()) {
                    lastSimAlertNotified = ""
                }

                // Battery <=5% Last-Gasp Ping, <20% low, and 100% charged alerts
                val pct = current.batteryPercent
                if (pct in 1..5 && !current.isCharging) {
                    if (!wasCriticalBatteryAlerted) {
                        wasCriticalBatteryAlerted = true
                        val locHint = current.lastLocationText.ifBlank { "Coordinates synced" }
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_BATTERY,
                            notificationId = BATTERY_CRITICAL_NOTIF_ID,
                            title = "Critical Battery Last-Gasp Ping ($pct%)",
                            body = "A30s at $pct%! Final location saved: $locHint"
                        )
                    }
                } else if (pct > 8 || current.isCharging) {
                    wasCriticalBatteryAlerted = false
                }

                if (pct in 1..20 && !current.isCharging) {
                    if (!wasLowBatteryAlerted) {
                        wasLowBatteryAlerted = true
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_BATTERY,
                            notificationId = BATTERY_LOW_NOTIF_ID,
                            title = "A30s Battery Low ($pct%)",
                            body = "Galaxy A30s is at $pct% battery. Connect a charger or turn off Hotspot soon."
                        )
                    }
                } else if (pct > 25 || current.isCharging) {
                    wasLowBatteryAlerted = false
                }

                if (pct == 100 && current.isCharging) {
                    if (!wasFullChargeAlerted) {
                        wasFullChargeAlerted = true
                        showNotification(
                            channelId = TwinLinkApp.CHANNEL_VIEWER_BATTERY,
                            notificationId = BATTERY_FULL_NOTIF_ID,
                            title = "A30s Fully Charged (100%)",
                            body = "Galaxy A30s reached 100% battery. Safe to unplug charger."
                        )
                    }
                } else if (pct < 98) {
                    wasFullChargeAlerted = false
                }

                // Periodic 24h expired OTP auto-purge
                val autoPurge = preferencesRepository.autoPurgeOtp24hFlow.first()
                if (autoPurge) {
                    val now = System.currentTimeMillis()
                    val lastPurge = preferencesRepository.getLastOtpPurgeTimestamp()
                    if (now - lastPurge >= 15 * 60_000L) {
                        preferencesRepository.setLastOtpPurgeTimestamp(now)
                        repository.deleteExpiredOtpMessages()
                    }
                }
            }
        }
    }

    private suspend fun isQuietNow(): Boolean {
        val (enabled, start, end) = preferencesRepository.getQuietHoursOnce()
        if (!enabled) return false
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return UserPreferencesRepository.isWithinQuietHours(hour, start, end)
    }

    fun stopMonitoring() {
        smsMonitorJob?.cancel()
        callMonitorJob?.cancel()
        notifMirrorJob?.cancel()
        statusSyncJob?.cancel()
        smsMonitorJob = null
        callMonitorJob = null
        notifMirrorJob = null
        statusSyncJob = null
    }

    private fun showNotification(
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        otpCode: String? = null,
        missedCallNumber: String? = null,
        liveRingingNumber: String? = null,
        quickReplyText: String = "I'll call you back shortly."
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val tapIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(liveRingingNumber == null)
            .setContentIntent(tapIntent)

        if (!otpCode.isNullOrBlank()) {
            val copyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_COPY_OTP
                putExtra(NotificationActionReceiver.EXTRA_OTP_CODE, otpCode)
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notificationId)
            }
            val copyPending = PendingIntent.getBroadcast(
                context,
                notificationId + 1000,
                copyIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(
                android.R.drawable.ic_menu_edit,
                "Copy OTP: $otpCode",
                copyPending
            )
        }

        if (liveRingingNumber != null) {
            val silenceIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_SILENCE_RINGER
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notificationId)
            }
            val silencePending = PendingIntent.getBroadcast(
                context,
                notificationId + 4000,
                silenceIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(
                android.R.drawable.ic_lock_silent_mode,
                "Silence A30s",
                silencePending
            )

            if (liveRingingNumber.isNotBlank()) {
                val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_QUICK_REPLY_LATER
                    putExtra(NotificationActionReceiver.EXTRA_PHONE_NUMBER, liveRingingNumber)
                    putExtra(NotificationActionReceiver.EXTRA_SMS_BODY, quickReplyText)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notificationId)
                }
                val replyPending = PendingIntent.getBroadcast(
                    context,
                    notificationId + 5000,
                    replyIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    "Quick SMS",
                    replyPending
                )
            }
        }

        if (!missedCallNumber.isNullOrBlank()) {
            val callBackIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_QUICK_CALL_BACK
                putExtra(NotificationActionReceiver.EXTRA_PHONE_NUMBER, missedCallNumber)
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notificationId)
            }
            val callBackPending = PendingIntent.getBroadcast(
                context,
                notificationId + 2000,
                callBackIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(
                android.R.drawable.ic_menu_call,
                "Call Back",
                callBackPending
            )

            val replyLaterIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_QUICK_REPLY_LATER
                putExtra(NotificationActionReceiver.EXTRA_PHONE_NUMBER, missedCallNumber)
                putExtra(NotificationActionReceiver.EXTRA_SMS_BODY, quickReplyText)
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notificationId)
            }
            val replyLaterPending = PendingIntent.getBroadcast(
                context,
                notificationId + 3000,
                replyLaterIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(
                android.R.drawable.ic_menu_send,
                "Quick SMS",
                replyLaterPending
            )
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }

    companion object {
        private const val LIVE_RINGING_NOTIF_ID = 9001
        private const val BATTERY_LOW_NOTIF_ID = 9002
        private const val BATTERY_FULL_NOTIF_ID = 9003
        private const val BATTERY_CRITICAL_NOTIF_ID = 9004
        private const val SIM_ALERT_NOTIF_ID = 9005
    }
}
