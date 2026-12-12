package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.ConsoleSegmentedTabStrip
import com.example.ui.components.ConsoleStatusPill
import com.example.ui.components.ConsoleTabItem
import com.example.ui.components.HudBadge
import com.example.ui.components.HudFrameCard
import com.example.ui.viewmodel.VaultViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperStudioScreen(
    viewModel: VaultViewModel,
    onOpenApp: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    onTestApp: (StoreApp) -> Unit = {},
    onScanQrCode: () -> Unit = {},
) {
    val context = LocalContext.current
    val devAppsState by viewModel.developerApps.collectAsStateWithLifecycle()
    val tokens by viewModel.developerTokens.collectAsStateWithLifecycle()
    val accounts by viewModel.connectedAccounts.collectAsStateWithLifecycle()
    val lastToken by viewModel.lastCreatedToken.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var toolsSubTab by remember { mutableIntStateOf(0) }
    var editingApp by remember { mutableStateOf<StoreApp?>(null) }

    var repeatSendTarget by remember { mutableStateOf<StoreApp?>(null) }
    var repeatWhatsNew by remember { mutableStateOf("") }

    var tokenLabel by remember { mutableStateOf("Google AI Studio Key") }
    var tokenRepo by remember { mutableStateOf("") }
    var linkRepoTargetId by remember { mutableStateOf<String?>(null) }
    var linkRepoDraft by remember { mutableStateOf("") }

    if (lastToken != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissLastToken() },
            title = { Text("Developer API Key Generated") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Copy this token now. Only its SHA-256 hash is stored in Mike Vault:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    HudFrameCard {
                        Text(lastToken.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MikeVaultToken", lastToken))
                        viewModel.showMessage("Token copied to clipboard")
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Token")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.dismissLastToken() }) { Text("Done") }
            },
        )
    }

    if (linkRepoTargetId != null) {
        AlertDialog(
            onDismissRequest = { linkRepoTargetId = null },
            title = { Text("Link GitHub Repository") },
            text = {
                OutlinedTextField(
                    value = linkRepoDraft,
                    onValueChange = { linkRepoDraft = it },
                    label = { Text("owner/repository") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.linkRepo(linkRepoTargetId!!, linkRepoDraft)
                    linkRepoTargetId = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { linkRepoTargetId = null }) { Text("Cancel") }
            },
        )
    }

    repeatSendTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { repeatSendTarget = null },
            title = { Text("Update · ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Refreshes v${target.versionName} from ${target.sourceLink.ifBlank { target.webUrl.ifBlank { target.githubRepo } }}.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (target.sourceAccountLabel.isNotBlank()) {
                        HudBadge(text = "ACCOUNT: ${target.sourceAccountLabel}", color = MaterialTheme.colorScheme.secondary)
                    }
                    OutlinedTextField(
                        value = repeatWhatsNew,
                        onValueChange = { repeatWhatsNew = it },
                        label = { Text("What's new") },
                        minLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("repeat_whats_new_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.sendNewVersionFromSource(target, repeatWhatsNew) {
                            repeatSendTarget = null
                            repeatWhatsNew = ""
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_repeat_send_button"),
                ) {
                    Text(if (isBusy) "Updating..." else "Push Update")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { repeatSendTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val devApps = (devAppsState as? UiState.Success)?.data.orEmpty()
    val tabs = listOf(
        ConsoleTabItem(0, "Upload", Icons.Filled.CloudUpload, "studio_tab_send"),
        ConsoleTabItem(1, "My Apps", Icons.Filled.Apps, "studio_tab_my_apps", badgeCount = devApps.size),
        ConsoleTabItem(2, "Tools", Icons.Filled.VpnKey, "studio_tab_tools", badgeCount = accounts.size + tokens.size),
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    title = {
                        Column {
                            Text(
                                text = "Upload & Studio",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Share games and apps to Mike Vault",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        if (isBusy) {
                            ConsoleStatusPill(
                                text = "UPLOADING",
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
            }
        }
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ConsoleSegmentedTabStrip(
                    tabs = tabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    modifier = Modifier.widthIn(max = 780.dp),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            when (selectedTab) {
                0 -> UploadScreen(
                    viewModel = viewModel,
                    editingApp = editingApp,
                    onCancelEdit = { editingApp = null },
                    onOpenAccountsTab = {
                        selectedTab = 2
                        toolsSubTab = 0
                    },
                    onAfterUpload = { selectedTab = 1 },
                    onOpenApp = onOpenApp,
                    onPlayUploadedApp = onTestApp,
                    onScanQrCode = onScanQrCode,
                )

                1 -> DeveloperMyAppsTab(
                    devAppsState = devAppsState,
                    isBusy = isBusy,
                    onOpenApp = onOpenApp,
                    onTestApp = onTestApp,
                    onRepeatSend = { app ->
                        repeatSendTarget = app
                        repeatWhatsNew = ""
                    },
                    onEditApp = { app ->
                        editingApp = app
                        selectedTab = 0
                    },
                    onGoToUpload = { selectedTab = 0 },
                    onPublishDraft = { draft -> viewModel.adminApprove(draft.id) },
                )

                else -> Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        FilterChip(
                            selected = toolsSubTab == 0,
                            onClick = { toolsSubTab = 0 },
                            leadingIcon = { Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Accounts (${accounts.size})") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                        FilterChip(
                            selected = toolsSubTab == 1,
                            onClick = { toolsSubTab = 1 },
                            leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("API Keys (${tokens.size})") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    if (toolsSubTab == 0) {
                        ConnectedAccountsTab(viewModel = viewModel)
                    } else {
                        DeveloperApiKeysTab(
                            tokens = tokens,
                            tokenLabel = tokenLabel,
                            tokenRepo = tokenRepo,
                            onTokenLabelChange = { tokenLabel = it },
                            onTokenRepoChange = { tokenRepo = it },
                            isBusy = isBusy,
                            onGenerateToken = { viewModel.generateToken(tokenLabel, tokenRepo) },
                            onLinkRepo = { tok ->
                                linkRepoTargetId = tok.id
                                linkRepoDraft = tok.githubRepo
                            },
                            onRevokeToken = { viewModel.revokeToken(it) },
                        )
                    }
                }
            }
        }
    }
}
