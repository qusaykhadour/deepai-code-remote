package com.deepai.remote.ui.workspace

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.awaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.deepai.remote.data.BridgeEndpoint
import com.deepai.remote.data.BridgeMode
import com.deepai.remote.data.NetworkPolicy
import com.deepai.remote.data.PairingPayload
import com.deepai.remote.data.bridgeEndpoints
import com.deepai.remote.network.EndpointProbe
import com.deepai.remote.network.EndpointRecovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ConnectionStatus(val label: String) {
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting"),
    OFFLINE("Offline"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebWorkspaceScreen(
    pairing: PairingPayload,
    onUnpair: () -> Unit,
    onRecovered: suspend (PairingPayload) -> String?,
) {
    val context = LocalContext.current
    var endpoints by remember(pairing) { mutableStateOf(pairing.bridgeEndpoints()) }
    var recoveryAttempted by remember(pairing) { mutableStateOf(false) }
    var barsCollapsed by rememberSaveable { mutableStateOf(false) }
    var barsInteraction by remember { mutableStateOf(0) }
    var renderGeneration by remember(pairing) { mutableStateOf(0) }
    var selected by remember(pairing) { mutableStateOf<BridgeEndpoint?>(null) }
    var status by remember(pairing) { mutableStateOf(ConnectionStatus.CONNECTING) }
    var detail by remember(pairing) { mutableStateOf("Finding your desktop") }
    var loadNonce by remember(pairing) { mutableStateOf(0) }
    var retryNonce by remember(pairing) { mutableStateOf(0) }
    var failed by remember(pairing) { mutableStateOf(false) }
    var avoidUrl by remember(pairing) { mutableStateOf<String?>(null) }
    var webView by remember(pairing) { mutableStateOf<WebView?>(null) }
    var fileCallback by remember(pairing) { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var retryJob by remember(pairing) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val currentFailed by rememberUpdatedState(failed)
    val currentStatus by rememberUpdatedState(status)
    val currentOnRecovered by rememberUpdatedState(onRecovered)

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        fileCallback?.onReceiveValue(uris?.takeIf { it.isNotEmpty() }?.toTypedArray())
        fileCallback = null
    }

    fun scheduleRetry() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            delay(3_000)
            if (currentFailed) {
                failed = false
                retryNonce++
            }
        }
    }

    fun mainFrameError(message: String) {
        failed = true
        status = ConnectionStatus.OFFLINE
        detail = message
        avoidUrl = selected?.url
        scheduleRetry()
    }

    fun connectUrl(endpoint: BridgeEndpoint): String =
        endpoint.url.trimEnd('/') + "/__bridge/connect#" + Uri.encode(pairing.token)

    fun forgetPairing() {
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        webView?.clearCache(true)
        webView?.clearHistory()
        webView?.clearFormData()
        onUnpair()
    }

    LaunchedEffect(pairing, retryNonce) {
        if (endpoints.isEmpty() && pairing.gistRawUrl.isNullOrBlank()) {
            status = ConnectionStatus.OFFLINE
            detail = "This pairing has no usable address"
            failed = true
            return@LaunchedEffect
        }
        status = if (selected == null) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING
        detail = "Checking available routes"
        val chosen = withContext(Dispatchers.IO) {
            EndpointProbe.choose(endpoints, avoidUrl)
        }
        if (chosen == null && !recoveryAttempted && !pairing.gistRawUrl.isNullOrBlank()) {
            recoveryAttempted = true
            status = ConnectionStatus.RECONNECTING
            detail = "Fetching the updated route"
            val recovered = withContext(Dispatchers.IO) { EndpointRecovery.recover(pairing) }
            if (recovered != null) {
                val recoveredEndpoints = recovered.bridgeEndpoints()
                val previousEndpoints = endpoints
                val freshEndpoints = recoveredEndpoints.filter { candidate ->
                    previousEndpoints.none { it.url == candidate.url }
                }
                val recoveredChoice = withContext(Dispatchers.IO) {
                    EndpointProbe.choose(freshEndpoints.ifEmpty { recoveredEndpoints }, avoidUrl)
                }
                endpoints = recoveredEndpoints
                if (recoveredChoice != null) {
                    selected = recoveredChoice
                    loadNonce++
                    failed = false
                    status = ConnectionStatus.CONNECTING
                    detail = "Updated route recovered"
                    val saveError = currentOnRecovered(recovered)
                    if (saveError != null) {
                        detail = "Using the new route; it could not be saved"
                    }
                    return@LaunchedEffect
                }
                currentOnRecovered(recovered)
                failed = true
                status = ConnectionStatus.OFFLINE
                detail = "Recovered route is not reachable yet"
                scheduleRetry()
                return@LaunchedEffect
            }
        }
        if (chosen == null) {
            failed = true
            status = ConnectionStatus.OFFLINE
            detail = "Desktop not reachable. Is the bridge running?"
            scheduleRetry()
        } else {
            failed = false
            status = ConnectionStatus.CONNECTING
            detail = "Connecting via ${chosen.mode.label}"
            selected = chosen
            loadNonce++
        }
    }

    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (currentFailed || currentStatus == ConnectionStatus.OFFLINE) {
                    failed = false
                    retryNonce++
                }
            }

            override fun onLost(network: Network) {
                if (currentStatus == ConnectionStatus.CONNECTED) {
                    failed = true
                    status = ConnectionStatus.OFFLINE
                    detail = "Network connection lost"
                    scheduleRetry()
                }
            }
        }
        val registered = runCatching {
            manager?.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)
        onDispose {
            if (registered) runCatching { manager?.unregisterNetworkCallback(callback) }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView?.onResume()
                Lifecycle.Event.ON_PAUSE -> webView?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val latestFileCallback by rememberUpdatedState(fileCallback)
    DisposableEffect(Unit) {
        onDispose {
            latestFileCallback?.onReceiveValue(null)
        }
    }

    BackHandler(enabled = true) {
        val view = webView
        if (view?.canGoBack() == true) {
            view.goBack()
        } else {
            (context as? Activity)?.finish()
        }
    }

    LaunchedEffect(status, barsCollapsed, barsInteraction, menuOpen) {
        if (status != ConnectionStatus.CONNECTED) {
            barsCollapsed = false
            return@LaunchedEffect
        }
        if (barsCollapsed || menuOpen) return@LaunchedEffect
        delay(2_000)
        barsCollapsed = true
    }

    val statusColor = when (status) {
        ConnectionStatus.CONNECTED -> Color(0xFF6FD79A)
        ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> Color(0xFFF5C26B)
        ConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.error
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(visible = !barsCollapsed) {
            Column(
                modifier = Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed && !it.previousPressed }) {
                                barsInteraction++
                            }
                        }
                    }
                },
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "DeepAI Code",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Remote workspace",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { barsCollapsed = true }) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Hide toolbar")
                        }
                        IconButton(onClick = {
                            failed = false
                            avoidUrl = null
                            retryNonce++
                        }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Reconnect")
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Reconnect") },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    failed = false
                                    avoidUrl = null
                                    retryNonce++
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Unpair") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    confirmUnpair = true
                                },
                            )
                        }
                    },
                )
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (status == ConnectionStatus.CONNECTING ||
                            status == ConnectionStatus.RECONNECTING
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 2.dp,
                                color = statusColor,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = status.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                            )
                            Text(
                                text = buildString {
                                    selected?.let {
                                        append(it.mode.label)
                                        append(" · ")
                                        append(it.host)
                                    } ?: append(detail)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (status != ConnectionStatus.CONNECTING &&
                            status != ConnectionStatus.RECONNECTING
                        ) {
                            TextButton(onClick = {
                                failed = false
                                avoidUrl = null
                                retryNonce++
                            }) { Text("Retry") }
                        }
                    }
                }
            }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .navigationBarsPadding()
                .background(Color(0xFF0C0A10)),
        ) {
            val endpoint = selected
            if (endpoint != null) {
                key(endpoint.url, renderGeneration) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { viewContext ->
                        WebView(viewContext).apply {
                            val hostView = this
                            setBackgroundColor(AndroidColor.rgb(12, 10, 16))
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                loadsImagesAutomatically = true
                                mediaPlaybackRequiresUserGesture = false
                                allowFileAccess = false
                                allowContentAccess = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = WebSettings.LOAD_DEFAULT
                                setSupportMultipleWindows(false)
                                javaScriptCanOpenWindowsAutomatically = true
                                builtInZoomControls = false
                                displayZoomControls = false
                                useWideViewPort = true
                                loadWithOverviewMode = false
                                userAgentString = standardChromeUserAgent(
                                    WebSettings.getDefaultUserAgent(viewContext),
                                    Build.VERSION.RELEASE,
                                )
                            }
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                setAcceptThirdPartyCookies(hostView, true)
                            }
                            WebView.setWebContentsDebuggingEnabled(false)

                            var pageHadError = false
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?,
                                ) {
                                    pageHadError = false
                                    failed = false
                                    status = ConnectionStatus.CONNECTING
                                    detail = "Loading workspace"
                                }

                                override fun onPageCommitVisible(view: WebView?, url: String?) {
                                    installWorkspaceRepair(view)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (pageHadError) return
                                    if (url.isNullOrBlank() || url == "about:blank") return
                                    installWorkspaceRepair(view)
                                    if (url.contains("/__bridge/connect")) {
                                        detail = "Verifying pairing"
                                        status = ConnectionStatus.CONNECTING
                                    } else {
                                        failed = false
                                        status = ConnectionStatus.CONNECTED
                                        detail = "Workspace ready"
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        pageHadError = true
                                        mainFrameError(error?.description?.toString() ?: "Connection failed")
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: android.webkit.WebResourceResponse?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        pageHadError = true
                                        val code = errorResponse?.statusCode ?: 0
                                        mainFrameError("Bridge returned HTTP $code")
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: android.net.http.SslError?,
                                ) {
                                    pageHadError = true
                                    handler?.cancel()
                                    mainFrameError("The bridge certificate is not trusted")
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    goneDetail: RenderProcessGoneDetail?,
                                ): Boolean {
                                    if (webView === view) {
                                        webView = null
                                        pageHadError = true
                                        failed = true
                                        status = ConnectionStatus.OFFLINE
                                        detail = "Workspace renderer restarted"
                                        avoidUrl = null
                                        renderGeneration++
                                        retryNonce++
                                    }
                                    return true
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val uri = request?.url ?: return false
                                    val scheme = uri.scheme?.lowercase()
                                    if (scheme == "http" || scheme == "https") {
                                        if (scheme == "http") {
                                            val host = uri.host.orEmpty()
                                            val bridgeAuthority = Uri.parse(endpoint.url).authority
                                            if (!NetworkPolicy.isPrivateHost(host) ||
                                                !uri.authority.equals(bridgeAuthority, ignoreCase = true)
                                            ) {
                                                Toast.makeText(
                                                    viewContext,
                                                    "Only this bridge is allowed over HTTP",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                return true
                                            }
                                        }
                                        return false
                                    }
                                    if (scheme !in setOf("mailto", "tel", "sms")) return true
                                    return runCatching {
                                        viewContext.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                        true
                                    }.getOrDefault(true)
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: WebChromeClient.FileChooserParams?,
                                ): Boolean {
                                    if (filePathCallback == null) return false
                                    fileCallback?.onReceiveValue(null)
                                    fileCallback = filePathCallback
                                    val types = fileChooserParams?.acceptTypes
                                        ?.filter { it.contains("/") }
                                        ?.toTypedArray()
                                        ?.takeIf { it.isNotEmpty() }
                                        ?: arrayOf("*/*")
                                    return runCatching {
                                        fileLauncher.launch(types)
                                        true
                                    }.getOrElse {
                                        fileCallback = null
                                        false
                                    }
                                }

                                override fun onPermissionRequest(
                                    request: android.webkit.PermissionRequest?,
                                ) {
                                    request?.deny()
                                }
                            }

                            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                                runCatching {
                                    val downloadUri = Uri.parse(url)
                                    require(downloadUri.scheme == "http" || downloadUri.scheme == "https")
                                    val request = DownloadManager.Request(downloadUri).apply {
                                        val cookie = CookieManager.getInstance().getCookie(url)
                                        if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                                        val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                        setTitle(name)
                                        setMimeType(mimeType)
                                        setNotificationVisibility(
                                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
                                        )
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            setDestinationInExternalPublicDir(
                                                Environment.DIRECTORY_DOWNLOADS,
                                                name,
                                            )
                                        } else {
                                            setDestinationInExternalFilesDir(
                                                viewContext,
                                                Environment.DIRECTORY_DOWNLOADS,
                                                name,
                                            )
                                        }
                                        setAllowedOverMetered(true)
                                        setAllowedOverRoaming(false)
                                    }
                                    val manager = viewContext.getSystemService(DownloadManager::class.java)
                                        ?: error("Download manager unavailable")
                                    manager.enqueue(request)
                                    Toast.makeText(viewContext, "Download started", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(viewContext, "Download failed", Toast.LENGTH_SHORT).show()
                                }
                            })

                            webView = this
                        }
                    },
                    update = { view ->
                        webView = view
                        val key = endpoint.url + "|" + loadNonce
                        if (view.tag != key) {
                            view.tag = key
                            view.loadUrl(connectUrl(endpoint))
                        }
                    },
                    onRelease = { view ->
                        if (webView === view) webView = null
                        runCatching { view.stopLoading() }
                        runCatching { view.destroy() }
                    },
                )
                }
            } else if (status == ConnectionStatus.OFFLINE) {
                OfflinePanel(
                    detail = detail,
                    onRetry = {
                        failed = false
                        avoidUrl = null
                        retryNonce++
                    },
                    onUnpair = { confirmUnpair = true },
                )
            } else {
                ConnectingPanel(detail = detail)
            }
            if (barsCollapsed) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(8.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    tonalElevation = 3.dp,
                ) {
                    IconButton(onClick = {
                        barsInteraction++
                        barsCollapsed = false
                    }) {
                        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Show toolbar")
                    }
                }
            }
        }
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("Unpair this desktop?") },
            text = {
                Text("The encrypted pairing and the workspace session will be removed from this phone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnpair = false
                    forgetPairing()
                }) { Text("Unpair") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnpair = false }) { Text("Cancel") }
            },
        )
    }
}

private fun installWorkspaceRepair(view: WebView?) {
    view ?: return
    view.evaluateJavascript(viewportRepairScript(), null)
    view.evaluateJavascript(workspaceUiRepairScript(), null)
}

@Composable
private fun ConnectingPanel(detail: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color(0xFFC3BFFF))
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Opening your desktop",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE5E1E8),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA9A5B2),
            )
        }
    }
}

@Composable
private fun OfflinePanel(
    detail: String,
    onRetry: () -> Unit,
    onUnpair: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Desktop not reachable",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE5E1E8),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA9A5B2),
            )
            Spacer(Modifier.height(18.dp))
            Button(onClick = onRetry) { Text("Retry now") }
            TextButton(onClick = onUnpair) { Text("Unpair") }
        }
    }
}
