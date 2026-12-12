package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppStatus
import com.example.data.model.StoreApp
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DetectedSourceType
import com.example.util.InspectedAiStudioZip
import com.example.util.LaptopBridgeState
import com.example.util.ParsedApkMetadata

enum class UploadChannel {
    THIS_PHONE,
    FROM_LAPTOP,
}

sealed interface UploadPickedFile {
    data class ZipBundle(val zip: InspectedAiStudioZip) : UploadPickedFile
    data class ApkPackage(val fileName: String, val meta: ParsedApkMetadata) : UploadPickedFile
    data class TextCode(val fileName: String, val code: String, val isReactTsx: Boolean) : UploadPickedFile
}

@Composable
fun UploadChannelSwitcher(
    selected: UploadChannel,
    onSelect: (UploadChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ChannelPill(
                label = "On This Phone",
                icon = Icons.Filled.PhoneAndroid,
                selected = selected == UploadChannel.THIS_PHONE,
                onClick = { onSelect(UploadChannel.THIS_PHONE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("upload_channel_phone"),
            )
            ChannelPill(
                label = "From Laptop",
                icon = Icons.Filled.LaptopMac,
                selected = selected == UploadChannel.FROM_LAPTOP,
                onClick = { onSelect(UploadChannel.FROM_LAPTOP) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("upload_channel_laptop"),
            )
        }
    }
}

@Composable
private fun ChannelPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0f)
        },
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        } else {
            null
        },
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(44.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GameOrAppToggle(
    isGame: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TypeChip(
            label = "Game",
            icon = Icons.Filled.SportsEsports,
            selected = isGame,
            onClick = { onChange(true) },
            modifier = Modifier
                .weight(1f)
                .testTag("upload_type_game"),
        )
        TypeChip(
            label = "App",
            icon = Icons.Filled.Apps,
            selected = !isGame,
            onClick = { onChange(false) },
            modifier = Modifier
                .weight(1f)
                .testTag("upload_type_app"),
        )
    }
}

