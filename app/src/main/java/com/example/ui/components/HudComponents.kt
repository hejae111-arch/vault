package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AppType
import com.example.data.model.InstalledStoreAppInfo
import com.example.data.model.StoreApp
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DownloadState
import com.example.util.ImageEncodingHelper
import com.example.util.VaultStrings
import java.util.Locale

@Composable
fun HudFrameCard(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            surfaceColor.copy(alpha = 0.92f),
            MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, accentColor.copy(alpha = 0.35f), shape)
            .drawBehind {
                val bracket = 12.dp.toPx()
                val stroke = 2.dp.toPx()
                val c = accentColor.copy(alpha = 0.85f)
                drawLine(c, Offset(0f, 0f), Offset(bracket, 0f), stroke)
                drawLine(c, Offset(0f, 0f), Offset(0f, bracket), stroke)
                drawLine(c, Offset(size.width - bracket, 0f), Offset(size.width, 0f), stroke)
                drawLine(c, Offset(size.width, 0f), Offset(size.width, bracket), stroke)
                drawLine(c, Offset(0f, size.height), Offset(bracket, size.height), stroke)
                drawLine(c, Offset(0f, size.height - bracket), Offset(0f, size.height), stroke)
                drawLine(c, Offset(size.width - bracket, size.height), Offset(size.width, size.height), stroke)
                drawLine(c, Offset(size.width, size.height - bracket), Offset(size.width, size.height), stroke)
            }
            .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod }
            .padding(14.dp)
    ) {
        Column(content = content)
    }
}

