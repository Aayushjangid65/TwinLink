package com.twinlink.app.ui.viewer

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NetworkCell
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.SimCardAlert
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PhoneStatusTab(
    viewModel: ViewerViewModel,
    onRequirePinForAction: (String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val status by viewModel.deviceStatus.collectAsStateWithLifecycle()
    val busy by viewModel.commandBusy.collectAsStateWithLifecycle()
    val feedback by viewModel.commandFeedback.collectAsStateWithLifecycle()
    val isRinging = status?.isRinging == true
    val pct = status?.batteryPercent ?: -1
    val isCriticalBatteryAlert = pct in 1..5 && status?.isCharging == false
    val isBatteryLowAlert = pct in 1..20 && status?.isCharging == false
    val isBatteryFullAlert = pct == 100 && status?.isCharging == true
    val simAlert = status?.simStateAlert.orEmpty()
    val lostActive = status?.lostModeActive == true
    val breadcrumbs = status?.locationBreadcrumbs.orEmpty()

    var flashAndVibrate by remember { mutableStateOf(true) }
    var showBreadcrumbs by remember { mutableStateOf(false) }
    var lostMessageInput by remember { mutableStateOf("If found, please call my secondary phone.") }
    var lostContactInput by remember { mutableStateOf("") }

    LaunchedEffect(status?.lostModeMessage, status?.lostModeContactNumber) {
        val remoteMsg = status?.lostModeMessage.orEmpty()
        val remoteContact = status?.lostModeContactNumber.orEmpty()
        if (remoteMsg.isNotBlank()) lostMessageInput = remoteMsg
        if (remoteContact.isNotBlank()) lostContactInput = remoteContact
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = status?.deviceName ?: "Samsung Galaxy A30s",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        if (simAlert.isNotBlank()) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.SimCardAlert, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = simAlert,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (isCriticalBatteryAlert) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = "Critical Battery Last-Gasp Ping (${pct}%): Final GPS coordinates were captured automatically before shutdown.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else if (isBatteryLowAlert || isBatteryFullAlert) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isBatteryLowAlert) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isBatteryLowAlert) Icons.Rounded.BatteryAlert else Icons.Rounded.BatteryChargingFull,
                        contentDescription = null
                    )
                    Spacer(Modifier.padding(6.dp))
                    Text(
                        text = if (isBatteryLowAlert) {
                            "Low Battery Alert: A30s dropped to ${pct}%. Charge soon or Hotspot will shut off below 15%."
                        } else {
                            "Full Charge Alert: A30s is at 100%. Safe to unplug charger."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Embedded Find My A30s Map Pin Card + Accuracy + Breadcrumbs
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OneUiSquircleIcon(
                        icon = Icons.Rounded.LocationOn,
                        gradient = OneUiIconColors.Coral,
                        contentDescription = "Find My A30s",
                        size = 38.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.padding(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Find My A30s (Fresh GPS Fix)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = status?.lastLocationText?.ifBlank { "No location ping yet" } ?: "No location ping yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val updatedAt = status?.lastLocationUpdatedAt ?: 0L
                        if (updatedAt > 0L) {
                            val timeFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(updatedAt))
                            val coords = "%.4f, %.4f".format(Locale.US, status?.lastLocationLat ?: 0.0, status?.lastLocationLng ?: 0.0)
                            val acc = status?.lastLocationAccuracyMeters ?: 0f
                            val accLabel = if (acc > 0f) " • ±${acc.toInt()} m" else ""
                            Text(
                                text = "$coords$accLabel • $timeFmt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Embedded One UI Mini Radar Map Card
                val mapPrimary = MaterialTheme.colorScheme.primary
                val mapBg = MaterialTheme.colorScheme.surfaceVariant
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(mapBg),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 28.dp.toPx()
                        var x = step
                        while (x < size.width) {
                            drawLine(Color.Gray.copy(alpha = 0.16f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            drawLine(Color.Gray.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                            y += step
                        }
                        val center = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(mapPrimary.copy(alpha = 0.16f), radius = 40.dp.toPx(), center = center)
                        drawCircle(mapPrimary.copy(alpha = 0.45f), radius = 40.dp.toPx(), center = center, style = Stroke(width = 2f))
                        drawCircle(Color(0xFFE53935), radius = 7.dp.toPx(), center = center)
                        drawCircle(Color.White, radius = 3.dp.toPx(), center = center)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onRequirePinForAction("Locate Galaxy A30s") {
                                viewModel.locateA30s()
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null)
                        Spacer(Modifier.padding(3.dp))
                        Text("Ping GPS")
                    }
                    if ((status?.lastLocationUpdatedAt ?: 0L) > 0L) {
                        OutlinedButton(
                            onClick = {
                                val lat = status?.lastLocationLat ?: 0.0
                                val lng = status?.lastLocationLng ?: 0.0
                                val uri = Uri.parse("geo:${lat},${lng}?q=${lat},${lng}(Galaxy A30s)")
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                            Spacer(Modifier.padding(3.dp))
                            Text("Open Maps")
                        }
                    }
                }

                if (breadcrumbs.isNotEmpty()) {
                    TextButton(
                        onClick = { showBreadcrumbs = !showBreadcrumbs },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text(
                            if (showBreadcrumbs) "Hide Location Trail (${breadcrumbs.size})"
                            else "View Location Trail (${breadcrumbs.size} pins)"
                        )
                    }
                    if (showBreadcrumbs) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            breadcrumbs.forEach { b ->
                                val tStr = SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date(b.timestamp))
                                val accStr = if (b.accuracyMeters > 0f) "±${b.accuracyMeters.toInt()}m · " else ""
                                val batStr = if (b.batteryPercent >= 0) "${b.batteryPercent}%" else ""
                                Text(
                                    text = "• ${b.text} ($accStr$tStr${if (batStr.isNotEmpty()) " · $batStr" else ""})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Lost Mode Control Card
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (lostActive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OneUiSquircleIcon(
                        icon = Icons.Rounded.Lock,
                        gradient = if (lostActive) OneUiIconColors.Coral else OneUiIconColors.Indigo,
                        contentDescription = "Lost Mode",
                        size = 38.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.padding(8.dp))
                    Column {
                        Text(
                            text = if (lostActive) "Lost Mode is ACTIVE on A30s" else "Lost Mode & Return Contact",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Displays a full-width Lost banner + Call Owner button on A30s & tracks GPS trail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = lostMessageInput,
                    onValueChange = { lostMessageInput = it },
                    label = { Text("Lost Screen Message") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = lostContactInput,
                    onValueChange = { lostContactInput = it },
                    label = { Text("Return Phone Number (shown on A30s)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val nextState = !lostActive
                        onRequirePinForAction(
                            if (nextState) "Enable Lost Mode on A30s" else "Disable Lost Mode on A30s"
                        ) {
                            viewModel.setLostMode(nextState, lostMessageInput, lostContactInput)
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (lostActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (lostActive) "Disable Lost Mode" else "Enable Lost Mode",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        StatusMetricCard(
            icon = if (status?.isCharging == true) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
            gradient = if (isBatteryLowAlert) OneUiIconColors.Coral else OneUiIconColors.Emerald,
            label = "Battery (Last-Gasp <5%, Low <20% & 100%)",
            value = when {
                status == null || status!!.batteryPercent < 0 -> "Waiting for A30s..."
                status!!.isCharging -> "${status!!.batteryPercent}% (Charging)"
                else -> "${status!!.batteryPercent}% (On Battery)"
            }
        )

        StatusMetricCard(
            icon = Icons.Rounded.DataUsage,
            gradient = OneUiIconColors.Amber,
            label = "Daily Hotspot / Mobile Data",
            value = status?.let { st ->
                val cap = if (st.hotspotDataLimitMb <= 0) "Unlimited" else "${st.hotspotDataLimitMb} MB cap"
                "${st.dailyDataUsedMb} MB used today · $cap"
            } ?: "0 MB"
        )

        StatusMetricCard(
            icon = Icons.Rounded.NetworkCell,
            gradient = OneUiIconColors.Blue,
            label = "Network",
            value = status?.let { st ->
                if (st.isVolte) "${st.networkType} · VoLTE" else st.networkType
            } ?: "Unknown"
        )

        StatusMetricCard(
            icon = if (status?.mobileDataEnabled == false) Icons.Rounded.SignalCellularOff else Icons.Rounded.SignalCellular4Bar,
            gradient = if (status?.mobileDataEnabled == false) OneUiIconColors.Coral else OneUiIconColors.Emerald,
            label = "Mobile Data",
            value = if (status?.mobileDataEnabled == false) "Disabled (Hotspot has no internet)" else "Enabled"
        )

        StatusMetricCard(
            icon = Icons.Rounded.SignalCellularAlt,
            gradient = OneUiIconColors.Blue,
            label = "Cellular Signal",
            value = status?.let { "${it.signalLevel} / 4 bars" } ?: "Unknown"
        )

        StatusMetricCard(
            icon = Icons.Rounded.Schedule,
            gradient = OneUiIconColors.Indigo,
            label = "Last Seen",
            value = status?.lastSeen?.takeIf { it > 0L }?.let {
                SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()).format(Date(it))
            } ?: "Never"
        )

        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FlashlightOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.padding(6.dp))
                    Column {
                        Text(
                            text = "Flashlight Strobe + Vibrate",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Pulse rear camera LED & vibrate while ringing A30s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = flashAndVibrate,
                    onCheckedChange = { flashAndVibrate = it }
                )
            }
        }

        Button(
            onClick = { viewModel.ringPhone(startRinging = true, flashAndVibrate = flashAndVibrate) },
            enabled = !busy,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRinging) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
            Spacer(Modifier.padding(6.dp))
            Text(
                text = if (isRinging) "A30s IS RINGING..." else if (flashAndVibrate) "Ring + Strobe Torch" else "Ring my phone (Max Volume)",
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedButton(
            onClick = { viewModel.ringPhone(startRinging = false) },
            enabled = !busy,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Rounded.VolumeOff, contentDescription = null)
            Spacer(Modifier.padding(6.dp))
            Text("Stop Ringing & Strobe")
        }

        feedback?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun StatusMetricCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    gradient: List<Color>,
    label: String,
    value: String
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OneUiSquircleIcon(
                icon = icon,
                gradient = gradient,
                contentDescription = label,
                size = 38.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.padding(8.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
