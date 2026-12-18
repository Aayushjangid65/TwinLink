package com.twinlink.app.server

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.twinlink.app.MainActivity
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.data.model.LocationBreadcrumb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ServerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var heartbeatJob: Job? = null
    private var commandJob: Job? = null
    private var callLogObserver: ContentObserver? = null
    private var telephonyCallback: Any? = null

    @Suppress("DEPRECATION")
    private var legacyPhoneStateListener: PhoneStateListener? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification("TwinLink Server active — syncing A30s")
        registerCallLogObserver()
        registerCallStateMonitor()
        startHeartbeatAndSyncLoop()
        startCommandListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceScope.launch {
            val app = application as TwinLinkApp
            val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
            if (mode != DeviceMode.SERVER || app.container.authRepository.currentUser == null) {
                stopSelf()
                return@launch
            }
            performFullSync()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        callLogObserver?.let { contentResolver.unregisterContentObserver(it) }
        unregisterCallStateMonitor()
        heartbeatJob?.cancel()
        commandJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithNotification(statusText: String) {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, TwinLinkApp.CHANNEL_SERVER_SERVICE)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("TwinLink Server (A30s)")
            .setContentText(statusText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerCallLogObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                serviceScope.launch {
                    delay(1200L)
                    val app = application as TwinLinkApp
                    app.container.callLogSyncManager.syncRecentCalls()
                }
            }
        }
        runCatching {
            contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
            callLogObserver = observer
        }
    }

    private fun registerCallStateMonitor() {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return

        val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleCallStateTransition(state, "")
                }
            }
            runCatching {
                tm.registerTelephonyCallback(mainExecutor, cb)
                telephonyCallback = cb
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handleCallStateTransition(state, phoneNumber.orEmpty())
                }
            }
            @Suppress("DEPRECATION")
            runCatching {
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyPhoneStateListener = listener
            }
        }
    }

    private fun unregisterCallStateMonitor() {
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = telephonyCallback as? TelephonyCallback ?: return
            runCatching { tm.unregisterTelephonyCallback(cb) }
            telephonyCallback = null
        } else {
            @Suppress("DEPRECATION")
            val listener = legacyPhoneStateListener ?: return
            @Suppress("DEPRECATION")
            runCatching { tm.listen(listener, PhoneStateListener.LISTEN_NONE) }
            legacyPhoneStateListener = null
        }
    }

    private fun handleCallStateTransition(state: Int, incomingNumber: String) {
        val app = application as TwinLinkApp
        serviceScope.launch {
            if (app.container.authRepository.currentUser == null) return@launch
            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    val cleanNumber = incomingNumber.trim()
                    val name = if (cleanNumber.isNotBlank()) lookupContactName(cleanNumber) else ""
                    app.container.twinLinkRepository.updateIncomingCallState(
                        active = true,
                        callerName = name.ifBlank { "Incoming Call" },
                        callerNumber = cleanNumber,
                        startedAt = System.currentTimeMillis()
                    )
                }
                TelephonyManager.CALL_STATE_IDLE,
                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    app.container.twinLinkRepository.updateIncomingCallState(active = false)
                }
            }
        }
    }

    private fun lookupContactName(phoneNumber: String): String {
        val hasContacts = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return ""

        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun sampleMobileBytes(): Long {
        val rx = TrafficStats.getMobileRxBytes()
        val tx = TrafficStats.getMobileTxBytes()
        return if (rx >= 0L && tx >= 0L) rx + tx else -1L
    }

    private fun startHeartbeatAndSyncLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                val app = application as TwinLinkApp
                if (app.container.authRepository.currentUser != null) {
                    performFullSync()
                }
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    private fun startCommandListener() {
        commandJob?.cancel()
        commandJob = serviceScope.launch {
            val app = application as TwinLinkApp
            app.container.twinLinkRepository.observePendingCommands().collectLatest { commands ->
                for (command in commands) {
                    app.container.commandProcessor.handleCommand(command)
                }
            }
        }
    }

    private suspend fun performFullSync() {
        val app = application as TwinLinkApp
        val prefs = app.container.userPreferencesRepository
        val processor = app.container.commandProcessor
        val collector = app.container.deviceStatusCollector

        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val dailyUsedMb = prefs.recordMobileTrafficSample(sampleMobileBytes(), todayStr)
        val dataLimitMb = prefs.getHotspotDataLimitMbOnce()
        val (quietEnabled, quietStart, quietEnd) = prefs.getQuietHoursOnce()
        val (lostActive, lostMsg, lostContact) = prefs.getLostModeOnce()

        processor.checkBatteryProtectionAndAutoOff()
        processor.checkDataLimitAndAutoOff(dailyUsedMb, dataLimitMb)
        processor.checkQuietHoursAndAutoOff()

        // SIM card removal / swap detection
        var simAlert = prefs.getSimStateAlertOnce()
        val currentSimSig = collector.readSimSignature()
        var urgentLocationPing = lostActive
        if (currentSimSig.isNotEmpty()) {
            val prevSimSig = prefs.getLastSimSignatureOnce()
            if (prevSimSig.isEmpty()) {
                prefs.setLastSimSignature(currentSimSig)
            } else if (prevSimSig != currentSimSig) {
                simAlert = if (currentSimSig == "NONE") {
                    "All SIM cards removed from Galaxy A30s!"
                } else {
                    "SIM card changed/swapped on Galaxy A30s!"
                }
                prefs.setSimStateAlert(simAlert)
                prefs.setLastSimSignature(currentSimSig)
                urgentLocationPing = true
            }
        }

        // Critical battery (<= 5%) last-gasp GPS ping
        val snapshotBeforeLoc = collector.collect()
        val pct = snapshotBeforeLoc.batteryPercent
        val lastGaspSent = prefs.getLastGaspPingSentOnce()
        if (pct in 1..5 && !snapshotBeforeLoc.isCharging && !lastGaspSent) {
            prefs.setLastGaspPingSent(true)
            urgentLocationPing = true
        } else if (pct > 10 || snapshotBeforeLoc.isCharging) {
            if (lastGaspSent) prefs.setLastGaspPingSent(false)
        }

        if (urgentLocationPing) {
            val loc = collector.refreshLocation(forceFreshFix = true, forceGeocode = true)
            if (loc != null) {
                prefs.recordLocationBreadcrumb(
                    LocationBreadcrumb(
                        text = loc.text,
                        lat = loc.lat,
                        lng = loc.lng,
                        accuracyMeters = loc.accuracyMeters,
                        batteryPercent = pct,
                        timestamp = loc.updatedAt
                    )
                )
            }
        }

        val breadcrumbs = prefs.getLocationBreadcrumbsOnce()
        val (ssid, pwd) = prefs.getHotspotCredentialsOnce()
        val status = collector
            .collect(
                hotspotActiveOverride = processor.isHotspotExpectedOn,
                hotspotSsid = ssid,
                hotspotPassword = pwd,
                quietHoursEnabled = quietEnabled,
                quietStartHour = quietStart,
                quietEndHour = quietEnd,
                lostModeActive = lostActive,
                lostModeMessage = lostMsg,
                lostModeContactNumber = lostContact,
                simStateAlert = simAlert,
                locationBreadcrumbs = breadcrumbs
            )
            .copy(
                hotspotAutoOffAt = processor.scheduledAutoOffAt,
                isRinging = app.container.ringPhoneManager.isRinging,
                dailyDataUsedMb = dailyUsedMb,
                hotspotDataLimitMb = dataLimitMb
            )
        runCatching { app.container.twinLinkRepository.updateDeviceStatus(status) }
        app.container.callLogSyncManager.syncRecentCalls()
        app.container.smsSyncManager.syncRecentSms()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val HEARTBEAT_INTERVAL_MS = 120_000L

        fun start(context: Context) {
            val intent = Intent(context, ServerForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ServerForegroundService::class.java))
        }
    }
}
