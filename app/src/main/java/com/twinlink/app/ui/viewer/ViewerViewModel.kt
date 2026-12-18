package com.twinlink.app.ui.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.data.model.CallDirection
import com.twinlink.app.data.model.CallLogEntry
import com.twinlink.app.data.model.DeviceCommand
import com.twinlink.app.data.model.DeviceStatus
import com.twinlink.app.data.model.MirroredNotification
import com.twinlink.app.data.model.SmsMessageEntry
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CallFilter(val label: String) {
    ALL("All"),
    VIP("VIP"),
    MISSED("Missed"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing")
}

data class SmsThread(
    val senderKey: String,
    val displayName: String,
    val address: String,
    val latestTimestamp: Long,
    val latestPreview: String,
    val latestSimSlot: String,
    val messages: List<SmsMessageEntry>
)

class ViewerViewModel(
    private val repository: TwinLinkRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _callSearchQuery = MutableStateFlow("")
    val callSearchQuery: StateFlow<String> = _callSearchQuery.asStateFlow()

    private val _callFilter = MutableStateFlow(CallFilter.ALL)
    val callFilter: StateFlow<CallFilter> = _callFilter.asStateFlow()

    private val _smsSearchQuery = MutableStateFlow("")
    val smsSearchQuery: StateFlow<String> = _smsSearchQuery.asStateFlow()

    private val _selectedSimSlot = MutableStateFlow(0)
    val selectedSimSlot: StateFlow<Int> = _selectedSimSlot.asStateFlow()

    private val _commandBusy = MutableStateFlow(false)
    val commandBusy: StateFlow<Boolean> = _commandBusy.asStateFlow()

    private val _commandFeedback = MutableStateFlow<String?>(null)
    val commandFeedback: StateFlow<String?> = _commandFeedback.asStateFlow()

    val appThemeMode: StateFlow<AppThemeMode> = preferencesRepository.appThemeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppThemeMode.SYSTEM)

    val hotspotTimerMinutes: StateFlow<Int> = preferencesRepository.hotspotTimerMinutesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 60)

    val autoPurgeOtp24h: StateFlow<Boolean> = preferencesRepository.autoPurgeOtp24hFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val quickReplies: StateFlow<List<String>> = preferencesRepository.quickReplyTemplatesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UserPreferencesRepository.DEFAULT_QUICK_REPLIES
        )

    val vipContacts: StateFlow<List<String>> = preferencesRepository.vipContactsFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UserPreferencesRepository.DEFAULT_VIP_CONTACTS
        )

    val quietHoursEnabled: StateFlow<Boolean> = preferencesRepository.quietHoursEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val quietHoursRange: StateFlow<Pair<Int, Int>> = preferencesRepository.quietHoursRangeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 23 to 7)

    val mirroredNotifications: StateFlow<List<MirroredNotification>> = repository.observeMirroredNotifications(limit = 50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val rawCalls: StateFlow<List<CallLogEntry>> = repository.observeCallLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val rawSms: StateFlow<List<SmsMessageEntry>> = repository.observeSmsMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredCalls: StateFlow<List<CallLogEntry>> = combine(
        rawCalls,
        _callSearchQuery,
        _callFilter,
        vipContacts
    ) { calls, query, filter, vips ->
        val q = query.trim().lowercase()
        calls.filter { entry ->
            val isVip = UserPreferencesRepository.isVipMatch(vips, entry.contactName, entry.number)
            val matchesFilter = when (filter) {
                CallFilter.ALL -> true
                CallFilter.VIP -> isVip
                CallFilter.MISSED -> entry.direction == CallDirection.MISSED
                CallFilter.INCOMING -> entry.direction == CallDirection.INCOMING
                CallFilter.OUTGOING -> entry.direction == CallDirection.OUTGOING
            }
            val matchesQuery = q.isEmpty() ||
                entry.displayName.lowercase().contains(q) ||
                entry.number.lowercase().contains(q)
            matchesFilter && matchesQuery
        }.sortedWith(
            compareByDescending<CallLogEntry> {
                UserPreferencesRepository.isVipMatch(vips, it.contactName, it.number)
            }.thenByDescending { it.timestamp }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smsThreads: StateFlow<List<SmsThread>> = combine(
        rawSms,
        _smsSearchQuery
    ) { messages, query ->
        val q = query.trim().lowercase()
        val grouped = messages.groupBy { msg ->
            val normalized = msg.address.filter { it.isDigit() }
            if (normalized.length >= 7) normalized.takeLast(10) else msg.address.lowercase()
        }
        grouped.map { (key, threadMessages) ->
            val sortedDesc = threadMessages.sortedByDescending { it.timestamp }
            val latest = sortedDesc.first()
            SmsThread(
                senderKey = key,
                displayName = latest.displaySender,
                address = latest.address,
                latestTimestamp = latest.timestamp,
                latestPreview = latest.body,
                latestSimSlot = latest.simSlot,
                messages = sortedDesc.sortedBy { it.timestamp }
            )
        }
            .sortedByDescending { it.latestTimestamp }
            .filter { thread ->
                q.isEmpty() ||
                    thread.displayName.lowercase().contains(q) ||
                    thread.address.lowercase().contains(q) ||
                    thread.messages.any { it.body.lowercase().contains(q) }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deviceStatus: StateFlow<DeviceStatus?> = repository.observeDeviceStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val latestCommand: StateFlow<DeviceCommand?> = repository.observeLatestCommand()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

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

    fun updateCallSearch(query: String) {
        _callSearchQuery.value = query
    }

    fun updateCallFilter(filter: CallFilter) {
        _callFilter.value = filter
    }

    fun updateSmsSearch(query: String) {
        _smsSearchQuery.value = query
    }

    fun setHotspotTimerMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.setHotspotTimerMinutes(minutes)
        }
    }

    fun setHotspotDataLimitMb(limitMb: Int) {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendDataLimitCommand(limitMb)
            _commandFeedback.value = result.fold(
                onSuccess = {
                    val label = if (limitMb <= 0) "Unlimited" else "${limitMb} MB/day"
                    "Sent data limit ($label) to A30s."
                },
                onFailure = { it.localizedMessage ?: "Failed to update daily data limit" }
            )
            _commandBusy.value = false
        }
    }

    fun setAutoPurgeOtp24h(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoPurgeOtp24h(enabled)
            if (enabled) {
                repository.deleteExpiredOtpMessages()
            }
        }
    }

    fun purgeExpiredOtpsNow() {
        viewModelScope.launch {
            _commandBusy.value = true
            val res = repository.deleteExpiredOtpMessages()
            _commandFeedback.value = res.fold(
                onSuccess = { count ->
                    if (count > 0) "Deleted $count expired OTP message(s) (>24h)."
                    else "No expired OTP messages (>24h) found."
                },
                onFailure = { it.localizedMessage ?: "OTP cleanup failed" }
            )
            _commandBusy.value = false
        }
    }

    fun addQuickReplyTemplate(text: String) {
        viewModelScope.launch {
            preferencesRepository.addQuickReplyTemplate(text)
        }
    }

    fun removeQuickReplyTemplate(text: String) {
        viewModelScope.launch {
            preferencesRepository.removeQuickReplyTemplate(text)
        }
    }

    fun silenceRingerOnA30s() {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendSilenceRingerCommand()
            _commandFeedback.value = result.fold(
                onSuccess = { "Sent Silence Ringer command to A30s." },
                onFailure = { it.localizedMessage ?: "Failed to silence A30s" }
            )
            _commandBusy.value = false
        }
    }

    fun toggleHotspot(turnOn: Boolean) {
        viewModelScope.launch {
            _commandBusy.value = true
            _commandFeedback.value = null
            val minutes = hotspotTimerMinutes.value
            val result = repository.sendHotspotCommand(turnOn, minutes)
            _commandFeedback.value = result.fold(
                onSuccess = {
                    if (turnOn && minutes > 0) "Sent HOTSPOT_ON (${minutes}m timer) to A30s."
                    else if (turnOn) "Sent HOTSPOT_ON to A30s."
                    else "Sent HOTSPOT_OFF to A30s."
                },
                onFailure = { it.localizedMessage ?: "Failed to queue hotspot command" }
            )
            _commandBusy.value = false
        }
    }

    fun setSelectedSimSlot(slot: Int) {
        _selectedSimSlot.value = slot.coerceIn(0, 2)
    }

    fun isVipCaller(name: String, number: String): Boolean {
        return UserPreferencesRepository.isVipMatch(vipContacts.value, name, number)
    }

    fun toggleVipContact(identifier: String) {
        viewModelScope.launch {
            preferencesRepository.toggleVipContact(identifier)
        }
    }

    fun clearMirroredNotifications() {
        viewModelScope.launch {
            _commandBusy.value = true
            val res = repository.clearMirroredNotifications()
            _commandFeedback.value = res.fold(
                onSuccess = { count -> "Cleared $count mirrored alert(s)." },
                onFailure = { it.localizedMessage ?: "Failed to clear notification history" }
            )
            _commandBusy.value = false
        }
    }

    fun locateA30s() {
        viewModelScope.launch {
            _commandBusy.value = true
            val res = repository.sendLocatePhoneCommand()
            _commandFeedback.value = res.fold(
                onSuccess = { "Requested last-known location ping from A30s..." },
                onFailure = { it.localizedMessage ?: "Failed to queue location request" }
            )
            _commandBusy.value = false
        }
    }

    fun setQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            preferencesRepository.setQuietHoursSchedule(enabled, startHour, endHour)
            _commandBusy.value = true
            val res = repository.sendQuietHoursCommand(enabled, startHour, endHour)
            _commandFeedback.value = res.fold(
                onSuccess = {
                    if (enabled) "Overnight Quiet Hours (${startHour}:00–${endHour}:00) synced to A30s."
                    else "Overnight Quiet Hours disabled."
                },
                onFailure = { it.localizedMessage ?: "Failed to sync quiet schedule" }
            )
            _commandBusy.value = false
        }
    }

    fun sendSms(number: String, body: String, simSlot: Int = selectedSimSlot.value) {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendSmsCommand(number, body, simSlot)
            val simSuffix = if (simSlot in 1..2) " via SIM $simSlot" else ""
            _commandFeedback.value = result.fold(
                onSuccess = { "SMS queued to send via A30s$simSuffix..." },
                onFailure = { it.localizedMessage ?: "Failed to queue SMS" }
            )
            _commandBusy.value = false
        }
    }

    fun callBackViaA30s(number: String, simSlot: Int = selectedSimSlot.value) {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendCallBackCommand(number, simSlot)
            val simSuffix = if (simSlot in 1..2) " (SIM $simSlot)" else ""
            _commandFeedback.value = result.fold(
                onSuccess = { "Call command sent to A30s for $number$simSuffix." },
                onFailure = { it.localizedMessage ?: "Failed to queue call" }
            )
            _commandBusy.value = false
        }
    }

    fun ringPhone(startRinging: Boolean, flashAndVibrate: Boolean = true) {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendRingCommand(startRinging, flashAndVibrate)
            _commandFeedback.value = result.fold(
                onSuccess = {
                    if (startRinging) {
                        if (flashAndVibrate) "Ringing A30s + Flashlight strobe..." else "Ringing A30s..."
                    } else {
                        "Stopping A30s alarm..."
                    }
                },
                onFailure = { it.localizedMessage ?: "Failed to send ring command" }
            )
            _commandBusy.value = false
        }
    }

    fun setLostMode(enabled: Boolean, message: String, contactNumber: String) {
        viewModelScope.launch {
            _commandBusy.value = true
            val result = repository.sendLostModeCommand(enabled, message, contactNumber)
            _commandFeedback.value = result.fold(
                onSuccess = {
                    if (enabled) "Lost Mode banner activated on Galaxy A30s." else "Lost Mode turned OFF on A30s."
                },
                onFailure = { it.localizedMessage ?: "Failed to update Lost Mode" }
            )
            _commandBusy.value = false
        }
    }

    class Factory(
        private val repository: TwinLinkRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ViewerViewModel(repository, preferencesRepository) as T
        }
    }
}
