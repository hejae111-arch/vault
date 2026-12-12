package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.HudBadge
import com.example.ui.components.HudEmptyStatePanel
import com.example.ui.components.HudErrorPanel
import com.example.ui.components.HudFrameCard
import com.example.ui.components.HudLoadingPanel
import com.example.ui.components.HudOfflinePanel
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DownloadState
import com.example.util.VaultStrings

@Composable
fun MyAppsScreen(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    listState: LazyListState,
    onOpenApp: (String) -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
    onExploreClick: () -> Unit,
) {
    val context = LocalContext.current
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val wishlist by viewModel.wishlist.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()
    val installRefreshTick by viewModel.installRefreshTick.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showUnknownAppsGuide by remember { mutableStateOf(false) }

    val catalog = (appsState as? UiState.Success)?.data.orEmpty()
    val installedApps = remember(catalog, offlineWebDownloads, installRefreshTick) {
        viewModel.computeInstalledStoreApps(catalog)
    }
    val updatable = installedApps.filter { it.hasUpdate }

    if (showUnknownAppsGuide) {
        AlertDialog(
            onDismissRequest = { showUnknownAppsGuide = false },
            title = { Text("ALLOW INSTALL UNKNOWN APPS") },
            text = {
                Text("Enable 'Allow from this source' for Mike Vault in Android Settings so APK updates can install.")
            },
            confirmButton = {
                Button(onClick = {
                    showUnknownAppsGuide = false
                    ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
                }) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnknownAppsGuide = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!isOnline) {
            HudOfflinePanel(
                title = strings.offlineTitle,
                message = strings.offlineMessage,
                retryLabel = strings.retryAction,
                onRetry = { viewModel.retrySync() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Installed (${installedApps.size})", maxLines = 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Updates (${updatable.size})", maxLines = 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Wishlist (${wishlist.size})", maxLines = 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text("Alerts (${notifications.count { !it.isRead }})", maxLines = 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
            )
        }

        when (appsState) {
            is UiState.Loading -> {
                HudLoadingPanel("SYNCING MY APPS...", cardCount = 3)
            }
            is UiState.Error -> {
                HudErrorPanel((appsState as UiState.Error).message, onRetry = { viewModel.retrySync() })
            }
            is UiState.Success -> {
                when (selectedTab) {
                    0 -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (installedApps.isEmpty()) {
                                item {
                                    HudEmptyStatePanel(
                                        icon = Icons.Filled.Apps,
                                        title = "No downloaded or installed apps yet",
                                        message = "Games you download for offline play or install as Android APKs from Mike Vault appear here.",
                                        actionLabel = strings.homeTab,
                                        onAction = onExploreClick,
                                    )
                                }
                            } else {
                                items(installedApps, key = { it.app.id }) { item ->
                                    val dlState = downloadStates[item.app.id] ?: DownloadState.Idle
                                    val offlineInfo = offlineWebDownloads[item.app.id]
                                    HudFrameCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenApp(item.app.id) }) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            AppIconThumbnail(app = item.app, sizeDp = 52)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.app.name, style = MaterialTheme.typography.titleMedium)
                                                val sizeNote = if (offlineInfo != null) {
                                                    " • ${ApkInspectorAndInstaller.formatBytes(offlineInfo.sizeBytes)}"
                                                } else ""
                                                Text(
                                                    "Installed v${item.installedVersionName} • Latest v${item.app.versionName}$sizeNote",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (item.hasUpdate) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                HudBadge(
                                                    text = if (item.app.isWebApp()) "OFFLINE WEB" else "APK",
                                                    color = MaterialTheme.colorScheme.secondary,
                                                )
                                                if (item.hasUpdate) {
                                                    HudBadge(text = "UPDATE", color = MaterialTheme.colorScheme.tertiary)
                                                }
                                            }
                                        }

                                        if (dlState is DownloadState.Downloading) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            val pct = if (dlState.totalBytes > 0) (dlState.downloadedBytes.toFloat() / dlState.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    if (item.app.isWebApp()) {
                                                        viewModel.performCardPrimaryAction(
                                                            app = item.app,
                                                            onOpenWebViewer = onOpenWebViewer,
                                                            onNeedsInstallPermission = { showUnknownAppsGuide = true },
                                                        )
                                                    } else if (!ApkInspectorAndInstaller.launchInstalledApp(context, item.app.packageName)) {
                                                        viewModel.showMessage("Could not launch ${item.app.name}")
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().height(48.dp),
                                            ) {
                                                Icon(
                                                    if (item.app.isWebApp()) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = null,
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (item.app.isWebApp()) strings.playAction else strings.openAction)
                                            }
                                            if (item.hasUpdate) {
                                                Button(
                                                    onClick = {
                                                        if (!item.app.isWebApp() && !ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                                            showUnknownAppsGuide = true
                                                        } else {
                                                            viewModel.startGameDownload(item.app)
                                                        }
                                                    },
                                                    modifier = Modifier.minimumInteractiveComponentSize().height(48.dp),
                                                ) {
                                                    Text(strings.updateAction)
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.saveGameToDeviceDownloads(item.app) },
                                                modifier = Modifier.minimumInteractiveComponentSize().height(48.dp),
                                            ) {
                                                Icon(Icons.Filled.Download, contentDescription = "Save to Downloads")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    if (item.app.isWebApp()) {
                                                        viewModel.removeOfflineWebGame(item.app.id)
                                                    } else {
                                                        ApkInspectorAndInstaller.uninstallPackage(context, item.app.packageName)
                                                    }
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize().height(48.dp),
                                            ) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = strings.uninstallAction)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (updatable.isEmpty()) {
                                item {
                                    HudEmptyStatePanel(
                                        icon = Icons.Filled.SystemUpdate,
                                        title = "Everything is up to date",
                                        message = "When a developer publishes a newer approved version of an installed or downloaded game, it will show up here.",
                                    )
                                }
                            } else {
                                item {
                                    Button(
                                        onClick = {
                                            val hasApkUpdate = updatable.any { !it.app.isWebApp() }
                                            if (hasApkUpdate && !ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                                showUnknownAppsGuide = true
                                            } else {
                                                updatable.forEach { viewModel.startGameDownload(it.app) }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp).testTag("update_all_button"),
                                    ) {
                                        Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("${strings.updateAllAction} (${updatable.size})")
                                    }
                                }
                                items(updatable, key = { "upd_${it.app.id}" }) { item ->
                                    val dlState = downloadStates[item.app.id] ?: DownloadState.Idle
                                    HudFrameCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenApp(item.app.id) }) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            AppIconThumbnail(app = item.app, sizeDp = 50)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.app.name, style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    "v${item.installedVersionName} → v${item.app.versionName}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.tertiary,
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    if (!item.app.isWebApp() && !ApkInspectorAndInstaller.canRequestPackageInstalls(context)) {
                                                        showUnknownAppsGuide = true
                                                    } else {
                                                        viewModel.startGameDownload(item.app)
                                                    }
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize().height(48.dp),
                                            ) {
                                                Text(strings.updateAction)
                                            }
                                        }
                                        if (dlState is DownloadState.Downloading) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            val pct = if (dlState.totalBytes > 0) (dlState.downloadedBytes.toFloat() / dlState.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (wishlist.isEmpty()) {
                                item {
                                    HudEmptyStatePanel(
                                        icon = Icons.Filled.BookmarkBorder,
                                        title = "Wishlist is empty",
                                        message = "Save any app or game to keep track of it and receive update alerts.",
                                        actionLabel = strings.homeTab,
                                        onAction = onExploreClick,
                                    )
                                }
                            } else {
                                items(wishlist, key = { it.id }) { item ->
                                    HudFrameCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenApp(item.appId) }) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                            Column {
                                                Text(item.appName, style = MaterialTheme.typography.titleMedium)
                                                Text(item.appType.ifBlank { "Store Listing" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Text("${strings.openAction} →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (notifications.isEmpty()) {
                                item {
                                    HudEmptyStatePanel(
                                        icon = Icons.Filled.Notifications,
                                        title = "No alerts yet",
                                        message = "Approval notices and update alerts will appear here.",
                                    )
                                }
                            } else {
                                items(notifications, key = { it.id }) { notif ->
                                    HudFrameCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        accentColor = if (notif.isRead) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                                        onClick = {
                                            viewModel.markNotificationRead(notif.id)
                                            if (notif.appId.isNotBlank()) onOpenApp(notif.appId)
                                        }
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(notif.title, style = MaterialTheme.typography.titleSmall)
                                                Text(notif.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (!notif.isRead) HudBadge(text = "NEW")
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
}
