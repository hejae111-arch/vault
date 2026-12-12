package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.core.net.toUri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.StoreApp
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.HudBadge
import com.example.ui.components.HudFrameCard
import com.example.util.DownloadState
import com.example.util.StudioImporter
import com.example.util.VaultStrings
import com.example.util.WebGameDownloader
import kotlinx.coroutines.delay

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebGameViewerScreen(
    app: StoreApp,
    strings: VaultStrings,
    isOfflineDownloaded: Boolean = false,
    downloadState: DownloadState = DownloadState.Idle,
    onDownloadClick: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    val effectiveWebUrl = remember(app.webUrl, app.sourceLink) {
        app.webUrl.trim().ifBlank { app.sourceLink.trim() }
    }
    val isLocalBundle = remember(effectiveWebUrl) {
        WebGameDownloader.isLocalBundleUrl(effectiveWebUrl)
    }
    val isAiStudioPreview = remember(effectiveWebUrl) {
        StudioImporter.isAiStudioPreviewUrl(effectiveWebUrl)
    }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var needsBrowserSignIn by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    // Keep screen awake + apply preferred orientation while playing
    DisposableEffect(app.preferredOrientation) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.requestedOrientation = when (app.preferredOrientation) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = prevOrientation
        }
    }

    // Pause WebView audio & timers on background
    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    webViewRef?.onPause()
                    webViewRef?.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.onResume()
                    webViewRef?.resumeTimers()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Timeout fallback if server blocks embedding or stalls (longer for AI Studio previews & local TSX builds)
    LaunchedEffect(reloadKey, isLoading) {
        if (isLoading) {
            delay(if (isLocalBundle || isAiStudioPreview) 25_000L else 12_000L)
            if (isLoading && loadError == null && !needsBrowserSignIn) {
                loadError = if (isLocalBundle) {
                    "Taking longer than usual to start this project bundle. Make sure you have internet if it is an uncompiled AI Studio React/TSX ZIP."
                } else {
                    "Timed out loading inline frame (preview may still be waking up or require sign-in). Retry or open in browser."
                }
            }
        }
    }

    BackHandler {
        showLeaveDialog = true
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(strings.leaveGameTitle) },
            text = { Text(strings.leaveGameMessage) },
            confirmButton = {
                Button(onClick = {
                    showLeaveDialog = false
                    onClose()
                }) {
                    Text(strings.leaveButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text(strings.stayButton)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
    ) {
        if (!effectiveWebUrl.startsWith("https://", ignoreCase = true)) {
            HudFrameCard(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                accentColor = MaterialTheme.colorScheme.error,
            ) {
                Text("SECURITY BLOCK", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(6.dp))
                Text("Only HTTPS links are permitted in Mike Vault.")
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = onClose) { Text("Close") }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.mediaPlaybackRequiresUserGesture = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                return WebGameDownloader.resolveInterceptedResource(ctx, app.id, reqUrl)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val host = request?.url?.host?.lowercase().orEmpty()
                                if (!isLocalBundle && (host == "accounts.google.com" || host.endsWith(".accounts.google.com"))) {
                                    isLoading = false
                                    needsBrowserSignIn = true
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val host = url?.toUri()?.host?.lowercase().orEmpty()
                                if (!isLocalBundle && (host == "accounts.google.com" || host.endsWith(".accounts.google.com"))) {
                                    needsBrowserSignIn = true
                                }
                                isLoading = false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    loadError = error?.description?.toString() ?: "Failed to load web app."
                                }
                            }
                        }
                        loadUrl(effectiveWebUrl)
                        webViewRef = this
                    }
                },
                update = { view ->
                    if (reloadKey > 0 && (view.url.isNullOrBlank() || view.url == "about:blank")) {
                        view.loadUrl(effectiveWebUrl)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Loading overlay with app icon
        if (isLoading && loadError == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIconThumbnail(app = app, sizeDp = 76)
                    Text(app.name, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = when {
                            isLocalBundle -> "LOADING GAME BUNDLE..."
                            isAiStudioPreview -> "OPENING AI STUDIO PREVIEW..."
                            else -> "ESTABLISHING SECURE HTTPS LINK..."
                        },
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // Google Sign-In prompt for private unpublished AI Studio dev/editor links
        if (needsBrowserSignIn && loadError == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.95f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                HudFrameCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.secondary,
                ) {
                    Text(
                        text = "GOOGLE SIGN-IN REQUIRED",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "This unpublished Google AI Studio link requires your Google account. Open it in Chrome where you're signed in — or download the app's ZIP from AI Studio and upload it on the ZIP / Code tab to play right inside Mike Vault.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, effectiveWebUrl.toUri()))
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                            Text(" Open in Browser")
                        }
                        OutlinedButton(
                            onClick = {
                                needsBrowserSignIn = false
                                isLoading = true
                                reloadKey++
                                webViewRef?.loadUrl(effectiveWebUrl)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text(" Retry")
                        }
                    }
                }
            }
        }

        // Error / Timeout fallback with Retry & Open in Browser
        if (loadError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                    Text("VIEWER FALLBACK", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(loadError.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            loadError = null
                            isLoading = true
                            reloadKey++
                            webViewRef?.loadUrl(effectiveWebUrl)
                        }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text(" Retry")
                        }
                        if (!isLocalBundle) {
                            OutlinedButton(onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, effectiveWebUrl.toUri()))
                                } catch (_: Exception) {}
                            }) {
                                Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                                Text(" Open Browser")
                            }
                        }
                    }
                }
            }
        }

        // Floating HUD Download / Offline / Browser / Close bar
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isOfflineDownloaded) {
                HudBadge(
                    text = "OFFLINE READY",
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else if (onDownloadClick != null) {
                IconButton(
                    onClick = onDownloadClick,
                    enabled = downloadState !is DownloadState.Downloading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.small)
                        .testTag("viewer_download_game_button"),
                ) {
                    if (downloadState is DownloadState.Downloading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Download, contentDescription = "Download game offline", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (!isLocalBundle) {
                IconButton(
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, effectiveWebUrl.toUri()))
                        } catch (_: Exception) {}
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.small),
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = "Open in external browser", tint = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(
                onClick = { showLeaveDialog = true },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.small)
                    .testTag("close_web_viewer_button"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close viewer", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}
