package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppStatus
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.HudBadge
import com.example.ui.components.HudEmptyStatePanel
import com.example.ui.components.HudErrorPanel
import com.example.ui.components.HudFrameCard
import com.example.ui.components.HudLoadingPanel
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.VaultNotificationHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminPanelScreen(
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    onTestApp: (StoreApp) -> Unit = {},
) {
    val context = LocalContext.current
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val profile = (userProfileState as? UiState.Success)?.data
    val isAdmin = profile?.isAdmin() == true
    var hasNotifPermission by remember { mutableStateOf(VaultNotificationHelper.hasNotificationPermission(context)) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotifPermission = granted
        if (granted) {
            viewModel.showMessage("Push alerts enabled for waiting AI Studio submissions.")
        }
    }

    LaunchedEffect(isAdmin) {
        if (isAdmin) viewModel.startAdminObservers()
    }

    val adminAppsState by viewModel.adminApps.collectAsStateWithLifecycle()
    val adminReportsState by viewModel.adminReports.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("MIKE VAULT // ADMIN CONSOLE") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        }
    ) { padding ->
        if (!isAdmin) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                HudErrorPanel("Access Denied: Administrator privileges are required to view pending approvals and moderation queues.")
            }
            return@Scaffold
        }

        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { viewModel.adminRunWebHealthCheck() },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Filled.HealthAndSafety, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check Web Links")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                    Button(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("enable_admin_push_button"),
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Push Alerts")
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Approvals") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Reports") })
            }

            if (selectedTab == 0) {
                when (val state = adminAppsState) {
                    is UiState.Loading -> HudLoadingPanel("LOADING MODERATION QUEUE...")
                    is UiState.Error -> HudErrorPanel(state.message)
                    is UiState.Success -> {
                        val sorted = state.data.sortedBy { if (it.status == AppStatus.PENDING) 0 else 1 }
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (sorted.isEmpty()) {
                                item {
                                    HudEmptyStatePanel(
                                        icon = Icons.Filled.CheckCircle,
                                        title = "NO SUBMISSIONS WAITING",
                                        message = "When you send a game from Google AI Studio or publish an APK, it will appear here for approval.",
                                    )
                                }
                            } else {
                                items(sorted, key = { it.id }) { app ->
                                    HudFrameCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        accentColor = when (app.status) {
                                            AppStatus.PENDING -> MaterialTheme.colorScheme.tertiary
                                            AppStatus.APPROVED -> MaterialTheme.colorScheme.secondary
                                            else -> MaterialTheme.colorScheme.error
                                        },
                                        onClick = { onOpenApp(app.id) },
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(app.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                            HudBadge(text = app.status)
                                        }
                                        Text("Package: ${app.packageName} • v${app.versionName} (${app.versionCode})", style = MaterialTheme.typography.labelSmall)
                                        val sentAccountText = if (app.sourceAccountLabel.isNotBlank()) {
                                            "Sent from account: ${app.sourceAccountLabel}" +
                                                if (app.sourceAccountEmail.isNotBlank()) " (${app.sourceAccountEmail})" else ""
                                        } else {
                                            "Submitter: ${app.developerName} (${app.developerId.take(8)}...)"
                                        }
                                        Text(sentAccountText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        if (app.whatsNew.isNotBlank()) {
                                            Text("What's new: ${app.whatsNew}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (app.sha256Hash.isNotBlank()) {
                                            Text("SHA-256: ${app.sha256Hash.take(28)}...", style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (app.permissions.isNotEmpty()) {
                                            Text("Permissions: ${app.permissions.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        HudBadge(
                                            text = "AI SAFETY: ${app.aiSafetyRiskLabel}",
                                            color = when {
                                                app.aiSafetyRiskLabel.contains("High", true) -> MaterialTheme.colorScheme.error
                                                app.aiSafetyRiskLabel.contains("Review", true) -> MaterialTheme.colorScheme.tertiary
                                                else -> MaterialTheme.colorScheme.secondary
                                            },
                                        )
                                        if (app.aiSafetySummary.isNotBlank()) {
                                            Text(app.aiSafetySummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Button(
                                                onClick = { viewModel.adminApprove(app.id) },
                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_approve_${app.id}"),
                                            ) {
                                                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Approve")
                                            }
                                            OutlinedButton(
                                                onClick = { onTestApp(app) },
                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_test_game_${app.id}"),
                                            ) {
                                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Test my game")
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.adminReject(app.id) },
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            ) {
                                                Text("Reject")
                                            }
                                            IconButton(onClick = { viewModel.adminToggleFeatured(app) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                                Icon(
                                                    Icons.Filled.Star,
                                                    contentDescription = "Feature",
                                                    tint = if (app.isFeatured) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            IconButton(onClick = { viewModel.adminRemove(app.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                                Icon(Icons.Filled.DeleteForever, contentDescription = "Remove app", tint = MaterialTheme.colorScheme.error)
                                            }
                                            IconButton(onClick = { viewModel.adminBanUser(app.developerId, true) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                                Icon(Icons.Filled.Block, contentDescription = "Ban developer", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                when (val repState = adminReportsState) {
                    is UiState.Loading -> HudLoadingPanel("LOADING REPORTS...")
                    is UiState.Error -> HudErrorPanel(repState.message)
                    is UiState.Success -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (repState.data.isEmpty()) {
                                item {
                                    HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("NO OPEN REPORTS", style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            } else {
                                items(repState.data, key = { it.id }) { report ->
                                    HudFrameCard(modifier = Modifier.fillMaxWidth(), accentColor = MaterialTheme.colorScheme.error) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${report.appName} (${report.reason.uppercase()})", style = MaterialTheme.typography.titleSmall)
                                            HudBadge(text = report.status)
                                        }
                                        Text(report.details.ifBlank { "No details provided." }, style = MaterialTheme.typography.bodySmall)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    viewModel.adminRemove(report.appId)
                                                    viewModel.adminResolveReport(report.id, "resolved")
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                            ) {
                                                Text("Remove App Now")
                                            }
                                            OutlinedButton(onClick = { viewModel.adminResolveReport(report.id, "dismissed") }) {
                                                Text("Dismiss")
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
}
