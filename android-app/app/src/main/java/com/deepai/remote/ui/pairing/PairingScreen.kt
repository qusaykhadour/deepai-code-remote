package com.deepai.remote.ui.pairing

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.deepai.remote.data.PairingPayload
import kotlinx.coroutines.launch

@Composable
fun PairingScreen(
    savedError: String?,
    onSave: suspend (PairingPayload) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var manualMode by rememberSaveable { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var showCameraRationale by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var cameraDenied by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    var localUrl by rememberSaveable { mutableStateOf("") }
    var tailscaleUrl by rememberSaveable { mutableStateOf("") }
    var publicUrl by rememberSaveable { mutableStateOf("") }
    var gistRawUrl by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(savedError) {
        if (!savedError.isNullOrBlank()) errorText = savedError
    }

    val hasCamera = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showScanner = true
        } else {
            cameraDenied = true
            manualMode = true
            errorText = "Camera access was denied. You can enter the pairing details manually."
        }
    }

    fun openScanner() {
        when {
            !hasCamera -> {
                manualMode = true
                errorText = "This device has no camera. Enter the pairing details manually."
            }

            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED -> showScanner = true

            else -> showCameraRationale = true
        }
    }

    fun submit(payload: PairingPayload) {
        if (saving) return
        saving = true
        scope.launch {
            val error = onSave(payload)
            if (error != null) errorText = error
            saving = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .background(
                        brush = Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary,
                            ),
                        ),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "DeepAI Code Remote",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Pair with your desktop, then control the agent from anywhere.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 1.dp,
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = if (manualMode) "Manual pairing" else "Scan to pair",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (manualMode) {
                            "Paste the values printed with the QR code. Only the local URL and token are required."
                        } else {
                            "Scan the QR code printed by desktop-bridge in your terminal. It contains the local URL, the cloud URL and the access token."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    ErrorBanner(
                        message = errorText,
                        showSettings = cameraDenied,
                        onOpenSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                            runCatching { context.startActivity(intent) }
                        },
                        onDismiss = {
                            errorText = null
                            cameraDenied = false
                        },
                    )

                    if (manualMode) {
                        OutlinedTextField(
                            value = localUrl,
                            onValueChange = { localUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Local URL") },
                            placeholder = { Text("http://bridge.local:8080") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Link, contentDescription = null)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        OutlinedTextField(
                            value = publicUrl,
                            onValueChange = { publicUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Public URL (optional)") },
                            placeholder = { Text("https://example.trycloudflare.com") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Cloud, contentDescription = null)
                            },
                            supportingText = {
                                Text("Used automatically when the local network is not reachable.")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        OutlinedTextField(
                            value = tailscaleUrl,
                            onValueChange = { tailscaleUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Tailscale URL (optional)") },
                            placeholder = { Text("http://<tailscale-ip>:8080") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Computer, contentDescription = null)
                            },
                            supportingText = {
                                Text("Used when Wi-Fi is unavailable but Tailscale is connected.")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        OutlinedTextField(
                            value = gistRawUrl,
                            onValueChange = { gistRawUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Gist fallback URL (optional)") },
                            placeholder = { Text("https://gist.githubusercontent.com/…/raw/…") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Cloud, contentDescription = null)
                            },
                            supportingText = {
                                Text("A private Gist with the latest bridge URLs, without the token.")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Pairing token") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Lock, contentDescription = null)
                            },
                            trailingIcon = {
                                IconButton(onClick = { tokenVisible = !tokenVisible }) {
                                    Icon(
                                        imageVector = if (tokenVisible) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = if (tokenVisible) {
                                            "Hide token"
                                        } else {
                                            "Show token"
                                        },
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            visualTransformation = if (tokenVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                        )

                        Button(
                            onClick = {
                                val normalized = PairingPayload(
                                    localUrl = localUrl,
                                    tailscaleUrl = tailscaleUrl.takeIf { it.isNotBlank() },
                                    publicUrl = publicUrl.takeIf { it.isNotBlank() },
                                    gistRawUrl = gistRawUrl.takeIf { it.isNotBlank() },
                                    token = token,
                                ).normalized()
                                if (normalized == null) {
                                    errorText = "Check the URLs and enter the token from the " +
                                        "desktop-bridge terminal (16+ characters)."
                                } else {
                                    submit(normalized)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            enabled = localUrl.isNotBlank() && token.isNotBlank() && !saving,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Outlined.Lock, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Save and connect")
                            }
                        }

                        TextButton(
                            onClick = {
                                manualMode = false
                                errorText = null
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Scan a QR code instead")
                        }
                    } else {
                        Button(
                            onClick = { openScanner() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            enabled = !saving,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.size(10.dp))
                            Text("Scan pairing QR code")
                        }

                        OutlinedButton(
                            onClick = {
                                manualMode = true
                                errorText = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Outlined.Keyboard, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Enter details manually")
                        }

                        if (!hasCamera) {
                            Text(
                                text = "No camera was found on this device. Manual entry is the way to go.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Computer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Where do I find the code?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "1. Start desktop-bridge on the PC that runs DeepAI Code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "2. The terminal prints a QR code, the local URL and the pairing token.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "3. Keep the bridge running while you use the app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            TextButton(onClick = { showPrivacy = true }) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Privacy policy")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "The token is stored encrypted on this device and is never shown in logs.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (showCameraRationale) {
        AlertDialog(
            onDismissRequest = { showCameraRationale = false },
            icon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
            title = { Text("Camera access") },
            text = {
                Text(
                    "The camera is used only to scan the pairing QR code. " +
                        "Frames are processed on this phone by ML Kit and are never uploaded. " +
                        "You can deny access and enter the values manually instead.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraRationale = false
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCameraRationale = false
                        manualMode = true
                    },
                ) { Text("Enter manually") }
            },
        )
    }

    if (showPrivacy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacy = false })
    }

    if (showScanner) {
        QrScannerDialog(
            onDismiss = { showScanner = false },
            onDecoded = { raw ->
                showScanner = false
                val payload = PairingPayload.parse(raw)
                if (payload == null) {
                    errorText = "That QR code is not a DeepAI Code pairing code. " +
                        "Try the code printed by desktop-bridge."
                } else {
                    submit(payload)
                }
            },
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String?,
    showSettings: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (message.isNullOrBlank()) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(10.dp))
                Text(
                    text = message,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            if (showSettings) {
                TextButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Open app settings")
                }
            }
        }
    }
}
