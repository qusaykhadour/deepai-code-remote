package com.deepai.remote.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deepai.remote.data.model.ScreenFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Near-live view of the desktop window. Taps are normalized to 0..1 so they
 * stay correct regardless of the phone's zoom or orientation.
 */
@Composable
fun ScreenViewerDialog(
    onScreen: suspend () -> Result<ScreenFrame>,
    onTap: suspend (Float, Float) -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    var frame by remember { mutableStateOf<ScreenFrame?>(null) }
    var bitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tapsEnabled by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxSize(0.9f),
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Live desktop", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = frame?.let { "Tap to click • ${it.width}×${it.height}" }
                                ?: "Connecting to the desktop screen…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close live screen")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(androidx.compose.ui.graphics.Color.Black)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = bitmap
                    if (shown != null && frame != null) {
                        val ratio = shown.width.toFloat() / shown.height.toFloat()
                        Image(
                            bitmap = shown,
                            contentDescription = "Live DeepAI Code window",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio)
                                .pointerInput(tapsEnabled) {
                                    detectTapGestures { offset ->
                                        if (!tapsEnabled) return@detectTapGestures
                                        val width = size.width.toFloat().takeIf { it > 0f }
                                            ?: return@detectTapGestures
                                        val height = size.height.toFloat().takeIf { it > 0f }
                                            ?: return@detectTapGestures
                                        tapsEnabled = false
                                        scope.launch {
                                            onTap(
                                                (offset.x / width).coerceIn(0f, 1f),
                                                (offset.y / height).coerceIn(0f, 1f),
                                            ).onFailure {
                                                error = it.message ?: "The tap could not be sent."
                                            }
                                            tapsEnabled = true
                                        }
                                    }
                                },
                        )
                    } else {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "  One tap equals one left click on the desktop.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            onScreen()
                .onSuccess { next ->
                    frame = next
                    error = null
                    val decoded = withContext(Dispatchers.IO) {
                        val bytes = runCatching {
                            android.util.Base64.decode(next.image, android.util.Base64.DEFAULT)
                        }.getOrNull() ?: return@withContext null
                        runCatching {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (decoded != null) bitmap = decoded
                }
                .onFailure { error = it.message ?: "The screen is unavailable." }
            delay(1_200)
        }
    }
}
