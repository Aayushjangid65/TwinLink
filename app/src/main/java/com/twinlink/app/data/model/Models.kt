package com.twinlink.app.data.model

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("OLED Dark")
}

enum class DeviceMode(val label: String, val subtitle: String) {
    UNSET("Unconfigured", ""),
    SERVER(
        label = "This is the SIM phone (A30s)",
        subtitle = "Server Mode — syncs calls, SMS, battery status, notifications, and runs commands."
    ),
    VIEWER(
        label = "This is my viewer phone (A34)",
        subtitle = "Viewer Mode — view calls & SMS, toggle A30s hotspot, and ring or monitor A30s."
    )
}

enum class CallDirection(val label: String) {
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    MISSED("Missed"),
    UNKNOWN("Other")
}

data class CallLogEntry(
    val id: String = "",
    val number: String = "",
    val contactName: String = "",
    val type: String = CallDirection.UNKNOWN.name,
    val durationSec: Long = 0L,
    val timestamp: Long = 0L,
    val simSlot: String = ""
) {
    val direction: CallDirection
        get() = runCatching { CallDirection.valueOf(type) }.getOrDefault(CallDirection.UNKNOWN)

    val displayName: String
        get() = contactName.ifBlank { number.ifBlank { "Unknown" } }
}

data class SmsMessageEntry(
    val id: String = "",
    val address: String = "",
    val contactName: String = "",
    val body: String = "",
    val timestamp: Long = 0L,
    val isOutgoing: Boolean = false,
    val simSlot: String = ""
) {
    val displaySender: String
        get() = contactName.ifBlank { address.ifBlank { "Unknown" } }
}

data class MirroredNotification(
    val id: String = "",
    val appName: String = "",
    val packageName: String = "",
    val title: String = "",
    val text: String = "",
    val timestamp: Long = 0L
)

data class LocationBreadcrumb(
    val text: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val accuracyMeters: Float = 0f,
    val batteryPercent: Int = -1,
    val timestamp: Long = 0L
)

enum class CommandType {
    HOTSPOT_ON,
    HOTSPOT_OFF,
    SEND_SMS,
    CALL_NUMBER,
    RING_PHONE,
    STOP_RING,
    SILENCE_RINGER,
    SET_DATA_LIMIT,
    LOCATE_PHONE,
    SET_QUIET_HOURS,
    LOST_MODE_ON,
    LOST_MODE_OFF
}

enum class CommandExecutionStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED
}

data class DeviceCommand(
    val id: String = "",
    val type: String = CommandType.HOTSPOT_ON.name,
    val status: String = CommandExecutionStatus.PENDING.name,
    val message: String = "",
    val targetNumber: String = "",
    val smsText: String = "",
    val simSlot: Int = 0,
    val autoOffMinutes: Int = 60,
    val quietEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val flashAndVibrate: Boolean = true,
    val lostMessage: String = "",
    val lostContactNumber: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val executedAt: Long = 0L
) {
    val commandType: CommandType?
        get() = runCatching { CommandType.valueOf(type) }.getOrNull()

    val executionStatus: CommandExecutionStatus
        get() = runCatching { CommandExecutionStatus.valueOf(status) }.getOrDefault(CommandExecutionStatus.PENDING)
}

data class DeviceStatus(
    val deviceName: String = "Galaxy A30s",
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val networkType: String = "Unknown",
    val signalLevel: Int = 0,
    val mobileDataEnabled: Boolean = true,
    val isVolte: Boolean = false,
    val hotspotActive: Boolean? = null,
    val hotspotAutoOffAt: Long = 0L,
    val hotspotSsid: String = "",
    val hotspotPassword: String = "",
    val isRinging: Boolean = false,
    val incomingCallActive: Boolean = false,
    val incomingCallerName: String = "",
    val incomingCallerNumber: String = "",
    val incomingCallSim: String = "",
    val incomingCallStartedAt: Long = 0L,
    val dailyDataUsedMb: Long = 0L,
    val hotspotDataLimitMb: Int = 1024,
    val lastLocationText: String = "",
    val lastLocationLat: Double = 0.0,
    val lastLocationLng: Double = 0.0,
    val lastLocationAccuracyMeters: Float = 0f,
    val lastLocationUpdatedAt: Long = 0L,
    val locationBreadcrumbs: List<LocationBreadcrumb> = emptyList(),
    val lostModeActive: Boolean = false,
    val lostModeMessage: String = "",
    val lostModeContactNumber: String = "",
    val simStateAlert: String = "",
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val lastSeen: Long = 0L
) {
    fun isOnline(nowMs: Long = System.currentTimeMillis()): Boolean {
        return lastSeen > 0L && (nowMs - lastSeen) <= 210_000L
    }
}
