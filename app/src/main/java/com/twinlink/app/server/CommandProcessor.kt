package com.twinlink.app.server

import android.content.Context
import android.media.AudioManager
import com.twinlink.app.data.model.CommandExecutionStatus
import com.twinlink.app.data.model.CommandType
import com.twinlink.app.data.model.DeviceCommand
import com.twinlink.app.data.model.LocationBreadcrumb
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CommandProcessor(
    private val context: Context,
    private val repository: TwinLinkRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val shizukuHotspotManager: ShizukuHotspotManager,
    private val deviceStatusCollector: DeviceStatusCollector,
    private val smsSenderManager: SmsSenderManager,
    private val callBackManager: CallBackManager,
    private val ringPhoneManager: RingPhoneManager
) {
    private val executionMutex = Mutex()
    private val processedIds = mutableSetOf<String>()
    private val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoOffJob: Job? = null

    @Volatile
    var isHotspotExpectedOn: Boolean = false
        private set

    @Volatile
    var scheduledAutoOffAt: Long = 0L
        private set

    suspend fun handleCommand(command: DeviceCommand) = executionMutex.withLock {
        if (command.id.isBlank() || processedIds.contains(command.id)) return@withLock
        processedIds.add(command.id)

        repository.updateCommandResult(
            commandId = command.id,
            status = CommandExecutionStatus.RUNNING,
            message = "Executing ${command.type} on A30s..."
        )

        val (success, message) = when (command.commandType) {
            CommandType.HOTSPOT_ON -> handleHotspotOn(command.autoOffMinutes)
            CommandType.HOTSPOT_OFF -> handleHotspotOff(reason = "Commanded OFF by Viewer (A34)")
            CommandType.SEND_SMS -> smsSenderManager.sendSms(command.targetNumber, command.smsText, command.simSlot)
            CommandType.CALL_NUMBER -> callBackManager.placeCall(command.targetNumber, command.simSlot)
            CommandType.RING_PHONE -> {
                val res = ringPhoneManager.startRinging(command.flashAndVibrate)
                if (res.first) repository.updateRingingState(true)
                res
            }
            CommandType.STOP_RING -> ringPhoneManager.stopRinging()
            CommandType.SILENCE_RINGER -> silenceIncomingRinger()
            CommandType.SET_DATA_LIMIT -> handleSetDataLimit(command.autoOffMinutes)
            CommandType.LOCATE_PHONE -> handleLocatePhone()
            CommandType.SET_QUIET_HOURS -> handleSetQuietHours(command.quietEnabled, command.quietStartHour, command.quietEndHour)
            CommandType.LOST_MODE_ON -> handleLostMode(enabled = true, message = command.lostMessage, contactNumber = command.lostContactNumber)
            CommandType.LOST_MODE_OFF -> handleLostMode(enabled = false, message = "", contactNumber = "")
            null -> false to "Unknown command type: ${command.type}"
        }

        repository.updateCommandResult(
            commandId = command.id,
            status = if (success) CommandExecutionStatus.SUCCESS else CommandExecutionStatus.FAILED,
            message = message
        )
    }

    suspend fun checkBatteryProtectionAndAutoOff() = executionMutex.withLock {
        if (!isHotspotExpectedOn) return@withLock
        val status = deviceStatusCollector.collect(hotspotActiveOverride = true)
        if (status.batteryPercent in 1 until LOW_BATTERY_THRESHOLD_PERCENT && !status.isCharging) {
            handleHotspotOff(
                reason = "Auto-turned OFF hotspot because A30s battery dropped to ${status.batteryPercent}% (<15%)."
            )
        }
    }

    suspend fun checkDataLimitAndAutoOff(dailyUsedMb: Long, limitMb: Int) = executionMutex.withLock {
        if (!isHotspotExpectedOn || limitMb <= 0) return@withLock
        if (dailyUsedMb >= limitMb) {
            handleHotspotOff(
                reason = "Daily hotspot data limit (${limitMb} MB) reached (${dailyUsedMb} MB used)."
            )
        }
    }

    suspend fun checkQuietHoursAndAutoOff() = executionMutex.withLock {
        if (!isHotspotExpectedOn) return@withLock
        val (enabled, start, end) = preferencesRepository.getQuietHoursOnce()
        if (!enabled) return@withLock
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (UserPreferencesRepository.isWithinQuietHours(hour, start, end)) {
            handleHotspotOff(
                reason = "Overnight Quiet Hours (${start}:00–${end}:00) active"
            )
        }
    }

    private suspend fun handleLocatePhone(): Pair<Boolean, String> {
        val loc = deviceStatusCollector.refreshLocation(forceFreshFix = true, forceGeocode = true)
            ?: return false to "Location permission missing or no GPS/Network fix available on A30s."

        val baseStatus = deviceStatusCollector.collect()
        preferencesRepository.recordLocationBreadcrumb(
            LocationBreadcrumb(
                text = loc.text,
                lat = loc.lat,
                lng = loc.lng,
                accuracyMeters = loc.accuracyMeters,
                batteryPercent = baseStatus.batteryPercent,
                timestamp = loc.updatedAt
            )
        )
        publishFullStatusSnapshot()
        val accSuffix = if (loc.accuracyMeters > 0f) " (±${loc.accuracyMeters.toInt()}m)" else ""
        return true to "Located A30s: ${loc.text}$accSuffix"
    }

    private suspend fun handleLostMode(
        enabled: Boolean,
        message: String,
        contactNumber: String
    ): Pair<Boolean, String> {
        val cleanMsg = message.ifBlank { "This Galaxy A30s is lost. Please contact the owner." }
        preferencesRepository.setLostMode(enabled, cleanMsg, contactNumber)
        if (enabled) {
            val loc = deviceStatusCollector.refreshLocation(forceFreshFix = true, forceGeocode = true)
            if (loc != null) {
                val baseStatus = deviceStatusCollector.collect()
                preferencesRepository.recordLocationBreadcrumb(
                    LocationBreadcrumb(
                        text = loc.text,
                        lat = loc.lat,
                        lng = loc.lng,
                        accuracyMeters = loc.accuracyMeters,
                        batteryPercent = baseStatus.batteryPercent,
                        timestamp = loc.updatedAt
                    )
                )
            }
        }
        publishFullStatusSnapshot()
        return true to if (enabled) {
            "Lost Mode enabled on Galaxy A30s."
        } else {
            "Lost Mode disabled on Galaxy A30s."
        }
    }

    private suspend fun handleSetQuietHours(enabled: Boolean, startHour: Int, endHour: Int): Pair<Boolean, String> {
        preferencesRepository.setQuietHoursSchedule(enabled, startHour, endHour)
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (enabled && isHotspotExpectedOn && UserPreferencesRepository.isWithinQuietHours(hour, startHour, endHour)) {
            handleHotspotOff(reason = "Overnight Quiet Hours (${startHour}:00–${endHour}:00) active")
        }
        publishFullStatusSnapshot()
        return true to if (enabled) {
            "Overnight quiet schedule set (${startHour}:00–${endHour}:00)."
        } else {
            "Overnight quiet schedule turned OFF."
        }
    }

    private suspend fun handleSetDataLimit(limitMb: Int): Pair<Boolean, String> {
        val clean = limitMb.coerceAtLeast(0)
        preferencesRepository.setHotspotDataLimitMb(clean)
        publishFullStatusSnapshot()
        val label = if (clean == 0) "Unlimited" else "${clean} MB/day"
        return true to "Updated daily hotspot data limit on A30s to $label."
    }

    private suspend fun publishFullStatusSnapshot() {
        val (ssid, pwd) = preferencesRepository.getHotspotCredentialsOnce()
        val (quietEnabled, quietStart, quietEnd) = preferencesRepository.getQuietHoursOnce()
        val (lostActive, lostMsg, lostContact) = preferencesRepository.getLostModeOnce()
        val limitMb = preferencesRepository.getHotspotDataLimitMbOnce()
        val simAlert = preferencesRepository.getSimStateAlertOnce()
        val breadcrumbs = preferencesRepository.getLocationBreadcrumbsOnce()
        val updated = deviceStatusCollector
            .collect(
                hotspotActiveOverride = isHotspotExpectedOn,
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
                hotspotAutoOffAt = scheduledAutoOffAt,
                hotspotDataLimitMb = limitMb,
                isRinging = ringPhoneManager.isRinging
            )
        runCatching { repository.updateDeviceStatus(updated) }
    }

    private suspend fun silenceIncomingRinger(): Pair<Boolean, String> {
        return runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
            audioManager.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
            if (ringPhoneManager.isRinging) {
                ringPhoneManager.stopRinging()
            }
            true to "Silenced incoming ringer volume on A30s."
        }.getOrElse { err ->
            false to (err.localizedMessage ?: "Failed to silence A30s ringer.")
        }
    }

    private suspend fun handleHotspotOn(autoOffMinutes: Int): Pair<Boolean, String> {
        val currentStatus = deviceStatusCollector.collect()
        if (currentStatus.batteryPercent in 1 until LOW_BATTERY_THRESHOLD_PERCENT && !currentStatus.isCharging) {
            return false to "Refused HOTSPOT_ON: A30s battery is ${currentStatus.batteryPercent}% (below 15%)."
        }

        val (success, msg) = executeHotspotToggle(turnOn = true)
        if (success) {
            isHotspotExpectedOn = true
            scheduleAutoOff(autoOffMinutes)
            repository.updateHotspotState(active = true, autoOffAt = scheduledAutoOffAt)
            val timerNote = if (autoOffMinutes > 0) " (auto-off in ${autoOffMinutes}m)" else ""
            return true to "$msg$timerNote"
        }
        return false to msg
    }

    private suspend fun handleHotspotOff(reason: String): Pair<Boolean, String> {
        autoOffJob?.cancel()
        autoOffJob = null
        scheduledAutoOffAt = 0L

        val (success, msg) = executeHotspotToggle(turnOn = false)
        if (success) {
            isHotspotExpectedOn = false
            repository.updateHotspotState(active = false, autoOffAt = 0L)
            return true to "$msg ($reason)"
        }
        return false to msg
    }

    private fun scheduleAutoOff(autoOffMinutes: Int) {
        autoOffJob?.cancel()
        if (autoOffMinutes <= 0) {
            scheduledAutoOffAt = 0L
            return
        }
        val delayMs = autoOffMinutes * 60_000L
        scheduledAutoOffAt = System.currentTimeMillis() + delayMs
        autoOffJob = timerScope.launch {
            delay(delayMs)
            executionMutex.withLock {
                if (isHotspotExpectedOn) {
                    handleHotspotOff("Auto-off timer (${autoOffMinutes}m) expired")
                }
            }
        }
    }

    private suspend fun executeHotspotToggle(turnOn: Boolean): Pair<Boolean, String> {
        val useShizuku = preferencesRepository.useShizukuHotspotFlow.first()

        if (useShizuku && shizukuHotspotManager.hasShizukuPermission()) {
            val shizukuOutcome = shizukuHotspotManager.toggleHotspot(turnOn)
            if (shizukuOutcome.first) return shizukuOutcome
        }

        val accessibility = HotspotAccessibilityService.instance
            ?: return false to "Hotspot Accessibility Service is not enabled on A30s. Open TwinLink → Setup Accessibility."

        return accessibility.toggleHotspot(turnOn)
    }

    companion object {
        const val LOW_BATTERY_THRESHOLD_PERCENT = 15
    }
}
