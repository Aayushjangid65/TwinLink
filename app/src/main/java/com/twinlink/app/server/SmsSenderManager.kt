package com.twinlink.app.server

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.twinlink.app.data.model.SmsMessageEntry
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.UUID

class SmsSenderManager(
    private val context: Context,
    private val repository: TwinLinkRepository
) {
    suspend fun sendSms(
        targetNumber: String,
        body: String,
        simSlot: Int = 0
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return@withContext false to "SEND_SMS permission is not granted on A30s."
        }

        val cleanNumber = targetNumber.trim()
        val cleanBody = body.trim()
        if (cleanNumber.isEmpty() || cleanBody.isEmpty()) {
            return@withContext false to "Target number or SMS text is empty."
        }

        val action = "com.twinlink.app.SMS_SENT_${UUID.randomUUID()}"
        val sentDeferred = CompletableDeferred<Pair<Boolean, String>>()
        val simTag = if (simSlot in 1..2) " via SIM $simSlot" else ""

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val message = when (resultCode) {
                    Activity.RESULT_OK -> "SMS sent to $cleanNumber$simTag."
                    SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "SMS failed: generic radio error."
                    SmsManager.RESULT_ERROR_NO_SERVICE -> "SMS failed: no cellular service on A30s."
                    SmsManager.RESULT_ERROR_NULL_PDU -> "SMS failed: invalid PDU."
                    SmsManager.RESULT_ERROR_RADIO_OFF -> "SMS failed: cellular radio is off."
                    else -> "SMS failed with error code $resultCode."
                }
                if (!sentDeferred.isCompleted) {
                    sentDeferred.complete((resultCode == Activity.RESULT_OK) to message)
                }
            }
        }

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(action),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        try {
            val smsManager = resolveSmsManagerForSlot(simSlot)
            val parts = smsManager.divideMessage(cleanBody)
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            for (i in parts.indices) {
                val pi = PendingIntent.getBroadcast(
                    context,
                    i,
                    Intent(action).setPackage(context.packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                sentIntents.add(pi)
            }

            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(cleanNumber, null, parts, sentIntents, null)
            } else {
                smsManager.sendTextMessage(cleanNumber, null, cleanBody, sentIntents[0], null)
            }

            val outcome = withTimeoutOrNull(20_000L) {
                sentDeferred.await()
            } ?: (false to "Timed out waiting for SMS carrier confirmation.")

            if (outcome.first) {
                val now = System.currentTimeMillis()
                val bucket = now / 2000L
                val norm = cleanNumber.filter { it.isDigit() || it == '+' }.ifBlank { cleanNumber }
                val rawId = "sms_${bucket}_true_${norm}_${cleanBody.hashCode()}"
                val hash = MessageDigest.getInstance("SHA-256").digest(rawId.toByteArray())
                    .take(16).joinToString("") { "%02x".format(it) }

                runCatching {
                    repository.upsertSmsMessages(
                        listOf(
                            SmsMessageEntry(
                                id = hash,
                                address = cleanNumber,
                                contactName = "",
                                body = cleanBody,
                                timestamp = now,
                                isOutgoing = true,
                                simSlot = if (simSlot in 1..2) "SIM $simSlot" else ""
                            )
                        )
                    )
                }
            }

            outcome
        } catch (e: Throwable) {
            false to (e.localizedMessage ?: "Failed to send SMS.")
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private fun resolveSmsManagerForSlot(simSlot: Int): SmsManager {
        val subId = resolveSubscriptionId(simSlot)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subId != null) base.createForSubscriptionId(subId) else base
        } else {
            @Suppress("DEPRECATION")
            if (subId != null) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
        }
    }

    private fun resolveSubscriptionId(simSlot: Int): Int? {
        if (simSlot !in 1..2) return null
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return null

        return runCatching {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            sm.activeSubscriptionInfoList
                ?.firstOrNull { it.simSlotIndex == simSlot - 1 }
                ?.subscriptionId
        }.getOrNull()
    }
}
