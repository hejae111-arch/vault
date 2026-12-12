package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ConnectedAccount
import com.example.ui.components.ConsoleSectionHeader
import com.example.ui.components.ConsoleStatusPill
import com.example.ui.components.ConsoleSurfaceCard
import com.example.ui.components.HudEmptyStatePanel
import com.example.ui.components.HudFrameCard
import com.example.ui.viewmodel.VaultViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectedAccountsTab(
    viewModel: VaultViewModel,
) {
    val context = LocalContext.current
    val accounts by viewModel.connectedAccounts.collectAsStateWithLifecycle()
    val webhookSecret by viewModel.lastWebhookSecret.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var newLabel by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var newGithubRepo by remember { mutableStateOf("") }

    var renameTarget by remember { mutableStateOf<ConnectedAccount?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    var linkGithubTarget by remember { mutableStateOf<ConnectedAccount?>(null) }
    var linkGithubDraft by remember { mutableStateOf("") }

    var removeTarget by remember { mutableStateOf<ConnectedAccount?>(null) }

    if (webhookSecret != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissWebhookSecret() },
            title = { Text("GitHub Webhook Signing Secret") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Only the SHA-256 hash is stored in Mike Vault. Paste this signing secret into your GitHub repository Webhook settings (Content-Type: application/json, Events: Releases):",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    HudFrameCard {
                        Text(
                            text = webhookSecret.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MikeVaultWebhookSecret", webhookSecret))
                        viewModel.showMessage("Webhook secret copied to clipboard")
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Signing Secret")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.dismissWebhookSecret() }) { Text("Done") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Studio Account") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("Account Label") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_account_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameConnectedAccount(target.id, renameDraft)
                        renameTarget = null
                    },
                    enabled = renameDraft.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_rename_account_button"),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("Cancel") }
            },
        )
    }

    linkGithubTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { linkGithubTarget = null },
            title = { Text("Link GitHub · ${target.label}") },
            text = {
                OutlinedTextField(
                    value = linkGithubDraft,
                    onValueChange = { linkGithubDraft = it },
                    label = { Text("owner/repository or GitHub URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.linkGitHubToConnectedAccount(target.id, linkGithubDraft)
                        linkGithubTarget = null
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { linkGithubTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("Cancel") }
            },
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove ${target.label}?") },
            text = {
                Text("This removes the account connection (${target.googleEmail}) from your studio list. Games already sent or published stay safe in Mike Vault.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeConnectedAccount(target.id)
                        removeTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_remove_account_button"),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { removeTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("Cancel") }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ConsoleSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = MaterialTheme.colorScheme.primary,
                    highlightTop = true,
                ) {
                    ConsoleSectionHeader(
                        icon = Icons.Filled.AccountCircle,
                        title = "Connect AI Studio Account",
                        subtitle = "Organize releases across unlimited Google & GitHub accounts without affecting published apps.",
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newLabel,
                        onValueChange = { newLabel = it },
                        label = { Text("Account Label (e.g. Main Studio, Games Account 2)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_label_input"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newEmail,
                        onValueChange = { newEmail = it },
                        label = { Text("Google Email (e.g. name@gmail.com)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_email_input"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newGithubRepo,
                        onValueChange = { newGithubRepo = it },
                        label = { Text("Optional GitHub Repo (owner/repo)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_github_input"),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            viewModel.addConnectedAccount(newLabel, newEmail, newGithubRepo) {
                                newLabel = ""
                                newEmail = ""
                                newGithubRepo = ""
                            }
                        },
                        enabled = !isBusy && newLabel.isNotBlank() && newEmail.contains("@"),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("add_connected_account_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Connected Account")
                    }
                }
            }

            if (accounts.isEmpty()) {
                item {
                    HudEmptyStatePanel(
                        icon = Icons.Filled.AccountCircle,
                        title = "No Studio Accounts Connected",
                        message = "Add your first Google AI Studio account above to group Cloud Run games and sync GitHub APK releases automatically.",
                    )
                }
            } else {
                items(accounts, key = { it.id }) { acc ->
                    val accent = if (acc.hasGitHub()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    ConsoleSurfaceCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_card_${acc.id}"),
                        accentColor = accent,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = accent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = acc.label.trim().take(2).uppercase().ifBlank { "MV" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = acc.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = acc.googleEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            ConsoleStatusPill(
                                text = acc.status.uppercase(),
                                color = accent,
                            )
                        }

                        if (acc.hasGitHub() || acc.webhookSecretPrefix.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (acc.hasGitHub()) {
                                    ConsoleStatusPill(
                                        text = "GitHub: ${acc.githubRepo}",
                                        color = MaterialTheme.colorScheme.secondary,
                                        showDot = false,
                                    )
                                }
                                if (acc.webhookSecretPrefix.isNotBlank()) {
                                    ConsoleStatusPill(
                                        text = "Webhook: ${acc.webhookSecretPrefix}…",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        showDot = false,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (acc.hasGitHub()) {
                                Button(
                                    onClick = { viewModel.syncLatestGitHubReleaseForAccount(acc) },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sync_github_${acc.id}"),
                                ) {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sync GitHub APK")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    linkGithubTarget = acc
                                    linkGithubDraft = acc.githubRepo
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (acc.hasGitHub()) "Edit GitHub" else "Link GitHub")
                            }
                            OutlinedButton(
                                onClick = {
                                    renameTarget = acc
                                    renameDraft = acc.label
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("rename_account_${acc.id}"),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Rename")
                            }
                            OutlinedButton(
                                onClick = { removeTarget = acc },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("remove_account_${acc.id}"),
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddConnectedAccountDialog(
    onDismiss: () -> Unit,
    onAdd: (label: String, email: String, githubRepo: String) -> Unit,
) {
    var label by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var githubRepo by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Google AI Studio Account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. Main account)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Google Email") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = { githubRepo = it },
                    label = { Text("Optional GitHub Repo (owner/repo)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(label, email, githubRepo) },
                enabled = label.isNotBlank() && email.contains("@"),
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) { Text("Cancel") }
        },
    )
}
