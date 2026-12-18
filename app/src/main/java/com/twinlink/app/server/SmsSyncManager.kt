package com.twinlink.app.server

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.twinlink.app.data.model.SmsMessageEntry
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class SmsSyncManager(
    private val context: Context,
    private val repository: TwinLinkRepository
) {
    suspend fun syncRecentSms(limit: Int = 200): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val hasReadSms = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_SMS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasReadSms) error("READ_SMS permission not granted")

            val hasContacts = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED

            val simMap = loadSimSlotMap()
            val contactCache = mutableMapOf<String, String>()
            val messages = mutableListOf<SmsMessageEntry>()

            val projection = arrayOf(
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.SUBSCRIPTION_ID
            )

            val selection = "${Telephony.Sms.TYPE} IN (?, ?)"
            val selectionArgs = arrayOf(
                Telephony.Sms.MESSAGE_TYPE_INBOX.toString(),
                Telephony.Sms.MESSAGE_TYPE_SENT.toString()
            )

            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idxAddress = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val idxBody = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val idxDate = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val idxType = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val idxSub = cursor.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

                while (cursor.moveToNext() && messages.size < limit) {
                    val address = cursor.getString(idxAddress).orEmpty().trim()
                    val body = cursor.getString(idxBody).orEmpty()
                    val timestamp = cursor.getLong(idxDate)
                    val type = cursor.getInt(idxType)
                    val isOutgoing = type == Telephony.Sms.MESSAGE_TYPE_SENT
                    val subId = if (idxSub >= 0) cursor.getInt(idxSub) else -1
                    val simSlot = simMap[subId].orEmpty()

                    val contactName = if (hasContacts && address.isNotBlank()) {
                        contactCache.getOrPut(address) { lookupContactName(address) }
                    } else {
                        ""
                    }

                    messages.add(
                        SmsMessageEntry(
                            id = buildDeterministicId(address, body, timestamp, isOutgoing),
                            address = address,
                            contactName = contactName,
                            body = body,
                            timestamp = timestamp,
                            isOutgoing = isOutgoing,
                            simSlot = simSlot
                        )
                    )
                }
            }

            repository.upsertSmsMessages(messages)
            messages.size
        }
    }

    suspend fun uploadSingleIncomingSms(
        address: String,
        body: String,
        timestamp: Long,
        subscriptionId: Int = -1
    ) = withContext(Dispatchers.IO) {
        val hasContacts = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        val contactName = if (hasContacts && address.isNotBlank()) {
            lookupContactName(address)
        } else {
            ""
        }

        val simSlot = loadSimSlotMap()[subscriptionId].orEmpty()

        val entry = SmsMessageEntry(
            id = buildDeterministicId(address, body, timestamp, isOutgoing = false),
            address = address,
            contactName = contactName,
            body = body,
            timestamp = timestamp,
            isOutgoing = false,
            simSlot = simSlot
        )
        repository.upsertSmsMessages(listOf(entry))
    }

    private fun loadSimSlotMap(): Map<Int, String> {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return emptyMap()

        return runCatching {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            sm.activeSubscriptionInfoList.orEmpty().associate { info ->
                info.subscriptionId to "SIM ${info.simSlotIndex + 1}"
            }
        }.getOrDefault(emptyMap())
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

    private fun buildDeterministicId(
        address: String,
        body: String,
        timestamp: Long,
        isOutgoing: Boolean
    ): String {
        val bucketedTime = timestamp / 2000L
        val normalizedAddr = address.filter { it.isDigit() || it == '+' }.ifBlank { address }
        val raw = "sms_${bucketedTime}_${isOutgoing}_${normalizedAddr}_${body.hashCode()}"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
}
