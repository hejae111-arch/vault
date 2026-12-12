package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.components.HudBadge
import com.example.ui.components.HudFrameCard
import com.example.ui.components.HudOfflinePanel
import com.example.ui.components.LegalAndConsentDialog
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.SUPPORTED_LANGUAGES
import com.example.util.TextSizePreset
import com.example.util.ThemeMode
import com.example.util.VaultStrings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileAndSettingsScreen(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    listState: LazyListState,
    onOpenStudio: () -> Unit,
    onOpenAdmin: () -> Unit,
    onReplayTour: () -> Unit,
) {
    val userState by viewModel.userProfile.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val languageCode by viewModel.languageCode.collectAsStateWithLifecycle()
    val textScale by viewModel.textScale.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val profile = (userState as? UiState.Success)?.data
    val currentTextPreset = TextSizePreset.fromScale(textScale)

    var showLegalDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showProblemDialog by remember { mutableStateOf(false) }
    var problemDescription by remember { mutableStateOf("") }

    if (showLegalDialog) {
        LegalAndConsentDialog(
            isFirstLaunchGate = false,
            onAccept = { showLegalDialog = false },
            onDismiss = { showLegalDialog = false },
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text(strings.helpTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("• Playing Web Games: Tap Play on any Cloud Run web game to launch the full-screen HUD viewer.", style = MaterialTheme.typography.bodySmall)
                    Text("• Installing APKs: Enable 'Install unknown apps' for Mike Vault when prompted. All APKs verify SHA-256 checksums automatically.", style = MaterialTheme.typography.bodySmall)
                    Text("• Updates & Rollbacks: Check My Apps -> Updates for newer approved builds or roll back from any app page.", style = MaterialTheme.typography.bodySmall)
                    Text("• Publishing Apps: Open Developer Studio below to connect GitHub, generate hashed API tokens, or submit a build for Admin approval.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = { showHelpDialog = false }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Text("Done")
                }
            },
        )
    }

    if (showProblemDialog) {
        AlertDialog(
            onDismissRequest = { showProblemDialog = false },
            title = { Text(strings.reportProblemTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Describe what went wrong so the Mike Vault admin can inspect it:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = problemDescription,
                        onValueChange = { problemDescription = it },
                        label = { Text("Problem details") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("store_problem_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.submitStoreProblem(problemDescription)
                        problemDescription = ""
                        showProblemDialog = false
                    },
                    enabled = problemDescription.isNotBlank(),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("submit_store_problem_button"),
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showProblemDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!isOnline) {
            item {
                HudOfflinePanel(
                    title = strings.offlineTitle,
                    message = strings.offlineMessage,
                    retryLabel = strings.retryAction,
                    onRetry = { viewModel.retrySync() },
                )
            }
        }

        item {
            HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = profile?.displayName ?: "Mike Vault Owner",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = profile?.email?.takeIf { it.isNotBlank() } ?: "Local Device Mode (Sign-in disabled)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudBadge(text = "ROLE: ${profile?.role ?: "admin"}")
                    if (profile?.isBanned == true) {
                        HudBadge(text = "SUSPENDED", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenStudio,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp).testTag("open_developer_studio_button"),
                ) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.studioAction)
                }
                if (profile?.isAdmin() == true) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onOpenAdmin,
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp).testTag("open_admin_console_button"),
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.adminPanelTitle)
                    }
                }
            }
        }

        item {
            HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                Text("DISPLAY THEME", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.name) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.FormatSize, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.textSizeTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextSizePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = currentTextPreset == preset,
                            onClick = { viewModel.setTextScale(preset.scale) },
                            label = { Text(preset.label) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("text_size_${preset.name.lowercase()}"),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.languageTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SUPPORTED_LANGUAGES.forEach { opt ->
                        FilterChip(
                            selected = languageCode == opt.code,
                            onClick = { viewModel.setLanguageCode(opt.code) },
                            label = { Text(opt.nativeLabel) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("lang_${opt.code}"),
                        )
                    }
                }
            }
        }

        item {
            HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                Text("AI & NOTIFICATIONS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    label = "AI Recommendations ('Recommended for you')",
                    checked = profile?.aiRecommendationsEnabled ?: true,
                    onCheckedChange = { viewModel.updateUserPreferences(mapOf("aiRecommendationsEnabled" to it)) },
                )
                ToggleSettingRow(
                    label = "Notify: New Apps Approved",
                    checked = profile?.notifyNewApps ?: true,
                    onCheckedChange = { viewModel.updateUserPreferences(mapOf("notifyNewApps" to it)) },
                )
                ToggleSettingRow(
                    label = "Notify: Installed App Updates",
                    checked = profile?.notifyAppUpdates ?: true,
                    onCheckedChange = { viewModel.updateUserPreferences(mapOf("notifyAppUpdates" to it)) },
                )
                ToggleSettingRow(
                    label = "Notify: Wishlist App Updates",
                    checked = profile?.notifyWishlistUpdates ?: true,
                    onCheckedChange = { viewModel.updateUserPreferences(mapOf("notifyWishlistUpdates" to it)) },
                )
            }
        }

        item {
            HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                Text("COMFORT & HELP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onReplayTour,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp).testTag("replay_tour_button"),
                ) {
                    Icon(Icons.Filled.PlayCircleOutline, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.replayTourAction)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { showHelpDialog = true },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().height(48.dp).testTag("open_help_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.helpTitle, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showProblemDialog = true },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().height(48.dp).testTag("open_report_problem_button"),
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.reportProblemTitle, maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showLegalDialog = true },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp).testTag("open_legal_settings_button"),
                ) {
                    Icon(Icons.Filled.Gavel, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.legalTitle)
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
