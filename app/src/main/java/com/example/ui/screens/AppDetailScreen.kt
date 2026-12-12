package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.AppReview
import com.example.data.model.AppStatus
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.HudBadge
import com.example.ui.components.HudFrameCard
import com.example.ui.components.HudLoadingPanel
import com.example.ui.components.VaultStoredImage
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DownloadState
import com.example.util.VaultStrings
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    appId: String,
    viewModel: VaultViewModel,
    strings: VaultStrings,
    onBack: () -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appStateFlow = remember(appId) { viewModel.observeAppDetail(appId) }
    val app by appStateFlow.collectAsStateWithLifecycle()

    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val profile = (userProfileState as? UiState.Success)?.data
    val isAdmin = profile?.isAdmin() == true

    val versionsFlow = remember(appId, isAdmin) { viewModel.observeVersions(appId, includeUnapproved = isAdmin) }
    val versions by versionsFlow.collectAsStateWithLifecycle()

    val reviewsFlow = remember(appId) { viewModel.observeReviews(appId) }
    val reviews by reviewsFlow.collectAsStateWithLifecycle()

    val wishlist by viewModel.wishlist.collectAsStateWithLifecycle()
    val downloadHistory by viewModel.downloads.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()
    val installRefreshTick by viewModel.installRefreshTick.collectAsStateWithLifecycle()

    val isWishlisted = wishlist.any { it.appId == appId }
    val hasDownloadedBefore = downloadHistory.any { it.appId == appId }
    val offlineRecord = offlineWebDownloads[appId]

    var showQrDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showUnknownSourcesGuide by remember { mutableStateOf(false) }
    var sortReviewsByHelpful by remember { mutableStateOf(false) }

    var reviewRating by remember { mutableIntStateOf(5) }
    var reviewComment by remember { mutableStateOf("") }
    var replyTextMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = { Text(app?.name ?: "APP TELEMETRY", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    app?.let { currentApp ->
                        IconButton(
                            onClick = { viewModel.toggleWishlist(currentApp, isWishlisted) },
                            modifier = Modifier.testTag("wishlist_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isWishlisted) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = "Toggle wishlist",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = { showQrDialog = true },
                            modifier = Modifier.testTag("show_qr_button"),
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = "App QR code")
                        }
                        IconButton(
                            onClick = {
                                val shareLink = if (currentApp.isWebApp() && currentApp.webUrl.isNotBlank()) {
                                    "Check out ${currentApp.name} on Mike Vault: mikevault://app/${currentApp.id} (${currentApp.webUrl})"
                                } else {
                                    "Check out ${currentApp.name} on Mike Vault: mikevault://app/${currentApp.id}"
                                }
                                try {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareLink)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share ${currentApp.name}"))
                                } catch (e: Exception) {
                                    viewModel.showMessage(e.localizedMessage ?: "Unable to share link")
                                }
                            },
                            modifier = Modifier.testTag("share_app_button"),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share app")
                        }
                    }
                }
            )
        }
    ) { padding ->
        val currentApp = app
        if (currentApp == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                HudLoadingPanel("LOADING APP PACKAGE...")
            }
            return@Scaffold
        }

        if (showQrDialog) {
            val qrBitmap: Bitmap? = remember(currentApp.id) {
                ApkInspectorAndInstaller.generateQrBitmap("mikevault://app/${currentApp.id}")
            }
            AlertDialog(
                onDismissRequest = { showQrDialog = false },
                title = { Text("SHARE VIA QR CODE") },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR code for ${currentApp.name}",
                                modifier = Modifier
                                    .size(220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)),
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "mikevault://app/${currentApp.id}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { showQrDialog = false }) { Text("Done") }
                }
            )
        }

        if (showReportDialog) {
            ReportAbuseDialog(
                appName = currentApp.name,
                onSubmit = { reason, details ->
                    viewModel.submitReport(currentApp.id, currentApp.name, reason, details)
                    showReportDialog = false
                },
                onDismiss = { showReportDialog = false },
            )
        }

        if (showUnknownSourcesGuide) {
            AlertDialog(
                onDismissRequest = { showUnknownSourcesGuide = false },
                title = { Text("ALLOW INSTALL UNKNOWN APPS") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Android requires your permission before Mike Vault can install verified APKs:")
                        Text("1. Tap 'Open Android Settings' below.")
                        Text("2. Toggle ON 'Allow from this source' for Mike Vault.")
                        Text("3. Return here and tap Install again.")
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showUnknownSourcesGuide = false
                        ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
                    }) {
                        Text("Open Android Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showUnknownSourcesGuide = false }) { Text("Cancel") }
                }
            )
        }

        val installedInfo = remember(currentApp.packageName, installRefreshTick) {
            ApkInspectorAndInstaller.getInstalledVersionInfo(context, currentApp.packageName)
        }
        val cachedApkFile = remember(currentApp.id, downloadStates[currentApp.id], installRefreshTick) {
            ApkInspectorAndInstaller.getDownloadedApkFile(context, currentApp.id)
        }
        val hasUpdate = if (currentApp.isWebApp()) {
            offlineRecord != null && currentApp.versionCode > offlineRecord.versionCode
        } else {
            installedInfo != null && currentApp.versionCode > installedInfo.first
        }
        val dlState = downloadStates[currentApp.id] ?: DownloadState.Idle

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header Card
            item {
                HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconThumbnail(app = currentApp, sizeDp = 72)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentApp.name, style = MaterialTheme.typography.headlineMedium)
                            Text(
                                text = currentApp.developerName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (currentApp.sourceAccountLabel.isNotBlank()) {
                                Text(
                                    text = "Account: ${currentApp.sourceAccountLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HudBadge(text = if (currentApp.isWebApp()) "WEB APP" else "ANDROID APK")
                                HudBadge(text = currentApp.category, color = MaterialTheme.colorScheme.secondary)
                                if (currentApp.versionCode > 1L) {
                                    HudBadge(text = "UPDATED", color = MaterialTheme.colorScheme.tertiary)
                                }
                                if (currentApp.status != AppStatus.APPROVED) {
                                    HudBadge(text = currentApp.status, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    // Telemetry Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TelemetryCell("RATING", if (currentApp.ratingCount > 0) "${String.format(Locale.US, "%.1f", currentApp.averageRating)}★ (${currentApp.ratingCount})" else "New")
                        TelemetryCell("VERSION", "v${currentApp.versionName} (${currentApp.versionCode})")
                        TelemetryCell("SIZE", ApkInspectorAndInstaller.formatBytes(currentApp.sizeBytes))
                        TelemetryCell("DOWNLOADS", "${currentApp.downloadCount}")
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary Action: Web Game/App PLAY + OFFLINE DOWNLOAD vs Android APK Download/Install/Update
                    if (currentApp.isWebApp()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (currentApp.status != AppStatus.APPROVED) {
                                                onOpenWebViewer(currentApp)
                                            } else {
                                                val allowed = viewModel.canPlayAiAppToday(currentApp)
                                                if (allowed) {
                                                    viewModel.recordWebLaunch(currentApp)
                                                    onOpenWebViewer(currentApp)
                                                } else {
                                                    viewModel.showMessage("Daily AI play limit (${currentApp.aiPlayLimitPerUser}) reached for this game.")
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("play_web_app_button"),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        when {
                                            currentApp.status != AppStatus.APPROVED -> "Test my game"
                                            offlineRecord != null -> if (currentApp.isGame) "Play (Offline Ready)" else "Open (Offline Ready)"
                                            currentApp.isGame -> strings.playAction
                                            else -> strings.openAction
                                        }
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val pinned = ApkInspectorAndInstaller.pinWebAppShortcut(
                                            context, currentApp.id, currentApp.name, currentApp.webUrl
                                        )
                                        viewModel.showMessage(
                                            if (pinned) "Added ${currentApp.name} to home screen."
                                            else "Launcher does not support pinned shortcuts."
                                        )
                                    },
                                    modifier = Modifier.height(50.dp).testTag("add_to_homescreen_button"),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = "Add to home screen")
                                }
                            }

                            WebDownloadControls(
                                app = currentApp,
                                offlineRecord = offlineRecord,
                                hasUpdate = hasUpdate,
                                dlState = dlState,
                                onDownload = { viewModel.startWebGameDownload(currentApp) },
                                onCancel = { viewModel.cancelApkDownload(currentApp.id) },
                                onSaveToDeviceDownloads = { viewModel.saveGameToDeviceDownloads(currentApp) },
                                onDeleteOffline = { viewModel.removeOfflineWebGame(currentApp.id) },
                            )
                        }
                    } else {
                        ApkDownloadControls(
                            app = currentApp,
                            installedVersionCode = installedInfo?.first,
                            hasUpdate = hasUpdate,
                            hasCachedApk = cachedApkFile != null,
                            dlState = dlState,
                            onDownload = {
                                if (!ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                    showUnknownSourcesGuide = true
                                } else {
                                    viewModel.startOrResumeApkDownload(currentApp)
                                }
                            },
                            onInstallCached = {
                                if (!ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                    showUnknownSourcesGuide = true
                                } else {
                                    viewModel.installCachedApk(currentApp)
                                }
                            },
                            onSaveApkToDownloads = { viewModel.saveGameToDeviceDownloads(currentApp) },
                            onOpenGitHubReleases = {
                                val repoUrl = "https://github.com/${currentApp.githubRepo.trim()}/releases"
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, repoUrl.toUri()))
                                } catch (_: Exception) {
                                    viewModel.showMessage("Could not open $repoUrl")
                                }
                            },
                            onPause = { viewModel.pauseApkDownload(currentApp.id) },
                            onCancel = { viewModel.cancelApkDownload(currentApp.id) },
                            onOpenInstalled = {
                                if (!ApkInspectorAndInstaller.launchInstalledApp(context, currentApp.packageName)) {
                                    viewModel.showMessage("Unable to launch ${currentApp.packageName}")
                                }
                            },
                        )
                    }
                }
            }

            // Trust & Game Notices
            if (currentApp.usesAi || currentApp.needsInternet || currentApp.isGame) {
                item {
                    HudFrameCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                    ) {
                        Text("SYSTEM SPECS & TRUST NOTICES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HudBadge(text = "Age: ${currentApp.ageRating}")
                            if (currentApp.playerMode != "none") {
                                HudBadge(text = "Mode: ${currentApp.playerMode}")
                            }
                            if (currentApp.controls.isNotEmpty()) {
                                HudBadge(text = "Controls: ${currentApp.controls.joinToString("/")}")
                            }
                        }
                        if (currentApp.usesAi) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (currentApp.aiPlayLimitPerUser > 0) {
                                        "Uses Gemini AI (${currentApp.aiPlayLimitPerUser} plays/day limit per user)."
                                    } else {
                                        "Uses Gemini AI features."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (currentApp.needsInternet) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Requires active internet connection.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // Screenshots
            if (currentApp.screenshotUrls.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(currentApp.screenshotUrls) { url ->
                            VaultStoredImage(
                                model = url,
                                contentDescription = "Screenshot",
                                modifier = Modifier
                                    .width(240.dp)
                                    .height(150.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
            }

            // Description, What's New, SHA-256 & Permissions
            item {
                HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                    Text("OVERVIEW", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    if (currentApp.tagline.isNotBlank()) {
                        Text(currentApp.tagline, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(
                        text = currentApp.description.ifBlank { "Published from Google AI Studio." },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (currentApp.whatsNew.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("WHAT'S NEW", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text(currentApp.whatsNew, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("PACKAGE ID: ${currentApp.packageName.ifBlank { "web.app" }}", style = MaterialTheme.typography.labelSmall)
                    if (currentApp.sha256Hash.isNotBlank()) {
                        Text("SHA-256: ${currentApp.sha256Hash}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    if (currentApp.permissions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("REQUESTED APK PERMISSIONS (${currentApp.permissions.size}):", style = MaterialTheme.typography.labelSmall)
                        Text(
                            text = currentApp.permissions.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showReportDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("report_app_button"),
                    ) {
                        Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Report App")
                    }
                }
            }

            // Version History & Rollback
            if (versions.isNotEmpty()) {
                item {
                    HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                        Text("VERSION HISTORY & ROLLBACK", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(8.dp))
                        versions.forEach { ver ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("v${ver.versionName} (code ${ver.versionCode})", style = MaterialTheme.typography.titleSmall)
                                    if (ver.whatsNew.isNotBlank()) {
                                        Text(ver.whatsNew, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (!currentApp.isWebApp() && ver.apkUrl.isNotBlank()) {
                                    TextButton(onClick = {
                                        if (!ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                            showUnknownSourcesGuide = true
                                        } else {
                                            viewModel.startOrResumeApkDownload(
                                                currentApp,
                                                overrideUrl = ver.apkUrl,
                                                overrideSha = ver.sha256Hash,
                                            )
                                        }
                                    }) {
                                        Text(if (ver.versionCode < currentApp.versionCode) "Rollback" else "Install")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Ratings & Reviews Section
            item {
                val sortedReviews = remember(reviews, sortReviewsByHelpful) {
                    if (sortReviewsByHelpful) {
                        reviews.sortedByDescending { it.helpfulCount }
                    } else {
                        reviews.sortedByDescending { it.createdAt?.seconds ?: 0L }
                    }
                }
                val myReview = reviews.firstOrNull { it.userId == viewModel.currentUserId }
                val isDevOwner = currentApp.developerId == viewModel.currentUserId

                HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("RATINGS & REVIEWS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !sortReviewsByHelpful,
                                onClick = { sortReviewsByHelpful = false },
                                label = { Text("Newest") },
                            )
                            FilterChip(
                                selected = sortReviewsByHelpful,
                                onClick = { sortReviewsByHelpful = true },
                                label = { Text("Helpful") },
                            )
                        }
                    }

                    // Rating Breakdown Bars
                    if (reviews.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        (5 downTo 1).forEach { stars ->
                            val count = reviews.count { it.rating.toInt() == stars }
                            val ratio = count.toFloat() / reviews.size.toFloat()
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Text("$stars★", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(28.dp))
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                )
                                Text("$count", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }

                    // Write/Edit Review (for downloaded users or web app launchers)
                    if (hasDownloadedBefore || currentApp.isWebApp()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (myReview != null) "Edit Your Review" else "Rate & Review",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Rating: $reviewRating ★", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(10.dp))
                            Slider(
                                value = reviewRating.toFloat(),
                                onValueChange = { reviewRating = it.roundToInt().coerceIn(1, 5) },
                                valueRange = 1f..5f,
                                steps = 3,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = reviewComment,
                            onValueChange = { reviewComment = it },
                            label = { Text("Write a review...") },
                            modifier = Modifier.fillMaxWidth().testTag("review_comment_input"),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    viewModel.submitReview(currentApp, reviewRating.toLong(), reviewComment, myReview)
                                    reviewComment = ""
                                },
                                modifier = Modifier.testTag("submit_review_button"),
                            ) {
                                Text(if (myReview != null) "Update Review" else "Post Review")
                            }
                            if (myReview != null) {
                                OutlinedButton(onClick = { viewModel.deleteReview(currentApp.id, myReview.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete review", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete")
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Download or launch this app to leave a verified review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    if (sortedReviews.isEmpty()) {
                        Text(
                            text = "No reviews yet. Be the first to share feedback once you try this app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    sortedReviews.forEach { rev: AppReview ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${rev.userName} • ${rev.rating}★", style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = { viewModel.markReviewHelpful(currentApp.id, rev.id) }) {
                                    Icon(Icons.Filled.ThumbUp, contentDescription = "Helpful", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("${rev.helpfulCount}")
                                }
                            }
                            if (rev.comment.isNotBlank()) {
                                Text(rev.comment, style = MaterialTheme.typography.bodySmall)
                            }
                            if (rev.developerReply.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Developer reply: ${rev.developerReply}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (isDevOwner) {
                                val replyDraft = replyTextMap[rev.id] ?: rev.developerReply
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 6.dp),
                                ) {
                                    OutlinedTextField(
                                        value = replyDraft,
                                        onValueChange = { txt -> replyTextMap = replyTextMap + (rev.id to txt) },
                                        label = { Text("Developer reply") },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                    )
                                    Button(onClick = { viewModel.replyToReview(currentApp.id, rev.id, replyDraft) }) {
                                        Text("Reply")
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

@Composable
private fun TelemetryCell(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun WebDownloadControls(
    app: StoreApp,
    offlineRecord: com.example.util.OfflineWebGameRecord?,
    hasUpdate: Boolean,
    dlState: DownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSaveToDeviceDownloads: () -> Unit,
    onDeleteOffline: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        when (dlState) {
            is DownloadState.Downloading -> {
                val pct = if (dlState.totalBytes > 0) (dlState.downloadedBytes.toFloat() / dlState.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Downloading game ${(pct * 100).toInt()}% (${ApkInspectorAndInstaller.formatBytes(dlState.downloadedBytes)})",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Filled.Cancel, contentDescription = "Cancel download")
                    }
                }
            }
            is DownloadState.Error -> {
                Text(dlState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDownload, modifier = Modifier.weight(1f).height(48.dp)) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Download")
                    }
                    OutlinedButton(onClick = onSaveToDeviceDownloads, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = "Save HTML file")
                    }
                }
            }
            else -> {
                if (dlState is DownloadState.Success) {
                    Text(dlState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (offlineRecord != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.OfflinePin, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    "Downloaded on device • v${offlineRecord.versionName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    "${ApkInspectorAndInstaller.formatBytes(offlineRecord.sizeBytes)} (${offlineRecord.assetCount} files)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = onDeleteOffline, modifier = Modifier.testTag("delete_offline_web_button")) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove offline download", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (hasUpdate) {
                            Button(
                                onClick = onDownload,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("update_web_game_button"),
                            ) {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Update Download")
                            }
                        }
                        OutlinedButton(
                            onClick = onSaveToDeviceDownloads,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("save_html_downloads_button"),
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save to Downloads")
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onDownload,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("download_web_game_button"),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download Game")
                        }
                        OutlinedButton(
                            onClick = onSaveToDeviceDownloads,
                            modifier = Modifier.height(48.dp).testTag("save_html_downloads_button"),
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = "Save .html to device Downloads", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkDownloadControls(
    app: StoreApp,
    installedVersionCode: Long?,
    hasUpdate: Boolean,
    hasCachedApk: Boolean,
    dlState: DownloadState,
    onDownload: () -> Unit,
    onInstallCached: () -> Unit,
    onSaveApkToDownloads: () -> Unit,
    onOpenGitHubReleases: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onOpenInstalled: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val isLocalOnlyApk = app.apkUrl.isBlank() && hasCachedApk
        if (app.apkUrl.isBlank() && !hasCachedApk) {
            Text(
                "No direct APK file link is attached to this listing yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (app.githubRepo.isNotBlank()) {
                OutlinedButton(
                    onClick = onOpenGitHubReleases,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View GitHub Releases")
                }
            }
            return@Column
        }

        when (dlState) {
            is DownloadState.Downloading -> {
                val pct = if (dlState.totalBytes > 0) (dlState.downloadedBytes.toFloat() / dlState.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Downloading ${(pct * 100).toInt()}% (${ApkInspectorAndInstaller.formatBytes(dlState.downloadedBytes)})",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row {
                        IconButton(onClick = onPause) { Icon(Icons.Filled.Pause, contentDescription = "Pause download") }
                        IconButton(onClick = onCancel) { Icon(Icons.Filled.Cancel, contentDescription = "Cancel download") }
                    }
                }
            }
            is DownloadState.Paused -> {
                Text("Paused at ${ApkInspectorAndInstaller.formatBytes(dlState.downloadedBytes)}", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onDownload, modifier = Modifier.weight(1f)) { Text("Resume") }
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
            }
            is DownloadState.VerifyingHash -> {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("Verifying SHA-256 signature...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            is DownloadState.Installing -> {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("Launching Android PackageInstaller...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            is DownloadState.Error -> {
                Text(dlState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = if (isLocalOnlyApk) onInstallCached else onDownload,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isLocalOnlyApk) "Retry Install" else "Retry Download")
                    }
                    if (hasCachedApk) {
                        OutlinedButton(onClick = onSaveApkToDownloads, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = "Save APK to Downloads")
                        }
                    }
                }
            }
            is DownloadState.Success -> {
                Text(dlState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (installedVersionCode != null && !hasUpdate) {
                        Button(onClick = onOpenInstalled, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Open App")
                        }
                    } else if (hasCachedApk) {
                        Button(onClick = onInstallCached, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Install APK")
                        }
                    }
                    OutlinedButton(onClick = onSaveApkToDownloads, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = "Save APK to Downloads")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save APK")
                    }
                }
            }
            is DownloadState.Idle -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (installedVersionCode != null && !hasUpdate) {
                            Button(onClick = onOpenInstalled, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Open Installed")
                            }
                        } else {
                            Button(
                                onClick = if (isLocalOnlyApk) onInstallCached else onDownload,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("install_apk_button"),
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    when {
                                        isLocalOnlyApk -> "Install Local APK"
                                        hasUpdate -> "Update APK"
                                        else -> "Download & Install"
                                    }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onSaveApkToDownloads,
                            modifier = Modifier.height(48.dp).testTag("save_apk_downloads_button"),
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = "Save APK to phone Downloads")
                        }
                    }
                    if (hasCachedApk && !isLocalOnlyApk && (installedVersionCode == null || hasUpdate)) {
                        OutlinedButton(
                            onClick = onInstallCached,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("Install Already-Downloaded APK")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportAbuseDialog(
    appName: String,
    onSubmit: (reason: String, details: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val reasons = listOf("malware", "scam", "copyright", "inappropriate", "broken_link", "other")
    var selectedReason by remember { mutableStateOf("malware") }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $appName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                reasons.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedReason == r, onClick = { selectedReason = r })
                        Text(r.replace("_", " ").uppercase(), style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Additional details") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
