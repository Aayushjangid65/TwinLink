package com.twinlink.app.ui.server

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SimCardAlert
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SERVER_DATA_LIMIT_OPTIONS = listOf(
    500 to "500 MB",
    1024 to "1 GB",
    1536 to "1.5 GB",
    2048 to "2 GB",
    0 to "Unlimited"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDashboardScreen(
    viewModel: ServerViewModel,
    onOpenAccessibilitySetup: () -> Unit,
    onSwitchMode: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val health by viewModel.health.collectAsStateWithLifecycle()
    val useShizuku by viewModel.useShizuku.collectAsStateWithLifecycle()
    val themeMode by viewModel.appThemeMode.collectAsStateWithLifecycle()
    val savedSsid by viewModel.hotspotSsid.collectAsStateWithLifecycle()
    val savedPassword by viewModel.hotspotPassword.collectAsStateWithLifecycle()
    val dataLimitMb by viewModel.hotspotDataLimitMb.collectAsStateWithLifecycle()
    val latestCommand by viewModel.latestCommand.collectAsStateWithLifecycle()
    val deviceStatus by viewModel.currentStatus.collectAsStateWithLifecycle()
    val lostModeState by viewModel.lostModeState.collectAsStateWithLifecycle()

    var ssidInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    LaunchedEffect(savedSsid, savedPassword) {
        if (ssidInput.isEmpty() && savedSsid.isNotEmpty()) ssidInput = savedSsid
        if (passwordInput.isEmpty() && savedPassword.isNotEmpty()) passwordInput = savedPassword
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshChecks()
        viewModel.syncNow()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshChecks()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Column {
                        Text(
                            text = "Galaxy A30s Server",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "One UI Background Bridge",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.cycleThemeMode() }) {
                        Icon(
                            imageVector = when (themeMode) {
                                AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                            },
                            contentDescription = "Theme: ${themeMode.label}"
                        )
                    }
                    IconButton(onClick = onSwitchMode) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch mode")
                    }
                    TextButton(onClick = onSignOut) {
                        Text("Sign Out")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isLostActive = lostModeState.first || deviceStatus?.lostModeActive == true
            val lostMsg = lostModeState.second.ifBlank { deviceStatus?.lostModeMessage.orEmpty() }
            val lostContact = lostModeState.third.ifBlank { deviceStatus?.lostModeContactNumber.orEmpty() }

            if (isLostActive) {
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.padding(4.dp))
                            Text(
                                text = "THIS GALAXY A30s IS IN LOST MODE",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            text = lostMsg.ifBlank { "This phone was marked lost by its owner. Please return it." },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (lostContact.isNotBlank()) {
                            Button(
                                onClick = {
                                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$lostContact"))
                                    context.startActivity(dialIntent)
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = null)
                                Spacer(Modifier.padding(4.dp))
                                Text("Call Owner ($lostContact)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (deviceStatus?.simStateAlert?.isNotBlank() == true) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SimCardAlert, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.padding(6.dp))
                        Text(
                            text = deviceStatus?.simStateAlert.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (health.isRinging || deviceStatus?.isRinging == true) {
                Button(
                    onClick = { viewModel.stopRingingLocally() },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Icon(Icons.Rounded.VolumeOff, contentDescription = null)
                    Spacer(Modifier.padding(4.dp))
                    Text("STOP RINGING & FLASHLIGHT", fontWeight = FontWeight.Bold)
                }
            }

            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Background Service Running (AES-256 Encrypted)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(text = health.syncMessage, style = MaterialTheme.typography.bodySmall)
                    deviceStatus?.let { st ->
                        val lastSeenFmt = if (st.lastSeen > 0L) {
                            SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(st.lastSeen))
                        } else "Never"
                        val dataState = if (st.mobileDataEnabled) "Data ON" else "Data OFF"
                        val volteLabel = if (st.isVolte) " (VoLTE)" else ""
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Battery: ${st.batteryPercent}% | ${st.networkType}$volteLabel | $dataState | $lastSeenFmt",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (st.lastLocationText.isNotBlank()) {
                            Text(
                                text = "Last Area: ${st.lastLocationText}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (st.quietHoursEnabled) {
                            Text(
                                text = "Quiet Schedule: ${st.quietStartHour}:00–${st.quietEndHour}:00 (Hotspot auto-OFF)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.syncNow() },
                        enabled = !health.isSyncing,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text(if (health.isSyncing) "Syncing..." else "Sync Calls, SMS & Heartbeat Now")
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OneUiSquircleIcon(
                            icon = Icons.Rounded.QrCode2,
                            gradient = OneUiIconColors.Blue,
                            size = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(Modifier.padding(6.dp))
                        Column {
                            Text(
                                text = "Hotspot QR Code Details (Encrypted)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Share your A30s Hotspot SSID & password as a scannable Wi-Fi QR on A34.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedTextField(
                        value = ssidInput,
                        onValueChange = { ssidInput = it },
                        label = { Text("Hotspot Name (SSID)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Hotspot Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { viewModel.saveHotspotCredentials(ssidInput, passwordInput) },
                        enabled = ssidInput.isNotBlank(),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Save & Sync Hotspot QR")
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                val usedMb = deviceStatus?.dailyDataUsedMb ?: 0L
                val progress = if (dataLimitMb > 0) (usedMb.toFloat() / dataLimitMb.toFloat()).coerceIn(0f, 1f) else 0f
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OneUiSquircleIcon(
                            icon = Icons.Rounded.DataUsage,
                            gradient = OneUiIconColors.Amber,
                            size = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(Modifier.padding(6.dp))
                        Column {
                            Text(
                                text = "Daily Hotspot Data Limit Guard",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val capLabel = if (dataLimitMb <= 0) "Unlimited" else "${dataLimitMb} MB"
                            Text(
                                text = "Today's mobile traffic: ${usedMb} MB / $capLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (dataLimitMb > 0) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SERVER_DATA_LIMIT_OPTIONS.forEach { (limitMb, label) ->
                            FilterChip(
                                selected = dataLimitMb == limitMb,
                                onClick = { viewModel.setHotspotDataLimitMb(limitMb) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            SetupCheckCard(
                title = "1. Telephony, SMS, Contacts & Location Permissions",
                subtitle = if (health.permissionsGranted) {
                    "All required permissions (including Find My A30s location) granted."
                } else {
                    "Missing ${health.missingPermissions.size} permission(s)."
                },
                isComplete = health.permissionsGranted,
                buttonLabel = "Grant Permissions",
                icon = Icons.Rounded.Security,
                gradient = OneUiIconColors.Blue,
                onAction = { permissionLauncher.launch(viewModel.requiredPermissions()) }
            )

            SetupCheckCard(
                title = "2. Samsung Battery \"Unrestricted\"",
                subtitle = if (health.batteryUnrestricted) {
                    "Battery optimization ignored — Samsung won't kill TwinLink."
                } else {
                    "Required on Samsung One UI to keep background sync & commands alive."
                },
                isComplete = health.batteryUnrestricted,
                buttonLabel = "Set Unrestricted",
                icon = Icons.Rounded.BatteryChargingFull,
                gradient = OneUiIconColors.Emerald,
                onAction = {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
            )

            SetupCheckCard(
                title = "3. Hotspot Accessibility Service",
                subtitle = if (health.accessibilityEnabled) {
                    "Enabled — A34 can toggle Mobile Hotspot on this A30s."
                } else {
                    "Enable TwinLink Hotspot Controller in Accessibility settings."
                },
                isComplete = health.accessibilityEnabled,
                buttonLabel = if (health.accessibilityEnabled) "Review Setup" else "Enable Accessibility",
                icon = Icons.Rounded.AccessibilityNew,
                gradient = OneUiIconColors.Indigo,
                onAction = onOpenAccessibilitySetup
            )

            SetupCheckCard(
                title = "4. Notification Mirroring Access (Optional)",
                subtitle = if (health.notificationListenerEnabled) {
                    "Enabled — notifications from A30s mirror to A34."
                } else {
                    "Allow Notification Access if you want A30s app notifications mirrored to A34."
                },
                isComplete = health.notificationListenerEnabled,
                buttonLabel = "Open Notification Access",
                icon = Icons.Rounded.NotificationsActive,
                gradient = OneUiIconColors.Amber,
                onAction = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            )

            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Optional: Prefer Shizuku for Hotspot",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when {
                                    !health.shizukuAvailable -> "Shizuku not running (AccessibilityService will be used)."
                                    !health.shizukuGranted -> "Shizuku detected — tap Grant to allow TwinLink."
                                    else -> "Shizuku ready. Falls back to AccessibilityService if blocked."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = useShizuku,
                            onCheckedChange = { viewModel.setUseShizuku(it) }
                        )
                    }
                    if (health.shizukuAvailable && !health.shizukuGranted) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { viewModel.requestShizukuPermission() }) {
                            Text("Grant Shizuku Permission")
                        }
                    }
                }
            }

            latestCommand?.let { cmd ->
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Last Remote Command",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("${cmd.type} → ${cmd.status}", style = MaterialTheme.typography.bodyMedium)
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
}

@Composable
private fun SetupCheckCard(
    title: String,
    subtitle: String,
    isComplete: Boolean,
    buttonLabel: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    gradient: List<Color>,
    onAction: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OneUiSquircleIcon(
                    icon = icon,
                    gradient = gradient,
                    size = 36.dp,
                    iconSize = 19.dp
                )
                Spacer(Modifier.padding(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isComplete) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (isComplete) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onAction, shape = RoundedCornerShape(50)) {
                Text(buttonLabel)
            }
        }
    }
}
