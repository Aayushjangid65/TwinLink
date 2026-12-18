package com.twinlink.app.server

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.twinlink.app.data.model.CallDirection
import com.twinlink.app.data.model.CallLogEntry
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class CallLogSyncManager(
    private val context: Context,
    private val repository: TwinLinkRepository
) {
    suspend fun syncRecentCalls(limit: Int = 100): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val hasCallLog = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_CALL_LOG
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasCallLog) error("READ_CALL_LOG permission not granted")

            val hasContacts = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED

            val simMap = loadSimSlotMap()
            val entries = mutableListOf<CallLogEntry>()
            val projection = arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DURATION,
                CallLog.Calls.DATE,
                CallLog.Calls.PHONE_ACCOUNT_ID
            )

            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idxNumber = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val idxName = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val idxType = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val idxDuration = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                val idxDate = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val idxAccountId = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)

                while (cursor.moveToNext() && entries.size < limit) {
                    val number = cursor.getString(idxNumber).orEmpty().trim()
                    val cachedName = cursor.getString(idxName).orEmpty().trim()
                    val rawType = cursor.getInt(idxType)
                    val duration = cursor.getLong(idxDuration)
                    val timestamp = cursor.getLong(idxDate)
                    val accountId = if (idxAccountId >= 0) cursor.getString(idxAccountId).orEmpty() else ""

                    val direction = when (rawType) {
                        CallLog.Calls.INCOMING_TYPE -> CallDirection.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallDirection.MISSED
                        else -> CallDirection.UNKNOWN
                    }

                    val resolvedName = if (cachedName.isNotBlank()) {
                        cachedName
                    } else if (hasContacts && number.isNotBlank()) {
                        lookupContactName(number)
                    } else {
                        ""
                    }

                    val simSlot = resolveSimSlot(accountId, simMap)
                    val deterministicId = buildDeterministicId(number, direction.name, timestamp)
                    entries.add(
                        CallLogEntry(
                            id = deterministicId,
                            number = number,
                            contactName = resolvedName,
                            type = direction.name,
                            durationSec = duration,
                            timestamp = timestamp,
                            simSlot = simSlot
                        )
                    )
                }
            }

            repository.upsertCallLogs(entries)
            entries.size
        }
    }

    private fun loadSimSlotMap(): Map<String, String> {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return emptyMap()

        return runCatching {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val subs = sm.activeSubscriptionInfoList.orEmpty()
            subs.associate { info ->
                info.subscriptionId.toString() to "SIM ${info.simSlotIndex + 1}"
            }
        }.getOrDefault(emptyMap())
    }

    private fun resolveSimSlot(accountId: String, simMap: Map<String, String>): String {
        if (accountId.isBlank()) return ""
        simMap[accountId]?.let { return it }
        simMap.entries.firstOrNull { (subId, _) -> accountId.contains(subId) }?.let { return it.value }
        return when {
            accountId.endsWith("0") -> "SIM 1"
            accountId.endsWith("1") -> "SIM 2"
            else -> ""
        }
    }

    private fun lookupContactName(phoneNumber: String): String {
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun buildDeterministicId(number: String, type: String, timestamp: Long): String {
        val normalized = number.filter { it.isDigit() || it == '+' }.ifBlank { "unknown" }
        val raw = "call_${timestamp}_${type}_$normalized"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
}
