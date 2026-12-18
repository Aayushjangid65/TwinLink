package com.twinlink.app.ui.viewer

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import com.twinlink.app.viewer.OtpExtractor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagesTab(
    viewModel: ViewerViewModel,
    onRequirePinForAction: (String, () -> Unit) -> Unit
) {
    val threads by viewModel.smsThreads.collectAsStateWithLifecycle()
    val searchQuery by viewModel.smsSearchQuery.collectAsStateWithLifecycle()
    val commandBusy by viewModel.commandBusy.collectAsStateWithLifecycle()
    val feedback by viewModel.commandFeedback.collectAsStateWithLifecycle()
    val autoPurgeOtp by viewModel.autoPurgeOtp24h.collectAsStateWithLifecycle()
    val quickReplies by viewModel.quickReplies.collectAsStateWithLifecycle()
    val selectedSimSlot by viewModel.selectedSimSlot.collectAsStateWithLifecycle()
    var selectedThreadKey by remember { mutableStateOf<String?>(null) }

    val activeThread = threads.firstOrNull { it.senderKey == selectedThreadKey }

    if (activeThread != null) {
        ThreadConversationView(
            thread = activeThread,
            quickReplies = quickReplies,
            selectedSimSlot = selectedSimSlot,
            isSending = commandBusy,
            feedback = feedback,
            onSelectSimSlot = viewModel::setSelectedSimSlot,
            onAddQuickReply = viewModel::addQuickReplyTemplate,
            onSendReply = { text ->
                onRequirePinForAction("Send SMS to ${activeThread.displayName}") {
                    viewModel.sendSms(activeThread.address, text, selectedSimSlot)
                }
            },
            onBack = { selectedThreadKey = null }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OneUiSquircleIcon(
                        icon = Icons.Rounded.Sms,
                        gradient = OneUiIconColors.Blue,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = "Encrypted OTPs & SMS. Enable 24h auto-purge to clean expired codes automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = autoPurgeOtp,
                            onCheckedChange = viewModel::setAutoPurgeOtp24h
                        )
                        Spacer(Modifier.padding(4.dp))
                        Text("Auto-delete OTPs > 24h", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { viewModel.purgeExpiredOtpsNow() },
                        enabled = !commandBusy,
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.padding(2.dp))
                        Text("Clean Now")
                    }
                }
            }
        }

        feedback?.let { msg ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = viewModel::updateSmsSearch,
            placeholder = { Text("Search sender or message text") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        if (threads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No SMS messages synced from A30s yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(threads, key = { it.senderKey }) { thread ->
                    SmsThreadCard(
                        thread = thread,
                        onClick = { selectedThreadKey = thread.senderKey }
                    )
                }
            }
        }
    }
}

@Composable
private fun SmsThreadCard(thread: SmsThread, onClick: () -> Unit) {
    val timeStr = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        .format(Date(thread.latestTimestamp))
    val simMeta = if (thread.latestSimSlot.isNotBlank()) " • ${thread.latestSimSlot}" else ""
    val detectedOtp = remember(thread.latestPreview) { OtpExtractor.extractOtp(thread.latestPreview) }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = thread.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$timeStr$simMeta",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = thread.latestPreview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (detectedOtp != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "OTP detected: $detectedOtp",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ThreadConversationView(
    thread: SmsThread,
    quickReplies: List<String>,
    selectedSimSlot: Int,
    isSending: Boolean,
    feedback: String?,
    onSelectSimSlot: (Int) -> Unit,
    onAddQuickReply: (String) -> Unit,
    onSendReply: (String) -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var replyText by remember { mutableStateOf("") }
    var showAddTemplateDialog by remember { mutableStateOf(false) }
    var newTemplateText by remember { mutableStateOf("") }
    val canReply = thread.address.any { it.isDigit() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to conversations")
                }
                Column {
                    Text(
                        text = thread.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (thread.displayName != thread.address && thread.address.isNotBlank()) {
                        Text(
                            text = thread.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(thread.messages, key = { it.id }) { msg ->
                val alignment = if (msg.isOutgoing) Alignment.End else Alignment.Start
                val containerColor = if (msg.isOutgoing) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
                val simSuffix = if (msg.simSlot.isNotBlank()) " • ${msg.simSlot}" else ""
                val timeStr = SimpleDateFormat("hh:mm a • dd MMM", Locale.getDefault())
                    .format(Date(msg.timestamp)) + simSuffix
                val otp = remember(msg.body, msg.isOutgoing) {
                    if (msg.isOutgoing) null else OtpExtractor.extractOtp(msg.body)
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = alignment
                ) {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = containerColor),
                        modifier = Modifier.widthIn(max = 315.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(text = msg.body, style = MaterialTheme.typography.bodyMedium)
                            if (otp != null) {
                                Spacer(Modifier.height(6.dp))
                                AssistChip(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(otp))
                                        Toast.makeText(context, "Copied OTP: $otp", Toast.LENGTH_SHORT).show()
                                    },
                                    label = { Text("Copy OTP: $otp", fontWeight = FontWeight.Bold) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy OTP")
                                    }
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = timeStr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (feedback != null) {
            Text(
                text = feedback,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }

        if (canReply) {
            Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SIM:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(0 to "Auto", 1 to "SIM 1", 2 to "SIM 2").forEach { (slot, label) ->
                            FilterChip(
                                selected = selectedSimSlot == slot,
                                onClick = { onSelectSimSlot(slot) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickReplies.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { replyText = preset },
                                label = { Text(preset, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                        AssistChip(
                            onClick = { showAddTemplateDialog = true },
                            label = { Text("Add Preset") },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = {
                                val slotLabel = if (selectedSimSlot in 1..2) "SIM $selectedSimSlot" else "A30s SIM"
                                Text("Reply via $slotLabel...")
                            },
                            maxLines = 3,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val textToSend = replyText.trim()
                                if (textToSend.isNotEmpty()) {
                                    onSendReply(textToSend)
                                    replyText = ""
                                }
                            },
                            enabled = !isSending && replyText.isNotBlank()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send SMS")
                        }
                    }
                }
            }
        }
    }

    if (showAddTemplateDialog) {
        AlertDialog(
            onDismissRequest = { showAddTemplateDialog = false },
            title = { Text("New Quick-Reply Preset") },
            text = {
                OutlinedTextField(
                    value = newTemplateText,
                    onValueChange = { newTemplateText = it },
                    label = { Text("Preset SMS text") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddQuickReply(newTemplateText)
                        newTemplateText = ""
                        showAddTemplateDialog = false
                    },
                    enabled = newTemplateText.isNotBlank()
                ) {
                    Text("Save Preset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTemplateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
