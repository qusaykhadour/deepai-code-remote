package com.deepai.remote.ui.pairing

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.deepai.remote.data.BridgeEndpoint
import com.deepai.remote.data.BridgeMode
import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.bridgeEndpoints
import kotlinx.coroutines.launch

@Composable
fun PairingScreen(
    savedError: String?,
    onSave: suspend (PairingPayload) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(savedError) }
    var saving by remember { mutableStateOf(false) }
    var scanner by remember { mutableStateOf(false) }
    var rationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var policy by remember { mutableStateOf(false) }

    val parsed = remember(input) { PairingPayload.parse(input) }
    val routes = remember(parsed) { parsed?.bridgeEndpoints().orEmpty() }

    LaunchedEffect(savedError) {
        if (savedError != null) error = savedError
    }

    fun openScanner() {
        scanner = true
    }

    fun requestCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        val activity = context as? android.app.Activity
        when {
            granted -> openScanner()
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true ->
                rationale = true
            else -> rationale = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionDenied = !granted
        if (granted) openScanner() else error = null
    }

    fun submit() {
        val payload = PairingPayload.parse(input)
        if (payload == null) {
            error = "Could not read this pairing document. Scan the QR code again or paste the full JSON."
            return
        }
        scope.launch {
            saving = true
            error = onSave(payload)
            saving = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0C0A10), Color(0xFF151020), Color(0xFF0B0910)),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = Color(0xFF211B35),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = Color(0xFFC3BFFF),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "DeepAI Code",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF1EDF8),
                    )
                    Text(
                        text = "REMOTE WORKSPACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9B95AA),
                    )
                }
            }

            Spacer(Modifier.height(36.dp))
            Text(
                text = "Your desktop, in your pocket.",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF5F1FB),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Scan the one QR code from the DeepAI Code bridge. " +
                    "The app keeps your token encrypted and connects through the fastest route.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB6B0C2),
            )

            Spacer(Modifier.height(28.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF1A1526),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    OutlinedButton(
                        onClick = { requestCamera() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Scan pairing QR code", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "The camera is used only for pairing. Frames stay on this device.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF8F899D),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Color(0xFF2A2438)),
                )
                Text(
                    text = "  OR PASTE A PAIRING LINK  ",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF8F899D),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Color(0xFF2A2438)),
                )
            }

            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Pairing link or QR JSON") },
                placeholder = {
                    Text(
                        text = "{\"localUrl\":\"http://…\", \"token\":\"…\"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                leadingIcon = { Icon(Icons.Outlined.Keyboard, contentDescription = null) },
                minLines = 4,
                maxLines = 7,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrect = false,
                ),
            )

            if (routes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "DETECTED ROUTES",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9B95AA),
                )
                Spacer(Modifier.height(6.dp))
                routes.forEach { route -> RouteRow(route) }
            }

            if (error != null) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            if (permissionDenied) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2A2030),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = Color(0xFFF5C26B),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Camera permission is off. You can still paste the pairing link.",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE0DAEA),
                        )
                        IconButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }
                        }) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = "Open settings",
                                tint = Color(0xFFC3BFFF),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { submit() },
                enabled = input.isNotBlank() && !saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Open workspace", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(18.dp))
            DeveloperCard()

            Spacer(Modifier.height(12.dp))
            TextButton(
                onClick = { policy = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Privacy policy")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (rationale) {
        AlertDialog(
            onDismissRequest = { rationale = false },
            icon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
            title = { Text("Camera permission") },
            text = {
                Text(
                    "DeepAI Code Remote uses the camera only to scan your pairing QR code. " +
                        "Frames are processed on this phone by ML Kit and are never uploaded.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    rationale = false
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { rationale = false }) { Text("Not now") }
            },
        )
    }

    if (scanner) {
        QrScannerDialog(
            onDismiss = { scanner = false },
            onDecoded = { raw ->
                scanner = false
                input = raw
                val payload = PairingPayload.parse(raw)
                if (payload == null) {
                    error = "This QR code is not a DeepAI Code pairing code."
                } else {
                    scope.launch {
                        saving = true
                        error = onSave(payload)
                        saving = false
                    }
                }
            },
        )
    }

    if (policy) PrivacyPolicyDialog(onDismiss = { policy = false })
}

@Composable
private fun DeveloperCard() {
    val uriHandler = LocalUriHandler.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF14101F),
        border = BorderStroke(1.dp, Color(0xFF2B2440)),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = Color(0xFF2A2142),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "QK",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD8D2FF),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Qusay Khadour",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF5F1FB),
                    )
                    Text(
                        text = "Developer & maintainer",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9B95AA),
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    tint = Color(0xFFC3BFFF),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "DEVELOPER & CONTACT",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF8F899D),
            )
            Spacer(Modifier.height(6.dp))
            DeveloperLink(
                icon = Icons.Outlined.Person,
                title = "GitHub profile",
                url = "https://github.com/qusaykhadour",
                onClick = { runCatching { uriHandler.openUri("https://github.com/qusaykhadour") } },
            )
            DeveloperLink(
                icon = Icons.Outlined.Code,
                title = "Project repository",
                url = "https://github.com/qusaykhadour/deepai-code-remote",
                onClick = {
                    runCatching {
                        uriHandler.openUri("https://github.com/qusaykhadour/deepai-code-remote")
                    }
                },
            )
            DeveloperLink(
                icon = Icons.Outlined.Public,
                title = "Facebook",
                url = "https://www.facebook.com/QUSAY.KHADOUR",
                onClick = {
                    runCatching { uriHandler.openUri("https://www.facebook.com/QUSAY.KHADOUR") }
                },
            )
        }
    }
}

@Composable
private fun DeveloperLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    url: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color(0xFFB8B1D6),
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFE6E0EE),
            )
            Text(
                text = url,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF9F98B3),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Outlined.OpenInNew,
            contentDescription = null,
            tint = Color(0xFF817A95),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun RouteRow(endpoint: BridgeEndpoint) {
    val icon = when (endpoint.mode) {
        BridgeMode.LOCAL -> Icons.Outlined.Wifi
        BridgeMode.TAILSCALE -> Icons.Outlined.VpnLock
        BridgeMode.CLOUD -> Icons.Outlined.Cloud
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = Color(0xFF262035),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFFC3BFFF),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = endpoint.mode.label,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFE6E0EE),
            )
            Text(
                text = endpoint.host,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF938CA2),
            )
        }
        Icon(
            Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF6FD79A),
            modifier = Modifier.size(17.dp),
        )
    }
}