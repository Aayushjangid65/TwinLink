package com.twinlink.app.ui.viewer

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.data.model.CallDirection
import com.twinlink.app.data.model.CallLogEntry
import com.twinlink.app.data.preferences.UserPreferencesRepository
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SIM_SLOT_OPTIONS = listOf(0 to "Auto", 1 to "SIM 1", 2 to "SIM 2")

@Composable
fun CallsTab(
    viewModel: ViewerViewModel,
    onRequirePinForAction: (String, () -> Unit) -> Unit
) {
    val calls by viewModel.filteredCalls.collectAsStateWithLifecycle()
    val searchQuery by viewModel.callSearchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.callFilter.collectAsStateWithLifecycle()
    val feedback by viewModel.commandFeedback.collectAsStateWithLifecycle()
    val quickReplies by viewModel.quickReplies.collectAsStateWithLifecycle()
    val vipContacts by viewModel.vipContacts.collectAsStateWithLifecycle()
    val selectedSimSlot by viewModel.selectedSimSlot.collectAsStateWithLifecycle()

    var selectedEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    var smsComposerText by remember { mutableStateOf("") }
    var showSmsComposer by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        feedback?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = viewModel::updateCallSearch,
            placeholder = { Text("Search name or number") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CallFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { viewModel.updateCallFilter(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (calls.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No call logs synced from A30s yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(calls, key = { it.id }) { entry ->
                    val isVip = UserPreferencesRepository.isVipMatch(vipContacts, entry.contactName, entry.number)
                    CallLogRow(
                        entry = entry,
                        isVip = isVip,
                        onToggleVip = {
                            val key = entry.contactName.ifBlank { entry.number }
                            if (key.isNotBlank()) viewModel.toggleVipContact(key)
                        },
                        onClick = {
                            if (entry.number.isNotBlank()) {
                                selectedEntry = entry
                                showSmsComposer = false
                                smsComposerText = ""
                            }
                        }
                    )
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        val entryVip = UserPreferencesRepository.isVipMatch(vipContacts, entry.contactName, entry.number)
        AlertDialog(
            onDismissRequest = { selectedEntry = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(entry.displayName, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        val key = entry.contactName.ifBlank { entry.number }
                        if (key.isNotBlank()) viewModel.toggleVipContact(key)
                    }) {
                        Icon(
                            imageVector = if (entryVip) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Toggle VIP Priority",
                            tint = if (entryVip) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val simLabel = if (entry.simSlot.isNotBlank()) " • ${entry.simSlot}" else ""
                    Text(text = "Number: ${entry.number}$simLabel", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Send / Call using A30s SIM:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SIM_SLOT_OPTIONS.forEach { (slot, label) ->
                            FilterChip(
                                selected = selectedSimSlot == slot,
                                onClick = { viewModel.setSelectedSimSlot(slot) },
                                label = { Text(label) }
                            )
                        }
                    }
                    if (!showSmsComposer) {
                        Text(
                            text = "Quick-Reply Presets",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickReplies.forEach { template ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val num = entry.number
                                        val sim = selectedSimSlot
                                        selectedEntry = null
                                        onRequirePinForAction("Send quick SMS to $num") {
                                            viewModel.sendSms(num, template, sim)
                                        }
                                    },
                                    label = { Text(template) }
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = smsComposerText,
                            onValueChange = { smsComposerText = it },
                            label = { Text("SMS message via A30s") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (showSmsComposer) {
                    Button(
                        onClick = {
                            val num = entry.number
                            val body = smsComposerText
                            val sim = selectedSimSlot
                            selectedEntry = null
                            onRequirePinForAction("Send SMS to $num") {
                                viewModel.sendSms(num, body, sim)
                            }
                        },
                        enabled = smsComposerText.isNotBlank()
                    ) {
                        Text("Send SMS")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showSmsComposer = true }, shape = RoundedCornerShape(50)) {
                            Icon(Icons.Rounded.Sms, contentDescription = null)
                            Spacer(Modifier.padding(3.dp))
                            Text("SMS")
                        }
                        Button(
                            onClick = {
                                val num = entry.number
                                val sim = selectedSimSlot
                                selectedEntry = null
                                onRequirePinForAction("Call back $num via A30s") {
                                    viewModel.callBackViaA30s(num, sim)
                                }
                            },
                            shape = RoundedCornerShape(50)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null)
                            Spacer(Modifier.padding(3.dp))
                            Text("Call Back")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedEntry = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun CallLogRow(
    entry: CallLogEntry,
    isVip: Boolean,
    onToggleVip: () -> Unit,
    onClick: () -> Unit
) {
    val (icon, gradient) = when (entry.direction) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived to OneUiIconColors.Emerald
        CallDirection.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade to OneUiIconColors.Blue
        CallDirection.MISSED -> Icons.Rounded.CallMissed to OneUiIconColors.Coral
        CallDirection.UNKNOWN -> Icons.Rounded.Phone to OneUiIconColors.Slate
    }

    val timeStr = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        .format(Date(entry.timestamp))
    val simMeta = if (entry.simSlot.isNotBlank()) " • ${entry.simSlot}" else ""

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OneUiSquircleIcon(
                icon = icon,
                gradient = gradient,
                contentDescription = entry.direction.label,
                size = 38.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.padding(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isVip) "★ ${entry.displayName}" else entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (entry.contactName.isNotBlank() && entry.number.isNotBlank()) {
                    Text(
                        text = entry.number,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${entry.direction.label} • ${formatDuration(entry.durationSec)}$simMeta",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = onToggleVip) {
                    Icon(
                        imageVector = if (isVip) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (isVip) "Remove VIP" else "Mark VIP",
                        tint = if (isVip) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "0s"
    val min = seconds / 60
    val sec = seconds % 60
    return if (min > 0) "${min}m ${sec}s" else "${sec}s"
}
