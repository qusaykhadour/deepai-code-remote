package com.deepai.remote.ui.pairing

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val POLICY_URL =
    "https://github.com/qusaykhadour/deepai-code-remote/blob/main/PRIVACY_POLICY.md"

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
        title = { Text("Privacy policy") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                PolicySection(
                    title = "What the app stores",
                    body = "The bridge addresses and an encrypted pairing token are saved on this " +
                        "phone. The token is encrypted with a key held by Android Keystore.",
                )
                PolicySection(
                    title = "What leaves the phone",
                    body = "Commands, chat text, and screen taps go only to the desktop bridge you " +
                        "paired with. The camera is used only for the pairing QR code and frames " +
                        "are processed on-device by ML Kit.",
                )
                PolicySection(
                    title = "Cloud tunnel",
                    body = "If you use the public URL, traffic passes through a Cloudflare Quick " +
                        "Tunnel. The tunnel URL is unlisted but not a secret; the token still " +
                        "authenticates every request and HTTPS protects the connection.",
                )
                PolicySection(
                    title = "Optional Gist fallback",
                    body = "A private Gist can hold the latest bridge URLs. It never contains the " +
                        "pairing token, and the app reads it only over HTTPS.",
                )
                PolicySection(
                    title = "No analytics",
                    body = "The app has no advertising, analytics, crash reporting, or third-party " +
                        "tracking SDK. It keeps no chat database on the phone.",
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Full policy",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = POLICY_URL,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(POLICY_URL))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    onDismiss()
                },
            ) { Text("Open on GitHub") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun PolicySection(title: String, body: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}
