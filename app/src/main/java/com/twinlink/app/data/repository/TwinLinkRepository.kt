package com.twinlink.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.twinlink.app.data.model.CallLogEntry
import com.twinlink.app.data.model.CommandExecutionStatus
import com.twinlink.app.data.model.CommandType
import com.twinlink.app.data.model.DeviceCommand
import com.twinlink.app.data.model.DeviceStatus
import com.twinlink.app.data.model.LocationBreadcrumb
import com.twinlink.app.data.model.MirroredNotification
import com.twinlink.app.data.model.SmsMessageEntry
import com.twinlink.app.security.KeystoreCryptoManager
import com.twinlink.app.viewer.OtpExtractor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class TwinLinkRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val crypto: KeystoreCryptoManager
) {
    private fun uidOrNull(): String? = auth.currentUser?.uid
    private fun userRoot(uid: String) = firestore.collection("users").document(uid)

    suspend fun saveFcmToken(token: String, deviceMode: String) {
        val uid = uidOrNull() ?: return
        userRoot(uid)
            .collection("status")
            .document("fcmTokens")
            .set(mapOf(deviceMode to token, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()
    }

    suspend fun upsertCallLogs(entries: List<CallLogEntry>) {
        val uid = uidOrNull() ?: return
        if (entries.isEmpty()) return

        entries.chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            val collection = userRoot(uid).collection("callLogs")
            chunk.forEach { entry ->
                val encrypted = entry.copy(
                    number = crypto.encrypt(entry.number),
                    contactName = crypto.encrypt(entry.contactName)
                )
                batch.set(collection.document(entry.id), encrypted, SetOptions.merge())
            }
            batch.commit().await()
        }
    }

    suspend fun upsertSmsMessages(messages: List<SmsMessageEntry>) {
        val uid = uidOrNull() ?: return
        if (messages.isEmpty()) return

        messages.chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            val collection = userRoot(uid).collection("sms")
            chunk.forEach { msg ->
                val encrypted = msg.copy(
                    address = crypto.encrypt(msg.address),
                    contactName = crypto.encrypt(msg.contactName),
                    body = crypto.encrypt(msg.body)
                )
                batch.set(collection.document(msg.id), encrypted, SetOptions.merge())
            }
            batch.commit().await()
        }
    }

    suspend fun upsertMirroredNotification(notif: MirroredNotification) {
        val uid = uidOrNull() ?: return
        val encrypted = notif.copy(
            title = crypto.encrypt(notif.title),
            text = crypto.encrypt(notif.text)
        )
        userRoot(uid)
            .collection("notifications")
            .document(notif.id)
            .set(encrypted, SetOptions.merge())
            .await()
    }

    suspend fun updateDeviceStatus(status: DeviceStatus) {
        val uid = uidOrNull() ?: return
        val encrypted = status.copy(
            hotspotSsid = crypto.encrypt(status.hotspotSsid),
            hotspotPassword = crypto.encrypt(status.hotspotPassword),
            incomingCallerName = crypto.encrypt(status.incomingCallerName),
            incomingCallerNumber = crypto.encrypt(status.incomingCallerNumber),
            lastLocationText = crypto.encrypt(status.lastLocationText),
            lostModeMessage = crypto.encrypt(status.lostModeMessage),
            lostModeContactNumber = crypto.encrypt(status.lostModeContactNumber),
            simStateAlert = crypto.encrypt(status.simStateAlert),
            locationBreadcrumbs = status.locationBreadcrumbs.map { b ->
                b.copy(text = crypto.encrypt(b.text))
            }
        )
        userRoot(uid)
            .collection("status")
            .document(DEVICE_STATUS_DOC_ID)
            .set(encrypted, SetOptions.merge())
            .await()
    }

    suspend fun updateIncomingCallState(
        active: Boolean,
        callerName: String = "",
        callerNumber: String = "",
        simSlot: String = "",
        startedAt: Long = System.currentTimeMillis()
    ) {
        val uid = uidOrNull() ?: return
        userRoot(uid)
            .collection("status")
            .document(DEVICE_STATUS_DOC_ID)
            .set(
                mapOf(
                    "incomingCallActive" to active,
                    "incomingCallerName" to if (active) crypto.encrypt(callerName) else "",
                    "incomingCallerNumber" to if (active) crypto.encrypt(callerNumber) else "",
                    "incomingCallSim" to if (active) simSlot else "",
                    "incomingCallStartedAt" to if (active) startedAt else 0L,
                    "lastSeen" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun deleteExpiredOtpMessages(maxAgeMs: Long = 86_400_000L): Result<Int> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val cutoff = System.currentTimeMillis() - maxAgeMs
        val snapshot = userRoot(uid)
            .collection("sms")
            .whereLessThan("timestamp", cutoff)
            .limit(250)
            .get()
            .await()

        val expiredOtpDocs = snapshot.documents.filter { doc ->
            val msg = doc.toObject(SmsMessageEntry::class.java) ?: return@filter false
            if (msg.isOutgoing) return@filter false
            val plainBody = crypto.decrypt(msg.body)
            OtpExtractor.extractOtp(plainBody) != null
        }

        expiredOtpDocs.chunked(200).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { doc -> batch.delete(doc.reference) }
            batch.commit().await()
        }
        expiredOtpDocs.size
    }

    suspend fun updateHotspotState(active: Boolean, autoOffAt: Long = 0L) {
        val uid = uidOrNull() ?: return
        userRoot(uid)
            .collection("status")
            .document(DEVICE_STATUS_DOC_ID)
            .set(
                mapOf(
                    "hotspotActive" to active,
                    "hotspotAutoOffAt" to if (active) autoOffAt else 0L,
                    "lastSeen" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun updateRingingState(isRinging: Boolean) {
        val uid = uidOrNull() ?: return
        userRoot(uid)
            .collection("status")
            .document(DEVICE_STATUS_DOC_ID)
            .set(
                mapOf("isRinging" to isRinging, "lastSeen" to System.currentTimeMillis()),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun sendHotspotCommand(turnOn: Boolean, autoOffMinutes: Int): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val type = if (turnOn) CommandType.HOTSPOT_ON else CommandType.HOTSPOT_OFF
        val command = DeviceCommand(
            id = docRef.id,
            type = type.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Queued on Viewer (A34)",
            autoOffMinutes = if (turnOn) autoOffMinutes else 0,
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendSilenceRingerCommand(): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.SILENCE_RINGER.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Silencing incoming ringer on A30s...",
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendDataLimitCommand(limitMb: Int): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val label = if (limitMb <= 0) "Unlimited" else "${limitMb} MB"
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.SET_DATA_LIMIT.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Setting daily hotspot data cap to $label",
            autoOffMinutes = limitMb.coerceAtLeast(0),
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendSmsCommand(targetNumber: String, smsText: String, simSlot: Int = 0): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val cleanNumber = targetNumber.trim()
        val cleanBody = smsText.trim()
        require(cleanNumber.isNotEmpty()) { "Recipient number cannot be empty" }
        require(cleanBody.isNotEmpty()) { "Message text cannot be empty" }

        val simLabel = if (simSlot in 1..2) " (SIM $simSlot)" else ""
        val docRef = userRoot(uid).collection("commands").document()
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.SEND_SMS.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Queued SMS command$simLabel",
            targetNumber = crypto.encrypt(cleanNumber),
            smsText = crypto.encrypt(cleanBody),
            simSlot = simSlot.coerceIn(0, 2),
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendCallBackCommand(targetNumber: String, simSlot: Int = 0): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val cleanNumber = targetNumber.trim()
        require(cleanNumber.isNotEmpty()) { "Phone number cannot be empty" }

        val simLabel = if (simSlot in 1..2) " via SIM $simSlot" else ""
        val docRef = userRoot(uid).collection("commands").document()
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.CALL_NUMBER.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Queued call command$simLabel",
            targetNumber = crypto.encrypt(cleanNumber),
            simSlot = simSlot.coerceIn(0, 2),
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendRingCommand(startRinging: Boolean, flashAndVibrate: Boolean = true): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val type = if (startRinging) CommandType.RING_PHONE else CommandType.STOP_RING
        val command = DeviceCommand(
            id = docRef.id,
            type = type.name,
            status = CommandExecutionStatus.PENDING.name,
            message = if (startRinging) {
                if (flashAndVibrate) "Ringing A30s + Flashlight strobe..." else "Ringing A30s..."
            } else {
                "Stopping A30s alarm..."
            },
            flashAndVibrate = flashAndVibrate,
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendLocatePhoneCommand(): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.LOCATE_PHONE.name,
            status = CommandExecutionStatus.PENDING.name,
            message = "Requesting fresh GPS fix from A30s...",
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendLostModeCommand(
        enabled: Boolean,
        message: String = "",
        contactNumber: String = ""
    ): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val cleanMsg = message.trim()
        val cleanContact = contactNumber.trim()
        val type = if (enabled) CommandType.LOST_MODE_ON else CommandType.LOST_MODE_OFF
        val command = DeviceCommand(
            id = docRef.id,
            type = type.name,
            status = CommandExecutionStatus.PENDING.name,
            message = if (enabled) "Activating Lost Mode banner on A30s..." else "Disabling Lost Mode on A30s...",
            lostMessage = if (enabled) crypto.encrypt(cleanMsg) else "",
            lostContactNumber = if (enabled) crypto.encrypt(cleanContact) else "",
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun sendQuietHoursCommand(enabled: Boolean, startHour: Int, endHour: Int): Result<DeviceCommand> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val docRef = userRoot(uid).collection("commands").document()
        val command = DeviceCommand(
            id = docRef.id,
            type = CommandType.SET_QUIET_HOURS.name,
            status = CommandExecutionStatus.PENDING.name,
            message = if (enabled) "Syncing overnight quiet hours (${startHour}:00–${endHour}:00)" else "Disabling overnight quiet hours",
            quietEnabled = enabled,
            quietStartHour = startHour.coerceIn(0, 23),
            quietEndHour = endHour.coerceIn(0, 23),
            createdAt = System.currentTimeMillis()
        )
        docRef.set(command).await()
        command
    }

    suspend fun clearMirroredNotifications(): Result<Int> = runCatching {
        val uid = uidOrNull() ?: error("Not signed in")
        val snapshot = userRoot(uid)
            .collection("notifications")
            .limit(200)
            .get()
            .await()
        snapshot.documents.chunked(200).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { doc -> batch.delete(doc.reference) }
            batch.commit().await()
        }
        snapshot.size()
    }

    suspend fun updateCommandResult(
        commandId: String,
        status: CommandExecutionStatus,
        message: String
    ) {
        val uid = uidOrNull() ?: return
        userRoot(uid)
            .collection("commands")
            .document(commandId)
            .set(
                mapOf(
                    "status" to status.name,
                    "message" to message,
                    "executedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
            .await()
    }

    fun observePendingCommands(): Flow<List<DeviceCommand>> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration: ListenerRegistration = userRoot(uid)
            .collection("commands")
            .whereEqualTo("status", CommandExecutionStatus.PENDING.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val items = snapshot.documents
                    .mapNotNull { doc ->
                        doc.toObject(DeviceCommand::class.java)?.let { cmd ->
                            cmd.copy(
                                id = doc.id,
                                targetNumber = crypto.decrypt(cmd.targetNumber),
                                smsText = crypto.decrypt(cmd.smsText),
                                lostMessage = crypto.decrypt(cmd.lostMessage),
                                lostContactNumber = crypto.decrypt(cmd.lostContactNumber)
                            )
                        }
                    }
                    .sortedBy { it.createdAt }
                trySend(items)
            }

        awaitClose { registration.remove() }
    }

    fun observeLatestCommand(): Flow<DeviceCommand?> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = userRoot(uid)
            .collection("commands")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val latest = snapshot.documents.firstOrNull()?.let { doc ->
                    doc.toObject(DeviceCommand::class.java)?.copy(id = doc.id)
                }
                trySend(latest)
            }

        awaitClose { registration.remove() }
    }

    fun observeCallLogs(limit: Long = 150): Flow<List<CallLogEntry>> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = userRoot(uid)
            .collection("callLogs")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val items = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CallLogEntry::class.java)?.let { entry ->
                        entry.copy(
                            id = doc.id,
                            number = crypto.decrypt(entry.number),
                            contactName = crypto.decrypt(entry.contactName)
                        )
                    }
                }
                trySend(items)
            }

        awaitClose { registration.remove() }
    }

    fun observeSmsMessages(limit: Long = 300): Flow<List<SmsMessageEntry>> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = userRoot(uid)
            .collection("sms")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val items = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(SmsMessageEntry::class.java)?.let { msg ->
                        msg.copy(
                            id = doc.id,
                            address = crypto.decrypt(msg.address),
                            contactName = crypto.decrypt(msg.contactName),
                            body = crypto.decrypt(msg.body)
                        )
                    }
                }
                trySend(items)
            }

        awaitClose { registration.remove() }
    }

    fun observeMirroredNotifications(limit: Long = 40): Flow<List<MirroredNotification>> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = userRoot(uid)
            .collection("notifications")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val items = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(MirroredNotification::class.java)?.let { item ->
                        item.copy(
                            id = doc.id,
                            title = crypto.decrypt(item.title),
                            text = crypto.decrypt(item.text)
                        )
                    }
                }
                trySend(items)
            }

        awaitClose { registration.remove() }
    }

    fun observeDeviceStatus(): Flow<DeviceStatus?> = callbackFlow {
        val uid = uidOrNull()
        if (uid == null) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = userRoot(uid)
            .collection("status")
            .document(DEVICE_STATUS_DOC_ID)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val raw = snapshot.toObject(DeviceStatus::class.java)
                val decrypted = raw?.let {
                    it.copy(
                        hotspotSsid = crypto.decrypt(it.hotspotSsid),
                        hotspotPassword = crypto.decrypt(it.hotspotPassword),
                        incomingCallerName = crypto.decrypt(it.incomingCallerName),
                        incomingCallerNumber = crypto.decrypt(it.incomingCallerNumber),
                        lastLocationText = crypto.decrypt(it.lastLocationText),
                        lostModeMessage = crypto.decrypt(it.lostModeMessage),
                        lostModeContactNumber = crypto.decrypt(it.lostModeContactNumber),
                        simStateAlert = crypto.decrypt(it.simStateAlert),
                        locationBreadcrumbs = it.locationBreadcrumbs.map { b ->
                            b.copy(text = crypto.decrypt(b.text))
                        }
                    )
                }
                trySend(decrypted)
            }

        awaitClose { registration.remove() }
    }

    companion object {
        const val DEVICE_STATUS_DOC_ID = "a30s"
    }
}
