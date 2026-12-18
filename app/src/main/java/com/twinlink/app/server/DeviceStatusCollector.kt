package com.twinlink.app.server

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.twinlink.app.data.model.DeviceStatus
import com.twinlink.app.data.model.LocationBreadcrumb
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

class DeviceStatusCollector(private val context: Context) {

    data class LocationSnapshot(
        val text: String,
        val lat: Double,
        val lng: Double,
        val accuracyMeters: Float,
        val updatedAt: Long
    )

    @Volatile
    private var cachedLocation: LocationSnapshot? = null

    fun collect(
        hotspotActiveOverride: Boolean? = null,
        hotspotSsid: String = "",
        hotspotPassword: String = "",
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7,
        lostModeActive: Boolean = false,
        lostModeMessage: String = "",
        lostModeContactNumber: String = "",
        simStateAlert: String = "",
        locationBreadcrumbs: List<LocationBreadcrumb> = emptyList()
    ): DeviceStatus {
        val (batteryPct, isCharging) = readBattery()
        val networkType = readNetworkType()
        val signalLevel = readSignalLevel()
        val mobileDataEnabled = readMobileDataEnabled()
        val isVolte = readIsVolte(networkType)
        val location = cachedLocation ?: getLastKnownLocationSnapshot(forceGeocode = false)

        return DeviceStatus(
            deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            batteryPercent = batteryPct,
            isCharging = isCharging,
            networkType = networkType,
            signalLevel = signalLevel,
            mobileDataEnabled = mobileDataEnabled,
            isVolte = isVolte,
            hotspotActive = hotspotActiveOverride,
            hotspotSsid = hotspotSsid,
            hotspotPassword = hotspotPassword,
            lastLocationText = location?.text.orEmpty(),
            lastLocationLat = location?.lat ?: 0.0,
            lastLocationLng = location?.lng ?: 0.0,
            lastLocationAccuracyMeters = location?.accuracyMeters ?: 0f,
            lastLocationUpdatedAt = location?.updatedAt ?: 0L,
            locationBreadcrumbs = locationBreadcrumbs,
            lostModeActive = lostModeActive,
            lostModeMessage = lostModeMessage,
            lostModeContactNumber = lostModeContactNumber,
            simStateAlert = simStateAlert,
            quietHoursEnabled = quietHoursEnabled,
            quietStartHour = quietStartHour,
            quietEndHour = quietEndHour,
            lastSeen = System.currentTimeMillis()
        )
    }

    fun readSimSignature(): String {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return ""

        return runCatching {
            val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val active = subManager.activeSubscriptionInfoList.orEmpty()
            if (active.isEmpty()) {
                "NONE"
            } else {
                active.sortedBy { it.simSlotIndex }.joinToString(",") { info ->
                    val token = info.iccId?.takeIf { it.isNotBlank() } ?: info.subscriptionId.toString()
                    "${info.simSlotIndex}:$token"
                }
            }
        }.getOrDefault("")
    }

    suspend fun refreshLocation(
        forceFreshFix: Boolean = true,
        forceGeocode: Boolean = true
    ): LocationSnapshot? {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return cachedLocation

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var resolved: Location? = null

        if (forceFreshFix && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val provider = if (hasFine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                LocationManager.GPS_PROVIDER
            } else {
                LocationManager.NETWORK_PROVIDER
            }
            resolved = withTimeoutOrNull(5_000L) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(
                            provider,
                            signal,
                            ContextCompat.getMainExecutor(context)
                        ) { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }

        if (resolved == null) {
            return getLastKnownLocationSnapshot(forceGeocode = forceGeocode)
        }
        return resolveAndCacheLocation(resolved, forceGeocode = forceGeocode)
    }

    fun getLastKnownLocationSnapshot(forceGeocode: Boolean = false): LocationSnapshot? {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return cachedLocation

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            if (loc != null && (best == null || loc.time > best.time)) {
                best = loc
            }
        }

        val resolved = best ?: return cachedLocation
        return resolveAndCacheLocation(resolved, forceGeocode = forceGeocode)
    }

    private fun resolveAndCacheLocation(resolved: Location, forceGeocode: Boolean): LocationSnapshot {
        val existing = cachedLocation
        if (!forceGeocode && existing != null && existing.updatedAt == resolved.time) {
            return existing
        }

        val fallbackCoords = "%.4f, %.4f".format(Locale.US, resolved.latitude, resolved.longitude)
        val label = runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addr = geocoder.getFromLocation(resolved.latitude, resolved.longitude, 1)?.firstOrNull()
            listOfNotNull(
                addr?.subLocality ?: addr?.thoroughfare,
                addr?.locality ?: addr?.subAdminArea,
                addr?.adminArea
            ).distinct().joinToString(", ").ifBlank { fallbackCoords }
        }.getOrDefault(fallbackCoords)

        return LocationSnapshot(
            text = label,
            lat = resolved.latitude,
            lng = resolved.longitude,
            accuracyMeters = resolved.accuracy,
            updatedAt = if (resolved.time > 0L) resolved.time else System.currentTimeMillis()
        ).also { cachedLocation = it }
    }

    private fun readBattery(): Pair<Int, Boolean> {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return percent to charging
    }

    private fun readNetworkType(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return "Offline"

        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> readCellularGeneration()
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }

    private fun readMobileDataEnabled(): Boolean {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPhoneState) {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val enabled = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tm.isDataEnabled else true
            }.getOrNull()
            if (enabled != null) return enabled
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        }
    }

    private fun readIsVolte(networkType: String): Boolean {
        if (networkType.contains("LTE", ignoreCase = true) || networkType.contains("5G", ignoreCase = true)) {
            return true
        }
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return false
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        return runCatching {
            @Suppress("DEPRECATION")
            tm.dataNetworkType == TelephonyManager.NETWORK_TYPE_LTE ||
                tm.dataNetworkType == TelephonyManager.NETWORK_TYPE_NR
        }.getOrDefault(false)
    }

    private fun readCellularGeneration(): String {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return "Mobile Data"

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        return try {
            @Suppress("DEPRECATION")
            when (tm.dataNetworkType) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_UMTS,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA -> "3G"
                TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                else -> "Mobile Data"
            }
        } catch (_: SecurityException) {
            "Mobile Data"
        }
    }

    private fun readSignalLevel(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return 0
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        return runCatching {
            tm.signalStrength?.level?.coerceIn(0, 4) ?: 0
        }.getOrDefault(0)
    }
}
