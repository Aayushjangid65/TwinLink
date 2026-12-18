package com.twinlink.app.ui.mode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.ui.theme.OneUiIconColors
import com.twinlink.app.ui.theme.OneUiSquircleIcon

@Composable
fun ModeSelectionScreen(
    userEmail: String,
    onSelectMode: (DeviceMode) -> Unit,
    onSignOut: () -> Unit
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Which phone is this?",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Signed in as $userEmail",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(24.dp))

            ModeCard(
                title = DeviceMode.SERVER.label,
                subtitle = DeviceMode.SERVER.subtitle,
                icon = {
                    OneUiSquircleIcon(
                        icon = Icons.Rounded.SimCard,
                        gradient = OneUiIconColors.Blue,
                        size = 44.dp,
                        iconSize = 24.dp
                    )
                },
                onClick = { onSelectMode(DeviceMode.SERVER) }
            )

            Spacer(Modifier.height(16.dp))

            ModeCard(
                title = DeviceMode.VIEWER.label,
                subtitle = DeviceMode.VIEWER.subtitle,
                icon = {
                    OneUiSquircleIcon(
                        icon = Icons.Rounded.PhonelinkSetup,
                        gradient = OneUiIconColors.Emerald,
                        size = 44.dp,
                        iconSize = 24.dp
                    )
                },
                onClick = { onSelectMode(DeviceMode.VIEWER) }
            )

            Spacer(Modifier.height(24.dp))

            TextButton(
                onClick = onSignOut,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Sign Out")
            }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
