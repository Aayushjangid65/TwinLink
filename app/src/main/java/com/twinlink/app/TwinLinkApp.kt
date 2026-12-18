package com.twinlink.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.data.repository.AuthRepository
import com.twinlink.app.data.repository.TwinLinkRepository
import com.twinlink.app.security.KeystoreCryptoManager
import com.twinlink.app.server.CallBackManager
import com.twinlink.app.server.CallLogSyncManager
import com.twinlink.app.server.CommandProcessor
import com.twinlink.app.server.DeviceStatusCollector
import com.twinlink.app.server.RingPhoneManager
import com.twinlink.app.server.ShizukuHotspotManager
import com.twinlink.app.server.SmsSenderManager
import com.twinlink.app.server.SmsSyncManager
import com.twinlink.app.viewer.ViewerAlertManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance().apply {
            firestoreSettings = firestoreSettings {
                setLocalCacheSettings(
                    persistentCacheSettings {
                        setSizeBytes(50L * 1024L * 1024L)
                    }
                )
            }
        }
    }

    val userPreferencesRepository by lazy { UserPreferencesRepository(appContext) }
    val cryptoManager by lazy { KeystoreCryptoManager(userPreferencesRepository) }
    val authRepository by lazy { AuthRepository(firebaseAuth) }
    val twinLinkRepository by lazy { TwinLinkRepository(firestore, firebaseAuth, cryptoManager) }

    val deviceStatusCollector by lazy { DeviceStatusCollector(appContext) }
    val callLogSyncManager by lazy { CallLogSyncManager(appContext, twinLinkRepository) }
    val smsSyncManager by lazy { SmsSyncManager(appContext, twinLinkRepository) }
    val smsSenderManager by lazy { SmsSenderManager(appContext, twinLinkRepository) }
    val callBackManager by lazy { CallBackManager(appContext) }
    val ringPhoneManager by lazy { RingPhoneManager(appContext, twinLinkRepository) }
    val shizukuHotspotManager by lazy { ShizukuHotspotManager(appContext) }

    val commandProcessor by lazy {
        CommandProcessor(
            context = appContext,
            repository = twinLinkRepository,
            preferencesRepository = userPreferencesRepository,
            shizukuHotspotManager = shizukuHotspotManager,
            deviceStatusCollector = deviceStatusCollector,
            smsSenderManager = smsSenderManager,
            callBackManager = callBackManager,
            ringPhoneManager = ringPhoneManager
        )
    }

    val viewerAlertManager by lazy {
        ViewerAlertManager(
            context = appContext,
            repository = twinLinkRepository,
            preferencesRepository = userPreferencesRepository
        )
    }
}

class TwinLinkApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)

            val serverChannel = NotificationChannel(
                CHANNEL_SERVER_SERVICE,
                "TwinLink Server Background Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps TwinLink alive on the SIM phone (A30s) for call/SMS sync and commands."
                setShowBadge(false)
            }

            val smsAlertChannel = NotificationChannel(
                CHANNEL_VIEWER_SMS,
                "Incoming SMS Alerts (from A30s)",
                NotificationManager.IMPORTANCE_HIGH
            )

            val missedCallChannel = NotificationChannel(
                CHANNEL_VIEWER_MISSED_CALL,
                "Missed Call Alerts (from A30s)",
                NotificationManager.IMPORTANCE_HIGH
            )

            val mirroredNotifChannel = NotificationChannel(
                CHANNEL_VIEWER_MIRROR,
                "Mirrored A30s Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            val ringingCallChannel = NotificationChannel(
                CHANNEL_VIEWER_CALL_RINGING,
                "Live Incoming Call on A30s",
                NotificationManager.IMPORTANCE_HIGH
            )

            val batteryAlertChannel = NotificationChannel(
                CHANNEL_VIEWER_BATTERY,
                "A30s Battery & Charge Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            manager.createNotificationChannels(
                listOf(
                    serverChannel,
                    smsAlertChannel,
                    missedCallChannel,
                    mirroredNotifChannel,
                    ringingCallChannel,
                    batteryAlertChannel
                )
            )
        }
    }

    companion object {
        const val CHANNEL_SERVER_SERVICE = "twinlink_server_service"
        const val CHANNEL_VIEWER_SMS = "twinlink_viewer_sms"
        const val CHANNEL_VIEWER_MISSED_CALL = "twinlink_viewer_missed_call"
        const val CHANNEL_VIEWER_MIRROR = "twinlink_viewer_mirror"
        const val CHANNEL_VIEWER_CALL_RINGING = "twinlink_viewer_call_ringing"
        const val CHANNEL_VIEWER_BATTERY = "twinlink_viewer_battery"
    }
}
