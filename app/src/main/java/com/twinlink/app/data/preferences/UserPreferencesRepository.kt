package com.twinlink.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.data.model.LocationBreadcrumb
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "twinlink_prefs")

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val DEVICE_MODE = stringPreferencesKey("device_mode")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val USE_SHIZUKU_HOTSPOT = booleanPreferencesKey("use_shizuku_hotspot")
        val HOTSPOT_TIMER_MINUTES = intPreferencesKey("hotspot_timer_minutes")
        val HOTSPOT_SSID = stringPreferencesKey("hotspot_ssid")
        val HOTSPOT_PASSWORD = stringPreferencesKey("hotspot_password")
        val LAST_ALERTED_SMS_TS = longPreferencesKey("last_alerted_sms_ts")
        val LAST_ALERTED_MISSED_CALL_TS = longPreferencesKey("last_alerted_missed_call_ts")
        val LAST_ALERTED_NOTIF_TS = longPreferencesKey("last_alerted_notif_ts")
        val LAST_ALERTED_INCOMING_CALL_TS = longPreferencesKey("last_alerted_incoming_call_ts")
        val APP_PIN_HASH = stringPreferencesKey("app_pin_hash")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val WRAPPED_SYNC_KEY = stringPreferencesKey("wrapped_sync_key")
        val LAST_KNOWN_HOTSPOT = booleanPreferencesKey("last_known_hotspot")
        val AUTO_PURGE_OTP_24H = booleanPreferencesKey("auto_purge_otp_24h")
        val LAST_OTP_PURGE_TS = longPreferencesKey("last_otp_purge_ts")
        val HOTSPOT_DATA_LIMIT_MB = intPreferencesKey("hotspot_data_limit_mb")
        val DAILY_DATA_DATE = stringPreferencesKey("daily_data_date")
        val DAILY_DATA_USED_BYTES = longPreferencesKey("daily_data_used_bytes")
        val LAST_MOBILE_BYTES = longPreferencesKey("last_mobile_bytes")
        val QUICK_REPLY_TEMPLATES = stringPreferencesKey("quick_reply_templates")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START_HOUR = intPreferencesKey("quiet_start_hour")
        val QUIET_END_HOUR = intPreferencesKey("quiet_end_hour")
        val VIP_CONTACTS = stringPreferencesKey("vip_contacts")
        val LOST_MODE_ACTIVE = booleanPreferencesKey("lost_mode_active")
        val LOST_MODE_MESSAGE = stringPreferencesKey("lost_mode_message")
        val LOST_MODE_CONTACT = stringPreferencesKey("lost_mode_contact")
        val LAST_SIM_SIGNATURE = stringPreferencesKey("last_sim_signature")
        val SIM_STATE_ALERT = stringPreferencesKey("sim_state_alert")
        val LAST_GASP_PING_SENT = booleanPreferencesKey("last_gasp_ping_sent")
        val LOCATION_BREADCRUMBS = stringPreferencesKey("location_breadcrumbs")
    }

    val deviceModeFlow: Flow<DeviceMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.DEVICE_MODE] ?: DeviceMode.UNSET.name
        runCatching { DeviceMode.valueOf(raw) }.getOrDefault(DeviceMode.UNSET)
    }

    val appThemeModeFlow: Flow<AppThemeMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.APP_THEME_MODE] ?: AppThemeMode.SYSTEM.name
        runCatching { AppThemeMode.valueOf(raw) }.getOrDefault(AppThemeMode.SYSTEM)
    }

    val useShizukuHotspotFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.USE_SHIZUKU_HOTSPOT] ?: false
    }

    val hotspotTimerMinutesFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.HOTSPOT_TIMER_MINUTES] ?: 60
    }

    val hotspotDataLimitMbFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.HOTSPOT_DATA_LIMIT_MB] ?: 1024
    }

    val autoPurgeOtp24hFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_PURGE_OTP_24H] ?: true
    }

    val quickReplyTemplatesFlow: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.QUICK_REPLY_TEMPLATES]
        if (raw.isNullOrBlank()) DEFAULT_QUICK_REPLIES
        else raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { DEFAULT_QUICK_REPLIES }
    }

    val quietHoursEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.QUIET_HOURS_ENABLED] ?: false
    }

    val quietHoursRangeFlow: Flow<Pair<Int, Int>> = context.dataStore.data.map { prefs ->
        val start = (prefs[Keys.QUIET_START_HOUR] ?: 23).coerceIn(0, 23)
        val end = (prefs[Keys.QUIET_END_HOUR] ?: 7).coerceIn(0, 23)
        start to end
    }

    val vipContactsFlow: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.VIP_CONTACTS]
        if (raw == null) DEFAULT_VIP_CONTACTS
        else raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    val hotspotSsidFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.HOTSPOT_SSID] ?: ""
    }

    val hotspotPasswordFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.HOTSPOT_PASSWORD] ?: ""
    }

    val appPinHashFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.APP_PIN_HASH]
    }

    val biometricEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.BIOMETRIC_ENABLED] ?: false
    }

    val wrappedSyncKeyFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.WRAPPED_SYNC_KEY]
    }

    suspend fun setDeviceMode(mode: DeviceMode) {
        context.dataStore.edit { it[Keys.DEVICE_MODE] = mode.name }
    }

    suspend fun setAppThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.APP_THEME_MODE] = mode.name }
    }

    suspend fun setUseShizukuHotspot(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_SHIZUKU_HOTSPOT] = enabled }
    }

    suspend fun setHotspotTimerMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.HOTSPOT_TIMER_MINUTES] = minutes }
    }

    suspend fun setHotspotDataLimitMb(limitMb: Int) {
        context.dataStore.edit { it[Keys.HOTSPOT_DATA_LIMIT_MB] = limitMb.coerceAtLeast(0) }
    }

    suspend fun getHotspotDataLimitMbOnce(): Int =
        context.dataStore.data.first()[Keys.HOTSPOT_DATA_LIMIT_MB] ?: 1024

    suspend fun recordMobileTrafficSample(currentMobileBytes: Long, todayDate: String): Long {
        var usedMb = 0L
        context.dataStore.edit { prefs ->
            val storedDate = prefs[Keys.DAILY_DATA_DATE] ?: ""
            var usedBytes = if (storedDate == todayDate) (prefs[Keys.DAILY_DATA_USED_BYTES] ?: 0L) else 0L
            val prevMobile = prefs[Keys.LAST_MOBILE_BYTES] ?: -1L

            if (currentMobileBytes >= 0L && prevMobile >= 0L && currentMobileBytes >= prevMobile && storedDate == todayDate) {
                usedBytes += (currentMobileBytes - prevMobile)
            }

            prefs[Keys.DAILY_DATA_DATE] = todayDate
            prefs[Keys.DAILY_DATA_USED_BYTES] = usedBytes
            if (currentMobileBytes >= 0L) {
                prefs[Keys.LAST_MOBILE_BYTES] = currentMobileBytes
            }
            usedMb = usedBytes / (1024L * 1024L)
        }
        return usedMb
    }

    suspend fun setAutoPurgeOtp24h(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PURGE_OTP_24H] = enabled }
    }

    suspend fun getLastOtpPurgeTimestamp(): Long =
        context.dataStore.data.first()[Keys.LAST_OTP_PURGE_TS] ?: 0L

    suspend fun setLastOtpPurgeTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_OTP_PURGE_TS] = ts }
    }

    suspend fun addQuickReplyTemplate(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.QUICK_REPLY_TEMPLATES]
                ?.split("\n")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: DEFAULT_QUICK_REPLIES
            if (clean !in current) {
                prefs[Keys.QUICK_REPLY_TEMPLATES] = (listOf(clean) + current).take(8).joinToString("\n")
            }
        }
    }

    suspend fun removeQuickReplyTemplate(text: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.QUICK_REPLY_TEMPLATES]
                ?.split("\n")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: DEFAULT_QUICK_REPLIES
            val next = current.filterNot { it == text }
            prefs[Keys.QUICK_REPLY_TEMPLATES] = (next.ifEmpty { DEFAULT_QUICK_REPLIES }).joinToString("\n")
        }
    }

    suspend fun setHotspotCredentials(ssid: String, password: String) {
        context.dataStore.edit {
            it[Keys.HOTSPOT_SSID] = ssid.trim()
            it[Keys.HOTSPOT_PASSWORD] = password.trim()
        }
    }

    suspend fun getHotspotCredentialsOnce(): Pair<String, String> {
        val prefs = context.dataStore.data.first()
        return (prefs[Keys.HOTSPOT_SSID] ?: "") to (prefs[Keys.HOTSPOT_PASSWORD] ?: "")
    }

    suspend fun setAppPinHash(hash: String) {
        context.dataStore.edit { it[Keys.APP_PIN_HASH] = hash }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setWrappedSyncKey(wrapped: String) {
        context.dataStore.edit { it[Keys.WRAPPED_SYNC_KEY] = wrapped }
    }

    suspend fun getWrappedSyncKeyOnce(): String? = context.dataStore.data.first()[Keys.WRAPPED_SYNC_KEY]

    suspend fun lastKnownHotspotActiveOnce(): Boolean = context.dataStore.data.first()[Keys.LAST_KNOWN_HOTSPOT] ?: false

    suspend fun setLastKnownHotspotActive(active: Boolean) {
        context.dataStore.edit { it[Keys.LAST_KNOWN_HOTSPOT] = active }
    }

    suspend fun getLastAlertedSmsTimestamp(): Long =
        context.dataStore.data.first()[Keys.LAST_ALERTED_SMS_TS] ?: 0L

    suspend fun setLastAlertedSmsTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_ALERTED_SMS_TS] = ts }
    }

    suspend fun getLastAlertedMissedCallTimestamp(): Long =
        context.dataStore.data.first()[Keys.LAST_ALERTED_MISSED_CALL_TS] ?: 0L

    suspend fun setLastAlertedMissedCallTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_ALERTED_MISSED_CALL_TS] = ts }
    }

    suspend fun getLastAlertedNotifTimestamp(): Long =
        context.dataStore.data.first()[Keys.LAST_ALERTED_NOTIF_TS] ?: 0L

    suspend fun setLastAlertedNotifTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_ALERTED_NOTIF_TS] = ts }
    }

    suspend fun getLastAlertedIncomingCallTimestamp(): Long =
        context.dataStore.data.first()[Keys.LAST_ALERTED_INCOMING_CALL_TS] ?: 0L

    suspend fun setLastAlertedIncomingCallTimestamp(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_ALERTED_INCOMING_CALL_TS] = ts }
    }

    suspend fun setQuietHoursSchedule(enabled: Boolean, startHour: Int, endHour: Int) {
        context.dataStore.edit {
            it[Keys.QUIET_HOURS_ENABLED] = enabled
            it[Keys.QUIET_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.QUIET_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun getQuietHoursOnce(): Triple<Boolean, Int, Int> {
        val prefs = context.dataStore.data.first()
        return Triple(
            prefs[Keys.QUIET_HOURS_ENABLED] ?: false,
            (prefs[Keys.QUIET_START_HOUR] ?: 23).coerceIn(0, 23),
            (prefs[Keys.QUIET_END_HOUR] ?: 7).coerceIn(0, 23)
        )
    }

    suspend fun toggleVipContact(identifier: String) {
        val clean = identifier.trim()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.VIP_CONTACTS]
            val current = if (raw == null) DEFAULT_VIP_CONTACTS
            else raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            val next = if (current.any { it.equals(clean, ignoreCase = true) }) {
                current.filterNot { it.equals(clean, ignoreCase = true) }
            } else {
                listOf(clean) + current
            }
            prefs[Keys.VIP_CONTACTS] = next.joinToString("\n")
        }
    }

    val lostModeFlow: Flow<Triple<Boolean, String, String>> = context.dataStore.data.map { prefs ->
        Triple(
            prefs[Keys.LOST_MODE_ACTIVE] ?: false,
            prefs[Keys.LOST_MODE_MESSAGE] ?: "",
            prefs[Keys.LOST_MODE_CONTACT] ?: ""
        )
    }

    suspend fun setLostMode(enabled: Boolean, message: String, contactNumber: String) {
        context.dataStore.edit {
            it[Keys.LOST_MODE_ACTIVE] = enabled
            it[Keys.LOST_MODE_MESSAGE] = if (enabled) message.trim() else ""
            it[Keys.LOST_MODE_CONTACT] = if (enabled) contactNumber.trim() else ""
        }
    }

    suspend fun getLostModeOnce(): Triple<Boolean, String, String> = lostModeFlow.first()

    suspend fun getLastSimSignatureOnce(): String =
        context.dataStore.data.first()[Keys.LAST_SIM_SIGNATURE] ?: ""

    suspend fun setLastSimSignature(signature: String) {
        context.dataStore.edit { it[Keys.LAST_SIM_SIGNATURE] = signature }
    }

    suspend fun getSimStateAlertOnce(): String =
        context.dataStore.data.first()[Keys.SIM_STATE_ALERT] ?: ""

    suspend fun setSimStateAlert(alert: String) {
        context.dataStore.edit { it[Keys.SIM_STATE_ALERT] = alert }
    }

    suspend fun getLastGaspPingSentOnce(): Boolean =
        context.dataStore.data.first()[Keys.LAST_GASP_PING_SENT] ?: false

    suspend fun setLastGaspPingSent(sent: Boolean) {
        context.dataStore.edit { it[Keys.LAST_GASP_PING_SENT] = sent }
    }

    suspend fun recordLocationBreadcrumb(breadcrumb: LocationBreadcrumb): List<LocationBreadcrumb> {
        var result: List<LocationBreadcrumb> = emptyList()
        context.dataStore.edit { prefs ->
            val current = decodeBreadcrumbs(prefs[Keys.LOCATION_BREADCRUMBS].orEmpty())
            val latest = current.firstOrNull()
            val isDuplicate = latest != null &&
                kotlin.math.abs(latest.timestamp - breadcrumb.timestamp) < 60_000L &&
                latest.text == breadcrumb.text
            val next = if (isDuplicate) current else (listOf(breadcrumb) + current).take(8)
            prefs[Keys.LOCATION_BREADCRUMBS] = encodeBreadcrumbs(next)
            result = next
        }
        return result
    }

    suspend fun getLocationBreadcrumbsOnce(): List<LocationBreadcrumb> {
        val raw = context.dataStore.data.first()[Keys.LOCATION_BREADCRUMBS].orEmpty()
        return decodeBreadcrumbs(raw)
    }

    private fun encodeBreadcrumbs(items: List<LocationBreadcrumb>): String {
        return items.joinToString("\n") { item ->
            val safeText = item.text.replace("|", " ").replace("\n", " ")
            "$safeText|${item.lat}|${item.lng}|${item.accuracyMeters}|${item.batteryPercent}|${item.timestamp}"
        }
    }

    private fun decodeBreadcrumbs(raw: String): List<LocationBreadcrumb> {
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 6) return@mapNotNull null
            LocationBreadcrumb(
                text = parts[0],
                lat = parts[1].toDoubleOrNull() ?: 0.0,
                lng = parts[2].toDoubleOrNull() ?: 0.0,
                accuracyMeters = parts[3].toFloatOrNull() ?: 0f,
                batteryPercent = parts[4].toIntOrNull() ?: -1,
                timestamp = parts[5].toLongOrNull() ?: 0L
            )
        }
    }

    suspend fun getDeviceModeOnce(): DeviceMode = deviceModeFlow.first()

    companion object {
        val DEFAULT_QUICK_REPLIES = listOf(
            "I'll call you back shortly.",
            "In a meeting, will call in 15 mins.",
            "Driving right now, please text.",
            "On my way!"
        )
        val DEFAULT_VIP_CONTACTS = listOf("Mom")

        fun isWithinQuietHours(hourOfDay: Int, startHour: Int, endHour: Int): Boolean {
            if (startHour == endHour) return false
            return if (startHour < endHour) {
                hourOfDay in startHour until endHour
            } else {
                hourOfDay >= startHour || hourOfDay < endHour
            }
        }

        fun isVipMatch(vipList: List<String>, name: String, number: String): Boolean {
            if (vipList.isEmpty()) return false
            val cleanName = name.trim()
            val digits = number.filter { it.isDigit() }
            val tail = if (digits.length > 7) digits.takeLast(10) else digits
            return vipList.any { vip ->
                val v = vip.trim()
                if (v.isEmpty()) return@any false
                val vipDigits = v.filter { it.isDigit() }
                (cleanName.isNotEmpty() && cleanName.equals(v, ignoreCase = true)) ||
                    (tail.isNotEmpty() && vipDigits.isNotEmpty() && (tail.endsWith(vipDigits) || vipDigits.endsWith(tail))) ||
                    (number.isNotBlank() && number.equals(v, ignoreCase = true))
            }
        }
    }
}
