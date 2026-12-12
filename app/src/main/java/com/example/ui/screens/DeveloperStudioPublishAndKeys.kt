package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppStatus
import com.example.data.model.DeveloperToken
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.ConsoleSectionHeader
import com.example.ui.components.ConsoleStatusPill
import com.example.ui.components.ConsoleSurfaceCard
import com.example.ui.components.HudEmptyStatePanel
import com.example.ui.components.HudErrorPanel
import com.example.ui.components.HudLoadingPanel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperMyAppsTab(
    devAppsState: UiState<List<StoreApp>>,
    isBusy: Boolean,
    onOpenApp: (String) -> Unit,
    onTestApp: (StoreApp) -> Unit,
    onRepeatSend: (StoreApp) -> Unit,
    onEditApp: (StoreApp) -> Unit,
    onGoToUpload: () -> Unit,
    onPublishDraft: ((StoreApp) -> Unit)? = null,
) {
    var statusFilter by remember { mutableStateOf("ALL") }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (devAppsState) {
                is UiState.Loading -> item { HudLoadingPanel("LOADING UPLOADS...") }
                is UiState.Error -> item { HudErrorPanel(message = devAppsState.message) }
                is UiState.Success -> {
                    val allApps = devAppsState.data
                    if (allApps.isEmpty()) {
                        item {
                            HudEmptyStatePanel(
                                icon = Icons.Filled.Apps,
                                title = "No Uploads Yet",
                                message = "Pick an APK, AI Studio ZIP, or paste a game/app link on the Upload tab.",
                                actionLabel = "Upload Game or App",
                                onAction = onGoToUpload,
                            )
                        }
                    } else {
                        val approvedCount = allApps.count { it.status == AppStatus.APPROVED }
                        val pendingCount = allApps.count { it.status == AppStatus.PENDING }
                        val filtered = when (statusFilter) {
                            AppStatus.APPROVED -> allApps.filter { it.status == AppStatus.APPROVED }
                            AppStatus.PENDING -> allApps.filter { it.status == AppStatus.PENDING }
                            else -> allApps
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = statusFilter == "ALL",
                                    onClick = { statusFilter = "ALL" },
                                    label = { Text("All (${allApps.size})") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                                FilterChip(
                                    selected = statusFilter == AppStatus.APPROVED,
                                    onClick = { statusFilter = AppStatus.APPROVED },
                                    label = { Text("Live ($approvedCount)") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                                FilterChip(
                                    selected = statusFilter == AppStatus.PENDING,
                                    onClick = { statusFilter = AppStatus.PENDING },
                                    label = { Text("Drafts ($pendingCount)") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                            }
                        }

                        items(filtered, key = { it.id }) { app ->
                            val statusColor = when (app.status) {
                                AppStatus.APPROVED -> MaterialTheme.colorScheme.secondary
                                AppStatus.PENDING -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.error
                            }
                            ConsoleSurfaceCard(
                                modifier = Modifier.fillMaxWidth(),
                                accentColor = statusColor,
                                onClick = { onOpenApp(app.id) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppIconThumbnail(app = app, sizeDp = 54)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = app.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            ConsoleStatusPill(
                                                text = app.status.uppercase(),
                                                color = statusColor,
                                            )
                                        }
                                        Text(
                                            text = "v${app.versionName} (#${app.versionCode}) • ${app.downloadCount} installs",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (app.sourceAccountLabel.isNotBlank()) {
                                            Text(
                                                text = "Account: ${app.sourceAccountLabel}" +
                                                    if (app.sourceAccountEmail.isNotBlank()) " (${app.sourceAccountEmail})" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (app.sourceLink.isNotBlank()) {
                                            Text(
                                                text = app.sourceLink,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (app.sourceLink.isNotBlank() || app.webUrl.isNotBlank() || app.githubRepo.isNotBlank()) {
                                        Button(
                                            onClick = { onRepeatSend(app) },
                                            enabled = !isBusy,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("send_new_version_${app.id}"),
                                        ) {
                                            Icon(Icons.Filled.Update, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Update")
                                        }
                                    }
                                    if (app.status == AppStatus.PENDING && onPublishDraft != null) {
                                        Button(
                                            onClick = { onPublishDraft(app) },
                                            enabled = !isBusy,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("publish_draft_${app.id}"),
                                        ) {
                                            Icon(Icons.Filled.Publish, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Publish Live")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onTestApp(app) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("test_my_game_dev_${app.id}"),
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (app.isWebApp()) "Play" else "Test")
                                    }
                                    OutlinedButton(
                                        onClick = { onEditApp(app) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit")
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
fun DeveloperApiKeysTab(
    tokens: List<DeveloperToken>,
    tokenLabel: String,
    tokenRepo: String,
    onTokenLabelChange: (String) -> Unit,
    onTokenRepoChange: (String) -> Unit,
    isBusy: Boolean,
    onGenerateToken: () -> Unit,
    onLinkRepo: (DeveloperToken) -> Unit,
    onRevokeToken: (String) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ConsoleSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.secondary,
                    highlightTop = true,
                ) {
                    ConsoleSectionHeader(
                        icon = Icons.Filled.RocketLaunch,
                        title = "Automation & Releases",
                        subtitle = "Optional GitHub Releases webhook integration",
                        accentColor = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("1. Generate a hashed token below and store it in your GitHub Secrets.", style = MaterialTheme.typography.bodySmall)
                        Text("2. Link your owner/repo so releases publish directly to Mike Vault.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                ConsoleSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.primary,
                ) {
                    ConsoleSectionHeader(
                        icon = Icons.Filled.VpnKey,
                        title = "Issue Developer API Key",
                        subtitle = "Secrets display once and are stored as SHA-256 hashes",
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tokenLabel,
                        onValueChange = onTokenLabelChange,
                        label = { Text("Key Label") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tokenRepo,
                        onValueChange = onTokenRepoChange,
                        label = { Text("GitHub Repo (owner/repo)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onGenerateToken,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("generate_token_button"),
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generate Developer API Token")
                    }
                }
            }

            if (tokens.isEmpty()) {
                item {
                    HudEmptyStatePanel(
                        icon = Icons.Filled.VpnKey,
                        title = "No API Keys Issued",
                        message = "Generate a hashed key above if you want automated GitHub Release uploads.",
                    )
                }
            } else {
                items(tokens, key = { it.id }) { tok ->
                    val accent = if (tok.revoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    ConsoleSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accent,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(tok.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                ) {
                                    Text(
                                        text = "${tok.tokenPrefix}••••••••  •  ${tok.githubRepo.ifBlank { "No repo linked" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            ConsoleStatusPill(
                                text = if (tok.revoked) "REVOKED" else "ACTIVE",
                                color = accent,
                            )
                        }
                        if (!tok.revoked) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onLinkRepo(tok) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text("Link Repo")
                                }
                                OutlinedButton(
                                    onClick = { onRevokeToken(tok.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text("Revoke")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
