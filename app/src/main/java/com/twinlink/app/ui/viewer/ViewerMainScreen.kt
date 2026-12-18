package com.twinlink.app.ui.viewer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ViewerTab(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    CALLS("Calls", "Synced from Galaxy A30s", Icons.Rounded.Call),
    MESSAGES("Messages", "Encrypted SMS & OTPs", Icons.Rounded.Sms),
    HOTSPOT("Hotspot", "Remote A30s tethering", Icons.Rounded.WifiTethering),
    STATUS("Device Care", "Galaxy A30s health & locate", Icons.Rounded.Shield)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerMainScreen(
    viewModel: ViewerViewModel,
    onRequirePinForAction: (actionTitle: String, action: () -> Unit) -> Unit,
    onSwitchMode: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val currentTab = ViewerTab.entries[selectedTabIndex]
    val themeMode by viewModel.appThemeMode.collectAsStateWithLifecycle()
    val deviceStatus by viewModel.deviceStatus.collectAsStateWithLifecycle()
    val quickReplies by viewModel.quickReplies.collectAsStateWithLifecycle()
    val mirroredNotifications by viewModel.mirroredNotifications.collectAsStateWithLifecycle()
    var showAlertsSheet by remember { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // One UI Viewing Area Header
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Column {
                            Text(
                                text = currentTab.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = currentTab.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showAlertsSheet = true }) {
                            BadgedBox(
                                badge = {
                                    if (mirroredNotifications.isNotEmpty()) {
                                        Badge {
                                            Text(mirroredNotifications.size.coerceAtMost(99).toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Notifications, contentDescription = "A30s Notifications")
                            }
                        }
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
        },
        bottomBar = {
            // One UI rounded floating dock
            Surface(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(26.dp)),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 4.dp
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    ViewerTab.entries.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (deviceStatus?.incomingCallActive == true) {
                val st = deviceStatus!!
                val caller = st.incomingCallerName.ifBlank {
                    st.incomingCallerNumber.ifBlank { "Incoming Caller" }
                }
                val isVip = viewModel.isVipCaller(st.incomingCallerName, st.incomingCallerNumber)
                val simNote = if (st.incomingCallSim.isNotBlank()) " (${st.incomingCallSim})" else ""
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PhoneInTalk, contentDescription = null)
                            Spacer(Modifier.padding(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = (if (isVip) "★ VIP Ringing Now" else "A30s Ringing Now") + simNote,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = caller + if (st.incomingCallerNumber.isNotBlank() && st.incomingCallerName != st.incomingCallerNumber) " • ${st.incomingCallerNumber}" else "",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.silenceRingerOnA30s() },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Rounded.VolumeOff, contentDescription = null)
                                Spacer(Modifier.padding(3.dp))
                                Text("Silence")
                            }
                            if (st.incomingCallerNumber.isNotBlank()) {
                                val firstReply = quickReplies.firstOrNull() ?: "I'll call you back shortly."
                                OutlinedButton(
                                    onClick = {
                                        onRequirePinForAction("Send quick SMS to $caller") {
                                            viewModel.sendSms(st.incomingCallerNumber, firstReply)
                                        }
                                    },
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text("Quick SMS")
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (currentTab) {
                    ViewerTab.CALLS -> CallsTab(
                        viewModel = viewModel,
                        onRequirePinForAction = onRequirePinForAction
                    )
                    ViewerTab.MESSAGES -> MessagesTab(
                        viewModel = viewModel,
                        onRequirePinForAction = onRequirePinForAction
                    )
                    ViewerTab.HOTSPOT -> HotspotTab(
                        viewModel = viewModel,
                        onRequirePinForAction = onRequirePinForAction
                    )
                    ViewerTab.STATUS -> PhoneStatusTab(
                        viewModel = viewModel,
                        onRequirePinForAction = onRequirePinForAction
                    )
                }
            }
        }
    }

    if (showAlertsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAlertsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OneUiSquircleIcon(
                            icon = Icons.Rounded.Notifications,
                            gradient = OneUiIconColors.Amber,
                            size = 34.dp,
                            iconSize = 18.dp
                        )
                        Spacer(Modifier.padding(6.dp))
                        Column {
                            Text(
                                text = "A30s Notification History",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Mirrored app alerts (AES-256 encrypted)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (mirroredNotifications.isNotEmpty()) {
                        TextButton(onClick = { viewModel.clearMirroredNotifications() }) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text("Clear")
                        }
                    }
                }

                if (mirroredNotifications.isEmpty()) {
                    Text(
                        text = "No mirrored app notifications from Galaxy A30s yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(340.dp)
                    ) {
                        items(mirroredNotifications, key = { it.id }) { notif ->
                            val timeStr = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                                .format(Date(notif.timestamp))
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = notif.appName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = timeStr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (notif.title.isNotBlank()) {
                                        Text(
                                            text = notif.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (notif.text.isNotBlank()) {
                                        Text(
                                            text = notif.text,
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
        }
    }
}
