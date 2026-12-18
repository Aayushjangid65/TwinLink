package com.twinlink.app.ui.server

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.data.model.DeviceCommand
import com.twinlink.app.data.model.DeviceStatus
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.data.repository.TwinLinkRepository
import com.twinlink.app.server.CallLogSyncManager
import com.twinlink.app.server.DeviceStatusCollector
import com.twinlink.app.server.HotspotAccessibilityService
import com.twinlink.app.server.RingPhoneManager
import com.twinlink.app.server.ServerForegroundService
import com.twinlink.app.server.ShizukuHotspotManager
import com.twinlink.app.server.SmsSyncManager
import com.twinlink.app.server.TwinLinkNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ServerHealthState(
    val permissionsGranted: Boolean = false,
    val missingPermissions: List<String> = emptyList(),
    val batteryUnrestricted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val shizukuAvailable: Boolean = false,
    val shizukuGranted: Boolean = false,
    val isRinging: Boolean = false,
    val syncMessage: String = "Ready",
    val isSyncing: Boolean = false
)

class ServerViewModel(
    private val appContext: Context,
    private val callLogSyncManager: CallLogSyncManager,
    private val smsSyncManager: SmsSyncManager,
    private val statusCollector: DeviceStatusCollector,
    private val repository: TwinLinkRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val shizukuHotspotManager: ShizukuHotspotManager,
    private val ringPhoneManager: RingPhoneManager
) : ViewModel() {

    private val _health = MutableStateFlow(ServerHealthState())
    val health: StateFlow<ServerHealthState> = _health.asStateFlow()

    val useShizuku: StateFlow<Boolean> = preferencesRepository.useShizukuHotspotFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val appThemeMode: StateFlow<AppThemeMode> = preferencesRepository.appThemeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppThemeMode.SYSTEM)

    val hotspotSsid: StateFlow<String> = preferencesRepository.hotspotSsidFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val hotspotPassword: StateFlow<String> = preferencesRepository.hotspotPasswordFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val hotspotDataLimitMb: StateFlow<Int> = preferencesRepository.hotspotDataLimitMbFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1024)

    val quietHoursEnabled: StateFlow<Boolean> = preferencesRepository.quietHoursEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val quietHoursRange: StateFlow<Pair<Int, Int>> = preferencesRepository.quietHoursRangeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 23 to 7)

    val lostModeState: StateFlow<Triple<Boolean, String, String>> = preferencesRepository.lostModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Triple(false, "", ""))

    val latestCommand: StateFlow<DeviceCommand?> = repository.observeLatestCommand()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val currentStatus: StateFlow<DeviceStatus?> = repository.observeDeviceStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        refreshChecks()
    }

    fun requiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    fun refreshChecks() {
        val missing = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(appContext, it) != PackageManager.PERMISSION_GRANTED
        }
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val unrestricted = pm.isIgnoringBatteryOptimizations(appContext.packageName)
        val accessibility = HotspotAccessibilityService.isEnabled(appContext)
        val notifListener = TwinLinkNotificationListenerService.isEnabled(appContext)
        val shizukuAvail = shizukuHotspotManager.isShizukuAvailable()
        val shizukuPerm = shizukuHotspotManager.hasShizukuPermission()

        _health.value = _health.value.copy(
            permissionsGranted = missing.isEmpty(),
            missingPermissions = missing,
            batteryUnrestricted = unrestricted,
            accessibilityEnabled = accessibility,
            notificationListenerEnabled = notifListener,
            shizukuAvailable = shizukuAvail,
            shizukuGranted = shizukuPerm,
            isRinging = ringPhoneManager.isRinging
        )
    }

    fun cycleThemeMode() {
        viewModelScope.launch {
            val next = when (appThemeMode.value) {
                AppThemeMode.SYSTEM -> AppThemeMode.DARK
                AppThemeMode.DARK -> AppThemeMode.LIGHT
                AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
            }
            preferencesRepository.setAppThemeMode(next)
        }
    }

    private suspend fun buildPersistedStatus(
        hotspotActiveOverride: Boolean? = currentStatus.value?.hotspotActive,
        ssidOverride: String? = null,
        passwordOverride: String? = null,
        dataLimitOverride: Int? = null
    ) = run {
        val (savedSsid, savedPwd) = preferencesRepository.getHotspotCredentialsOnce()
        val (qEnabled, qStart, qEnd) = preferencesRepository.getQuietHoursOnce()
        val (lostActive, lostMsg, lostContact) = preferencesRepository.getLostModeOnce()
        val simAlert = preferencesRepository.getSimStateAlertOnce()
        val breadcrumbs = preferencesRepository.getLocationBreadcrumbsOnce()
        val limitMb = dataLimitOverride ?: hotspotDataLimitMb.value
        statusCollector.collect(
            hotspotActiveOverride = hotspotActiveOverride,
            hotspotSsid = ssidOverride ?: savedSsid,
            hotspotPassword = passwordOverride ?: savedPwd,
            quietHoursEnabled = qEnabled,
            quietStartHour = qStart,
            quietEndHour = qEnd,
            lostModeActive = lostActive,
            lostModeMessage = lostMsg,
            lostModeContactNumber = lostContact,
            simStateAlert = simAlert,
            locationBreadcrumbs = breadcrumbs
        ).copy(
            hotspotDataLimitMb = limitMb,
            dailyDataUsedMb = currentStatus.value?.dailyDataUsedMb ?: 0L,
            isRinging = ringPhoneManager.isRinging
        )
    }

    fun setHotspotDataLimitMb(limitMb: Int) {
        viewModelScope.launch {
            preferencesRepository.setHotspotDataLimitMb(limitMb)
            val status = buildPersistedStatus(dataLimitOverride = limitMb)
            runCatching { repository.updateDeviceStatus(status) }
        }
    }

    fun saveHotspotCredentials(ssid: String, password: String) {
        viewModelScope.launch {
            preferencesRepository.setHotspotCredentials(ssid, password)
            val status = buildPersistedStatus(ssidOverride = ssid.trim(), passwordOverride = password.trim())
            runCatching { repository.updateDeviceStatus(status) }
            _health.value = _health.value.copy(syncMessage = "Saved & encrypted Hotspot QR credentials.")
        }
    }

    fun setUseShizuku(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setUseShizukuHotspot(enabled)
        }
    }

    fun requestShizukuPermission() {
        shizukuHotspotManager.requestPermission()
    }

    fun stopRingingLocally() {
        viewModelScope.launch {
            ringPhoneManager.stopRinging()
            refreshChecks()
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _health.value = _health.value.copy(isSyncing = true, syncMessage = "Syncing calls, SMS, and GPS...")
            ServerForegroundService.start(appContext)

            val callsRes = callLogSyncManager.syncRecentCalls()
            val smsRes = smsSyncManager.syncRecentSms()
            statusCollector.refreshLocation(forceFreshFix = true, forceGeocode = false)
            val status = buildPersistedStatus()
            runCatching { repository.updateDeviceStatus(status) }

            val summary = buildString {
                append("Calls: ")
                append(callsRes.getOrElse { "err (${it.message})" })
                append(" | SMS: ")
                append(smsRes.getOrElse { "err (${it.message})" })
            }
            _health.value = _health.value.copy(isSyncing = false, syncMessage = summary)
            refreshChecks()
        }
    }

    class Factory(
        private val appContext: Context,
        private val callLogSyncManager: CallLogSyncManager,
        private val smsSyncManager: SmsSyncManager,
        private val statusCollector: DeviceStatusCollector,
        private val repository: TwinLinkRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val shizukuHotspotManager: ShizukuHotspotManager,
        private val ringPhoneManager: RingPhoneManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ServerViewModel(
                appContext.applicationContext,
                callLogSyncManager,
                smsSyncManager,
                statusCollector,
                repository,
                preferencesRepository,
                shizukuHotspotManager,
                ringPhoneManager
            ) as T
        }
    }
}
