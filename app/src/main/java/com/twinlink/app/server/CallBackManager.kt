package com.twinlink.app.server

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

class CallBackManager(private val context: Context) {

    fun placeCall(targetNumber: String, simSlot: Int = 0): Pair<Boolean, String> {
        val hasPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return false to "CALL_PHONE permission is not granted on A30s."
        }

        val cleanNumber = targetNumber.trim()
        if (cleanNumber.isEmpty()) {
            return false to "Target phone number is empty."
        }

        return try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val uri = Uri.fromParts("tel", cleanNumber, null)
            val extras = Bundle()
            val handle = resolvePhoneAccountForSlot(telecomManager, simSlot)
            if (handle != null) {
                extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            }
            telecomManager.placeCall(uri, extras)
            val simNote = if (handle != null && simSlot in 1..2) " via SIM $simSlot" else ""
            true to "Placed call to $cleanNumber$simNote from A30s."
        } catch (_: SecurityException) {
            false to "SecurityException placing call — check CALL_PHONE permission."
        } catch (e: Throwable) {
            runCatching {
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$cleanNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true to "Started call to $cleanNumber on A30s."
            }.getOrElse {
                false to (e.localizedMessage ?: "Could not place call on A30s.")
            }
        }
    }

    private fun resolvePhoneAccountForSlot(
        telecomManager: TelecomManager,
        simSlot: Int
    ): PhoneAccountHandle? {
        if (simSlot !in 1..2) return null
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return null

        return runCatching {
            val accounts = telecomManager.callCapablePhoneAccounts
            accounts.getOrNull(simSlot - 1)
        }.getOrNull()
    }
}