@Composable
fun HudBadge(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VaultStoredImage(
    model: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val decodedBitmap = remember(model) {
        if (model.startsWith("data:image/", ignoreCase = true)) {
            ImageEncodingHelper.decodeDataUrlBitmap(model)
        } else {
            null
        }
    }
    if (decodedBitmap != null) {
        Image(
            bitmap = decodedBitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
    }
}

@Composable
fun AppIconThumbnail(
    app: StoreApp,
    sizeDp: Int = 56,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (app.iconUrl.isNotBlank()) {
            VaultStoredImage(
                model = app.iconUrl,
                contentDescription = "${app.name} icon",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Image(
                painter = painterResource(
                    id = if (app.isGame) R.drawable.img_web_game_banner else R.drawable.img_jarvis_ai_core
                ),
                contentDescription = "${app.name} icon",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
            )
            Icon(
                imageVector = when {
                    app.isGame -> Icons.Filled.SportsEsports
                    app.isWebApp() -> Icons.Filled.Language
                    else -> Icons.Filled.Android
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size((sizeDp * 0.5f).dp),
            )
        }
    }
}

fun appTypeDisplayLabel(app: StoreApp, strings: VaultStrings?): String {
    return when (app.appType) {
        AppType.WEB_GAME_URL -> strings?.webGameLabel ?: "Web game"
        AppType.ANDROID_GAME_APK -> strings?.androidGameLabel ?: "Android game"
        AppType.WEB_URL -> strings?.webAppLabel ?: "Web app"
        else -> strings?.androidAppLabel ?: "Android app"
    }
}

fun primaryActionLabelAndIcon(
    app: StoreApp,
    installedInfo: InstalledStoreAppInfo?,
    strings: VaultStrings?,
): Pair<String, ImageVector> {
    return when {
        app.isWebApp() -> (strings?.playAction ?: "Play") to Icons.Filled.PlayArrow
        installedInfo != null && installedInfo.hasUpdate -> (strings?.updateAction ?: "Update") to Icons.Filled.SystemUpdate
        installedInfo != null -> (strings?.openAction ?: "Open") to Icons.AutoMirrored.Filled.OpenInNew
        else -> (strings?.installAction ?: "Install") to Icons.Filled.Download
    }
}

@Composable
fun AppCatalogCard(
    app: StoreApp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    strings: VaultStrings? = null,
    installedInfo: InstalledStoreAppInfo? = null,
    onPrimaryAction: (() -> Unit)? = null,
    reasonBadge: String? = null,
    downloadState: DownloadState? = null,
    isOfflineDownloaded: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
) {
    val typeLabel = appTypeDisplayLabel(app, strings)
    val (actionLabel, actionIcon) = primaryActionLabelAndIcon(app, installedInfo, strings)

    HudFrameCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_card_${app.id}"),
        onClick = onClick,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconThumbnail(app = app, sizeDp = 58)
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (app.usesAi) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Uses AI",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = app.developerName.ifBlank { app.category },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HudBadge(
                        text = typeLabel,
                        color = if (app.isWebApp()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    )
                    if (isOfflineDownloaded && app.isWebApp()) {
                        HudBadge(text = "OFFLINE", color = MaterialTheme.colorScheme.tertiary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (app.ratingCount > 0) String.format(Locale.US, "%.1f", app.averageRating) else "New",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = if (app.isWebApp() && app.sizeBytes <= 0L) "Web" else ApkInspectorAndInstaller.formatBytes(app.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (!reasonBadge.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = reasonBadge,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (app.isWebApp() && onDownloadClick != null) {
                IconButton(
                    onClick = onDownloadClick,
                    enabled = downloadState !is DownloadState.Downloading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("card_download_${app.id}"),
                ) {
                    Icon(
                        imageVector = if (isOfflineDownloaded) Icons.Filled.OfflinePin else Icons.Filled.Download,
                        contentDescription = if (isOfflineDownloaded) "Downloaded offline" else "Download game",
                        tint = if (isOfflineDownloaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (onPrimaryAction != null) {
                Button(
                    onClick = onPrimaryAction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .testTag("card_action_${app.id}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (installedInfo?.hasUpdate == true) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    ),
                ) {
                    Icon(actionIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(actionLabel, maxLines = 1)
                }
            }
        }
        CardDownloadProgressStrip(downloadState = downloadState)
    }
}

@Composable
fun HorizontalStoreAppCard(
    app: StoreApp,
    strings: VaultStrings,
    installedInfo: InstalledStoreAppInfo?,
    onCardClick: () -> Unit,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    downloadState: DownloadState? = null,
    isOfflineDownloaded: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
) {
    val typeLabel = appTypeDisplayLabel(app, strings)
    val (actionLabel, actionIcon) = primaryActionLabelAndIcon(app, installedInfo, strings)

    HudFrameCard(
        modifier = modifier
            .width(236.dp)
            .testTag("row_app_card_${app.id}"),
        onClick = onCardClick,
        accentColor = if (app.isGame) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppIconThumbnail(app = app, sizeDp = 50)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isOfflineDownloaded && app.isWebApp()) "$typeLabel • Offline" else typeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (app.isWebApp()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = if (app.ratingCount > 0) String.format(Locale.US, "%.1f", app.averageRating) else "New",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                text = if (app.isWebApp() && app.sizeBytes <= 0L) "Web" else ApkInspectorAndInstaller.formatBytes(app.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CardDownloadProgressStrip(downloadState = downloadState)
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = onPrimaryAction,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("row_action_${app.id}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (installedInfo?.hasUpdate == true) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                ),
            ) {
                Icon(actionIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel, maxLines = 1)
            }
            if (app.isWebApp() && onDownloadClick != null) {
                OutlinedButton(
                    onClick = onDownloadClick,
                    enabled = downloadState !is DownloadState.Downloading,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("row_download_${app.id}"),
                ) {
                    Icon(
                        imageVector = if (isOfflineDownloaded) Icons.Filled.OfflinePin else Icons.Filled.Download,
                        contentDescription = if (isOfflineDownloaded) "Downloaded offline" else "Download game",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CardDownloadProgressStrip(downloadState: DownloadState?) {
    when (downloadState) {
        is DownloadState.Downloading -> {
            val pct = if (downloadState.totalBytes > 0) {
                (downloadState.downloadedBytes.toFloat() / downloadState.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
            Text(
                text = "Downloading ${(pct * 100).toInt()}% • ${ApkInspectorAndInstaller.formatBytes(downloadState.downloadedBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        is DownloadState.VerifyingHash, is DownloadState.Installing -> {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = if (downloadState is DownloadState.VerifyingHash) "Verifying SHA-256..." else "Launching installer...",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        else -> Unit
    }
}

@Composable
fun HudBannerBar(
    message: String?,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(visible = !message.isNullOrBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss notification",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun HudLoadingPanel(
    @Suppress("UNUSED_PARAMETER") label: String = "SYNCING TELEMETRY...",
    cardCount: Int = 3,
) {
    val pulse by rememberInfiniteTransition(label = "skeleton_pulse").animateFloat(
        initialValue = 0.28f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "skeleton_alpha",
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(cardCount.coerceIn(1, 5)) {
            HudFrameCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = pulse * 0.45f)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.65f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = pulse * 0.35f)),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.45f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = pulse * 0.35f)),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(76.dp)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = pulse * 0.4f)),
                    )
                }
            }
        }
    }
}

@Composable
fun HudEmptyStatePanel(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    HudFrameCard(
        modifier = modifier.fillMaxWidth(),
        accentColor = MaterialTheme.colorScheme.primary,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.minimumInteractiveComponentSize().height(48.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun HudOfflinePanel(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HudFrameCard(
        accentColor = MaterialTheme.colorScheme.tertiary,
        modifier = modifier.fillMaxWidth().testTag("offline_panel"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.minimumInteractiveComponentSize().height(48.dp).testTag("offline_retry_button"),
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(retryLabel)
        }
    }
}

@Composable
fun HudErrorPanel(message: String, onRetry: (() -> Unit)? = null) {
    HudFrameCard(
        accentColor = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "SYSTEM ALERT",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.minimumInteractiveComponentSize().height(48.dp).testTag("error_retry_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry")
            }
        }
    }
}

@Composable
fun FirstLaunchTourOverlay(
    strings: VaultStrings,
    onFinish: () -> Unit,
) {
    var page by remember { mutableIntStateOf(0) }

    val pages = listOf(
        Triple(Icons.Filled.Explore, strings.tourTitle1, strings.tourBody1),
        Triple(Icons.Filled.SportsEsports, strings.tourTitle2, strings.tourBody2),
        Triple(Icons.Filled.Update, strings.tourTitle3, strings.tourBody3),
    )
    val (icon, title, body) = pages[page]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
            .systemBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        HudFrameCard(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            accentColor = MaterialTheme.colorScheme.primary,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HudBadge(text = "TOUR ${page + 1} / 3")
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("tour_skip_button"),
                ) {
                    Text(strings.skipAction)
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { index ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (index == page) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == page) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            ),
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (page > 0) {
                    OutlinedButton(
                        onClick = { page-- },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().height(48.dp),
                    ) {
                        Text("Back")
                    }
                }
                Button(
                    onClick = {
                        if (page < 2) page++ else onFinish()
                    },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().height(48.dp).testTag("tour_next_button"),
                ) {
                    Text(if (page < 2) strings.nextAction else strings.getStartedAction)
                }
            }
        }
    }
}

@Composable
fun LegalAndConsentDialog(
    isFirstLaunchGate: Boolean,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isFirstLaunchGate) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "MIKE VAULT // PRIVACY, TERMS & SIDELOADING",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "1. Outside Play Store Sideloading Notice",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Mike Vault distributes Android APKs and Cloud Run web apps built in Google AI Studio. Installing Android APKs outside Google Play requires your explicit Android permission ('Install unknown apps'). Every APK downloaded through Mike Vault is checked against its SHA-256 cryptographic hash before installation—tampered files are automatically blocked and deleted.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "2. Privacy Policy",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "We store your Google Sign-In profile ID, display name, wishlist, download history, reviews, and notification preferences in Firebase Firestore. Developer API tokens are stored strictly as SHA-256 hashes. Camera and microphone permissions are only requested when you launch QR Scan or Voice Search.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "3. Terms of Use & Content Rules",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Malware, credential harvesting, impersonation, copyright infringement, and unverified HTTP links are prohibited. Every app or version stays hidden until scanned by Gemini AI safety review and approved by an administrator.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("accept_legal_button"),
            ) {
                Text(if (isFirstLaunchGate) "Accept & Continue" else "Close")
            }
        },
        dismissButton = if (!isFirstLaunchGate) {
            {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("Dismiss")
                }
            }
        } else null,
    )
}
