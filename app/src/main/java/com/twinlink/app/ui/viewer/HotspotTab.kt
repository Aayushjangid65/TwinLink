package com.twinlink.app.ui.viewer

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TIMER_OPTIONS = listOf(
    0 to "No timer",
    15 to "15m",
    30 to "30m",
    60 to "1h",
    120 to "2h"
)

private val DATA_LIMIT_OPTIONS = listOf(
    500 to "500 MB",
    1024 to "1 GB",
    1536 to "1.5 GB",
    2048 to "2 GB",
    0 to "Unlimited"
)

private val QUIET_PRESETS = listOf(
    Triple(23, 7, "11 PM – 7 AM"),
    Triple(22, 6, "10 PM – 6 AM"),
    Triple(0, 8, "12 AM – 8 AM")
)

@Composable
fun HotspotTab(
    viewModel: ViewerViewModel,
    onRequirePinForAction: (String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val deviceStatus by viewModel.deviceStatus.collectAsStateWithLifecycle()
    val latestCommand by viewModel.latestCommand.collectAsStateWithLifecycle()
    val selectedTimer by viewModel.hotspotTimerMinutes.collectAsStateWithLifecycle()
    val quietEnabled by viewModel.quietHoursEnabled.collectAsStateWithLifecycle()
    val quietRange by viewModel.quietHoursRange.collectAsStateWithLifecycle()
    val busy by viewModel.commandBusy.collectAsStateWithLifecycle()
    val feedback by viewModel.commandFeedback.collectAsStateWithLifecycle()

    val isOnline = deviceStatus?.isOnline() == true
    val hotspotActive = deviceStatus?.hotspotActive
    val mobileDataOff = deviceStatus?.mobileDataEnabled == false
    val batteryLow = (deviceStatus?.batteryPercent ?: 100) in 1 until 15 && deviceStatus?.isCharging == false
    val hotspotSsid = deviceStatus?.hotspotSsid.orEmpty()
    val hotspotPassword = deviceStatus?.hotspotPassword.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isOnline) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OneUiSquircleIcon(
                    icon = if (isOnline) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    gradient = if (isOnline) OneUiIconColors.Emerald else OneUiIconColors.Coral,
                    size = 38.dp,
                    iconSize = 20.dp
                )
                Spacer(Modifier.padding(6.dp))
                Column {
                    Text(
                        text = if (isOnline) "Galaxy A30s is ONLINE" else "Galaxy A30s appears OFFLINE",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val lastSeenText = deviceStatus?.lastSeen?.takeIf { it > 0L }?.let {
                        "Last heartbeat: " + SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(it))
                    } ?: "Waiting for first heartbeat from A30s..."
                    Text(text = lastSeenText, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (hotspotActive == true && mobileDataOff) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.SignalCellularOff, contentDescription = null)
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = "Mobile Data is OFF on A30s. Hotspot will not provide internet until Mobile Data is enabled on A30s.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (batteryLow) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null)
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = "A30s battery is ${deviceStatus?.batteryPercent}% (<15%). Hotspot auto-off protection is active.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        OneUiSquircleIcon(
            icon = Icons.Rounded.WifiTethering,
            gradient = if (hotspotActive == true) OneUiIconColors.Blue else OneUiIconColors.Slate,
            size = 56.dp,
            iconSize = 30.dp
        )

        Text(
            text = when (hotspotActive) {
                true -> "Mobile Hotspot: ON"
                false -> "Mobile Hotspot: OFF"
                null -> "Mobile Hotspot: Unknown"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        deviceStatus?.hotspotAutoOffAt?.takeIf { it > System.currentTimeMillis() && hotspotActive == true }?.let { autoOffAt ->
            val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(autoOffAt))
            Text(
                text = "Scheduled auto-off at $fmt",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.padding(4.dp))
                    Text(
                        text = "Auto-off timer (plus auto-off below 15% battery)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TIMER_OPTIONS.forEach { (minutes, label) ->
                        FilterChip(
                            selected = selectedTimer == minutes,
                            onClick = { viewModel.setHotspotTimerMinutes(minutes) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            val usedMb = deviceStatus?.dailyDataUsedMb ?: 0L
            val limitMb = deviceStatus?.hotspotDataLimitMb ?: 1024
            val ratio = if (limitMb > 0) (usedMb.toFloat() / limitMb.toFloat()).coerceIn(0f, 1f) else 0f
            val nearCap = limitMb > 0 && ratio >= 0.8f

            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.DataUsage,
                        contentDescription = null,
                        tint = if (nearCap) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.padding(4.dp))
                    Column {
                        Text(
                            text = "Daily Data Limit Guard",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        val capLabel = if (limitMb <= 0) "Unlimited" else "${limitMb} MB/day"
                        Text(
                            text = "Used today: ${usedMb} MB / $capLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (nearCap) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (limitMb > 0) {
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DATA_LIMIT_OPTIONS.forEach { (mb, label) ->
                        FilterChip(
                            selected = limitMb == mb,
                            onClick = { viewModel.setHotspotDataLimitMb(mb) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.padding(4.dp))
                        Column {
                            Text(
                                text = "Overnight Quiet Schedule",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (quietEnabled) "Hotspot auto-OFF & silence non-VIP/OTP (${quietRange.first}:00–${quietRange.second}:00)" else "Off — Hotspot & all alerts run 24/7",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = quietEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.setQuietHours(enabled, quietRange.first, quietRange.second)
                        }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUIET_PRESETS.forEach { (startH, endH, label) ->
                        FilterChip(
                            selected = quietRange.first == startH && quietRange.second == endH,
                            onClick = { viewModel.setQuietHours(true, startH, endH) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                onRequirePinForAction("Turn A30s Hotspot ON") {
                    viewModel.toggleHotspot(turnOn = true)
                }
            },
            enabled = !busy,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.padding(6.dp))
            Text("TURN HOTSPOT ON", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = {
                onRequirePinForAction("Turn A30s Hotspot OFF") {
                    viewModel.toggleHotspot(turnOn = false)
                }
            },
            enabled = !busy,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text("TURN HOTSPOT OFF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        if (hotspotSsid.isNotBlank()) {
            HotspotQrJoinCard(
                ssid = hotspotSsid,
                password = hotspotPassword,
                onCopyPassword = {
                    if (hotspotPassword.isNotBlank()) {
                        clipboard.setText(AnnotatedString(hotspotPassword))
                        Toast.makeText(context, "Copied Wi-Fi password", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenWifiSettings = {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                }
            )
        }

        feedback?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Last Command Result",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                if (latestCommand == null) {
                    Text(
                        text = "No commands sent yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val cmd = latestCommand!!
                    Text(
                        text = "${cmd.type} • ${cmd.status}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (cmd.message.isNotBlank()) {
                        Text(
                            text = cmd.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HotspotQrJoinCard(
    ssid: String,
    password: String,
    onCopyPassword: () -> Unit,
    onOpenWifiSettings: () -> Unit
) {
    val wifiPayload = remember(ssid, password) {
        val escSsid = ssid.replace("\\", "\\\\").replace(";", "\\;").replace(":", "\\:")
        val escPass = password.replace("\\", "\\\\").replace(";", "\\;").replace(":", "\\:")
        if (password.isBlank()) "WIFI:T:nopass;S:$escSsid;;"
        else "WIFI:T:WPA;S:$escSsid;P:$escPass;;"
    }

    val qrMatrix = remember(wifiPayload) {
        runCatching {
            QRCodeWriter().encode(wifiPayload, BarcodeFormat.QR_CODE, 41, 41)
        }.getOrNull()
    }

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.padding(4.dp))
                Text(
                    text = "Scan or Join A30s Wi-Fi",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (qrMatrix != null) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cols = qrMatrix.width
                        val rows = qrMatrix.height
                        val cellW = size.width / cols
                        val cellH = size.height / rows
                        for (y in 0 until rows) {
                            for (x in 0 until cols) {
                                if (qrMatrix.get(x, y)) {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(x * cellW, y * cellH),
                                        size = Size(cellW + 0.5f, cellH + 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Network: $ssid",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (password.isNotBlank()) {
                    OutlinedButton(
                        onClick = onCopyPassword,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.padding(3.dp))
                        Text("Copy Pass")
                    }
                }
                Button(
                    onClick = onOpenWifiSettings,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.padding(3.dp))
                    Text("Join Wi-Fi")
                }
            }
        }
    }
}
