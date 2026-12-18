package com.twinlink.app.server

import android.content.Context
import android.net.ConnectivityManager
import com.twinlink.app.IShizukuHotspotService
import kotlin.system.exitProcess

class ShizukuHotspotService(private val context: Context) : IShizukuHotspotService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun executeHotspotCommand(turnOn: Boolean): String {
        return try {
            val cmd = if (turnOn) {
                arrayOf("sh", "-c", "cmd tethering start wifi || service call tethering 4 i32 0")
            } else {
                arrayOf("sh", "-c", "cmd tethering stop wifi || service call tethering 5 i32 0")
            }
            val process = Runtime.getRuntime().exec(cmd)
            val exitCode = process.waitFor()
            val stderr = process.errorStream.bufferedReader().readText().trim()
            val stdout = process.inputStream.bufferedReader().readText().trim()

            if (exitCode == 0) {
                "OK: Shizuku hotspot ${if (turnOn) "ON" else "OFF"} $stdout".trim()
            } else {
                tryReflectionTethering(turnOn, stderr.ifBlank { stdout })
            }
        } catch (e: Throwable) {
            "ERROR: ${e.message ?: "Shizuku command failed"}"
        }
    }

    private fun tryReflectionTethering(turnOn: Boolean, priorError: String): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (!turnOn) {
                val stopMethod = cm.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType)
                stopMethod.invoke(cm, 0)
                "OK: Shizuku stopped Wi-Fi tethering via ConnectivityManager"
            } else {
                "ERROR: Shizuku shell cannot start tethering on this firmware ($priorError). Use AccessibilityService mode."
            }
        } catch (e: Throwable) {
            "ERROR: ${e.cause?.message ?: e.message ?: priorError}"
        }
    }
}
