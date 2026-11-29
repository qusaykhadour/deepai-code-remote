package com.deepai.remote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deepai.remote.network.ConnectionMode
import com.deepai.remote.network.ConnectionState
import com.deepai.remote.ui.theme.CloudBlueDark
import com.deepai.remote.ui.theme.CloudBlueLight
import com.deepai.remote.ui.theme.ConnectingAmberDark
import com.deepai.remote.ui.theme.ConnectingAmberLight
import com.deepai.remote.ui.theme.LocalGreenDark
import com.deepai.remote.ui.theme.LocalGreenLight

@Composable
fun ConnectionBadge(
    connection: ConnectionState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val tint = when (connection) {
        is ConnectionState.Connected -> when (connection.mode) {
            ConnectionMode.LOCAL -> if (dark) LocalGreenDark else LocalGreenLight
            ConnectionMode.TAILSCALE -> if (dark) LocalGreenDark else LocalGreenLight
            ConnectionMode.CLOUD -> if (dark) CloudBlueDark else CloudBlueLight
        }

        is ConnectionState.Connecting -> if (dark) ConnectingAmberDark else ConnectingAmberLight
        is ConnectionState.Offline -> MaterialTheme.colorScheme.error
        ConnectionState.Disconnected -> MaterialTheme.colorScheme.error
    }
    val label = when (connection) {
        is ConnectionState.Connected -> when (connection.mode) {
            ConnectionMode.LOCAL -> if (compact) "Local" else "Connected • Local Wi-Fi"
            ConnectionMode.TAILSCALE -> if (compact) "Tailscale" else "Connected • Tailscale"
            ConnectionMode.CLOUD -> if (compact) "Cloud" else "Connected • Cloud Tunnel"
        }

        is ConnectionState.Connecting -> if (compact) "Connecting" else "Connecting…"
        is ConnectionState.Offline -> "Offline"
        ConnectionState.Disconnected -> "Offline"
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = tint.copy(alpha = 0.14f),
        contentColor = tint,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 9.dp,
                vertical = if (compact) 2.dp else 3.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 6.dp else 7.dp)
                    .background(tint, CircleShape),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

fun connectionDescription(connection: ConnectionState): String = when (connection) {
    is ConnectionState.Connected -> when (connection.mode) {
        ConnectionMode.LOCAL -> "Local Wi-Fi"
        ConnectionMode.TAILSCALE -> "Tailscale VPN"
        ConnectionMode.CLOUD -> "Cloud tunnel"
    }

    is ConnectionState.Connecting -> connection.stage
    is ConnectionState.Offline -> "Offline"
    ConnectionState.Disconnected -> "Not connected"
}
