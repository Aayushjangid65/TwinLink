package com.twinlink.app.server

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.twinlink.app.BuildConfig
import com.twinlink.app.IShizukuHotspotService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

class ShizukuHotspotManager(private val context: Context) {

    fun isShizukuAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasShizukuPermission(): Boolean {
        if (!isShizukuAvailable()) return false
        return runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun requestPermission(requestCode: Int = 4001) {
        if (isShizukuAvailable() && !hasShizukuPermission()) {
            Shizuku.requestPermission(requestCode)
        }
    }

    suspend fun toggleHotspot(turnOn: Boolean): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isShizukuAvailable()) {
            return@withContext false to "Shizuku service is not running."
        }
        if (!hasShizukuPermission()) {
            return@withContext false to "Shizuku permission is not granted for TwinLink."
        }

        val serviceDeferred = CompletableDeferred<IShizukuHotspotService?>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context, ShizukuHotspotService::class.java)
        )
            .daemon(false)
            .processNameSuffix("hotspot_shizuku")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                serviceDeferred.complete(IShizukuHotspotService.Stub.asInterface(binder))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!serviceDeferred.isCompleted) {
                    serviceDeferred.complete(null)
                }
            }
        }

        try {
            Shizuku.bindUserService(args, connection)
            val service = withTimeoutOrNull(5_000L) { serviceDeferred.await() }
                ?: return@withContext false to "Timed out binding Shizuku hotspot service."

            val rawResult = service.executeHotspotCommand(turnOn)
            if (rawResult.startsWith("OK:")) {
                true to rawResult.removePrefix("OK:").trim()
            } else {
                false to rawResult.removePrefix("ERROR:").trim()
            }
        } catch (e: Throwable) {
            false to (e.message ?: "Shizuku execution failed.")
        } finally {
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }
}