@Composable
private fun TypeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        },
        border = BorderStroke(1.dp, accent.copy(alpha = if (selected) 0.7f else 0.35f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(44.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedSourcePickerCard(
    pickedFile: UploadPickedFile?,
    linkText: String,
    clipboardHint: String?,
    detectedLinkType: DetectedSourceType,
    showCodeBox: Boolean,
    codeText: String,
    isBusy: Boolean,
    isGame: Boolean,
    onPickAnyFile: () -> Unit,
    onClearFile: () -> Unit,
    onLinkChange: (String) -> Unit,
    onPasteLink: () -> Unit,
    onAutoFillLink: () -> Unit,
    onScanQr: () -> Unit,
    onToggleCodeBox: () -> Unit,
    onPasteCode: () -> Unit,
    onCodeChange: (String) -> Unit,
) {
    val noun = if (isGame) "game" else "app"
    val accent = when {
        pickedFile != null || linkText.isNotBlank() -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(visible = !clipboardHint.isNullOrBlank() && linkText.isBlank() && pickedFile == null) {
            val hint = clipboardHint.orEmpty()
            Surface(
                onClick = onPasteLink,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("clipboard_link_suggestion"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use copied link", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text(
                            text = hint.removePrefix("https://").removePrefix("www."),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ConsoleStatusPill(text = "FILL", color = MaterialTheme.colorScheme.secondary, showDot = false)
                }
            }
        }

        // Single Hero File Drop Zone (.apk, .zip, .html, .tsx)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = accent.copy(alpha = 0.08f),
            border = BorderStroke(1.3.dp, accent.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(enabled = !isBusy, onClick = onPickAnyFile)
                .testTag("pick_any_upload_file_button"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.12f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.25f),
                            )
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (pickedFile) {
                                is UploadPickedFile.ApkPackage -> Icons.Filled.Android
                                is UploadPickedFile.ZipBundle -> Icons.Filled.FolderZip
                                is UploadPickedFile.TextCode -> Icons.Filled.Code
                                null -> Icons.Filled.CloudUpload
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when (pickedFile) {
                                is UploadPickedFile.ZipBundle -> pickedFile.zip.fileName
                                is UploadPickedFile.ApkPackage -> pickedFile.fileName.ifBlank { pickedFile.meta.packageName }
                                is UploadPickedFile.TextCode -> pickedFile.fileName.ifBlank { "Code ready" }
                                null -> "Tap to Pick a File"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (pickedFile) {
                                is UploadPickedFile.ZipBundle ->
                                    "${pickedFile.zip.fileCount} files · ${ApkInspectorAndInstaller.formatBytes(pickedFile.zip.totalBytes)} · AI Studio ZIP"
                                is UploadPickedFile.ApkPackage ->
                                    "v${pickedFile.meta.versionName} · ${ApkInspectorAndInstaller.formatBytes(pickedFile.meta.sizeBytes)} · Android APK"
                                is UploadPickedFile.TextCode -> {
                                    val kind = if (pickedFile.isReactTsx) "React / TSX" else "HTML bundle"
                                    "${ApkInspectorAndInstaller.formatBytes(pickedFile.code.toByteArray().size.toLong())} · $kind"
                                }
                                null -> "Supports .apk, AI Studio .zip, .html, or .tsx"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pickedFile != null) {
                        IconButton(
                            onClick = onClearFile,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove picked file")
                        }
                    } else {
                        ConsoleStatusPill(text = "BROWSE", color = accent, showDot = false)
                    }
                }
            }
        }

        // Clean Link Input + Paste + Scan QR
        OutlinedTextField(
            value = linkText,
            onValueChange = onLinkChange,
            label = { Text("Or paste a $noun link") },
            placeholder = { Text("AI Studio URL, web link, GitHub, or .apk URL") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (linkText.isNotBlank()) {
                        IconButton(
                            onClick = { onLinkChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear link")
                        }
                    }
                    IconButton(
                        onClick = onScanQr,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scan_link_qr_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = "Scan QR code",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TextButton(
                        onClick = onPasteLink,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("paste_game_link_button"),
                    ) {
                        Text("Paste")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("send_game_link_input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onToggleCodeBox,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_paste_html_button"),
            ) {
                Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showCodeBox) "Hide code box" else "Or paste HTML / TSX code")
            }

            if (linkText.isNotBlank()) {
                OutlinedButton(
                    onClick = onAutoFillLink,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("autofill_preview_button"),
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (detectedLinkType == DetectedSourceType.DIRECT_APK_URL) "Inspect APK" else "Auto-Fill",
                    )
                }
            }
        }

        AnimatedVisibility(visible = showCodeBox) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onPasteCode,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("paste_html_code_button"),
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Paste from Clipboard")
                    }
                }
                OutlinedTextField(
                    value = codeText,
                    onValueChange = onCodeChange,
                    label = { Text("Paste HTML or React App.tsx code") },
                    placeholder = { Text("<!DOCTYPE html>... or export default function App() { ... }") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_html_code_input"),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LaptopTransferPanel(
    bridgeState: LaptopBridgeState,
    onStartReceiver: () -> Unit,
    onStopReceiver: () -> Unit,
    onRefreshAddresses: () -> Unit,
    onCopyConnectInfo: (String) -> Unit,
    onShareConnectInfo: (String) -> Unit,
    onScanLaptopQr: () -> Unit,
    onOpenReceivedApp: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.LaptopMac, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Laptop Browser", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("This Phone", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
        }

        if (!bridgeState.isRunning) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Send files or links straight from your laptop over Wi-Fi or Hotspot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onStartReceiver,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .height(50.dp)
                            .testTag("start_laptop_receiver_button"),
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Wi-Fi Receiver")
                    }
                }
            }
        } else {
            val copyMessage = buildString {
                if (bridgeState.primaryUrl.isNotBlank()) {
                    append(bridgeState.primaryUrl)
                    if (bridgeState.pinCode.isNotBlank()) append("/?pin=${bridgeState.pinCode}")
                } else {
                    append("Mike Vault PIN: ${bridgeState.pinCode}")
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f),
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.48f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ConsoleStatusPill(
                            text = "RECEIVER ON · PIN ${bridgeState.pinCode}",
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.testTag("laptop_pin_badge"),
                        )
                        TextButton(
                            onClick = onStopReceiver,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("stop_laptop_receiver_button"),
                        ) {
                            Text("Stop")
                        }
                    }

                    Text(
                        text = bridgeState.primaryUrl.ifBlank { "Connect phone & laptop to same Wi-Fi or Hotspot…" },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "PIN: ${bridgeState.pinCode}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onCopyConnectInfo(copyMessage) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("copy_laptop_link_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy")
                        }
                        Button(
                            onClick = { onShareConnectInfo("Open on your laptop to send to Mike Vault:\n$copyMessage") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("share_laptop_link_button"),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Link")
                        }
                        IconButton(
                            onClick = onRefreshAddresses,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_laptop_ip_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh IP addresses")
                        }
                    }
                }
            }
        }

        if (!bridgeState.errorMessage.isNullOrBlank()) {
            ConsoleInfoCallout(
                icon = Icons.Filled.WarningAmber,
                text = bridgeState.errorMessage,
                accentColor = MaterialTheme.colorScheme.tertiary,
            )
        }

        OutlinedButton(
            onClick = onScanLaptopQr,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .height(48.dp)
                .testTag("scan_laptop_qr_button"),
        ) {
            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Scan QR Code from Laptop Screen")
        }

        if (bridgeState.recentTransfers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Received on Phone (${bridgeState.recentTransfers.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                bridgeState.recentTransfers.forEach { item ->
                    Surface(
                        onClick = { onOpenReceivedApp(item.appId) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ConsoleStatusPill(
                                text = if (item.isLive) "LIVE" else "DRAFT",
                                color = if (item.isLive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                showDot = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UploadSuccessCard(
    app: StoreApp,
    onPlayOrInstall: () -> Unit,
    onOpenDetails: () -> Unit,
    onViewMyApps: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLive = app.status == AppStatus.APPROVED
    val accent = if (isLive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

    ConsoleSurfaceCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("upload_success_banner"),
        accentColor = accent,
        highlightTop = true,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconThumbnail(app = app, sizeDp = 52)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ConsoleStatusPill(
                    text = if (isLive) "LIVE IN STORE" else "SAVED AS DRAFT",
                    color = accent,
                )
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss upload confirmation")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onPlayOrInstall,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("upload_success_play_button"),
            ) {
                Icon(
                    imageVector = if (app.isWebApp()) Icons.Filled.PlayArrow else Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (app.isWebApp()) "Play Now" else "Install")
            }
            OutlinedButton(
                onClick = onOpenDetails,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Page")
            }
            OutlinedButton(
                onClick = onViewMyApps,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("upload_success_my_apps_button"),
            ) {
                Icon(Icons.Filled.Apps, contentDescription = "My Apps", modifier = Modifier.size(16.dp))
            }
        }
    }
}
