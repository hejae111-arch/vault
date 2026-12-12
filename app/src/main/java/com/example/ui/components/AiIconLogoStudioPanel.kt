package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.AiArtworkStyle
import com.example.data.ai.AiAssetKind
import com.example.ui.viewmodel.AiIconStudioState
import com.example.ui.viewmodel.VaultViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiIconLogoStudioPanel(
    viewModel: VaultViewModel,
    gameName: String,
    category: String,
    isGame: Boolean,
    gameDescription: String,
    onApplyIcon: (String) -> Unit,
    onAddScreenshot: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val studioState by viewModel.aiIconStudioState.collectAsStateWithLifecycle()
    val artBrief by viewModel.aiArtBrief.collectAsStateWithLifecycle()
    val generatedAssets by viewModel.generatedAiAssets.collectAsStateWithLifecycle()
    val selectedStyle by viewModel.aiArtworkStyle.collectAsStateWithLifecycle()

    var extraVisualNote by remember { mutableStateOf("") }
    var lastFailedAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val isLoading = studioState is AiIconStudioState.Loading
    val hasInputContext = gameDescription.isNotBlank() || gameName.isNotBlank() || extraVisualNote.isNotBlank()

    fun triggerPickAndCreateIcon() {
        val action = {
            viewModel.pickAndGenerateAiIcon(
                name = gameName,
                category = category,
                isGame = isGame,
                description = gameDescription,
                extraNote = extraVisualNote,
                style = selectedStyle,
                onIconApplied = onApplyIcon,
            )
        }
        lastFailedAction = action
        action()
    }

    fun triggerAsset(kind: AiAssetKind) {
        val matchingConcept = artBrief?.concepts?.firstOrNull { it.kind == kind }
        val action = {
            viewModel.generateSpecificAiAsset(
                kind = kind,
                name = gameName,
                category = category,
                description = gameDescription,
                style = selectedStyle,
                concept = matchingConcept,
                extraNote = extraVisualNote,
                onApplied = { dataUrl ->
                    if (kind == AiAssetKind.STORE_BANNER) {
                        onAddScreenshot(dataUrl)
                    } else {
                        onApplyIcon(dataUrl)
                    }
                },
            )
        }
        lastFailedAction = action
        action()
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(30.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "AI Brand Director",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Generates tailored icons, logos & banners",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ConsoleStatusPill(
                    text = if (gameDescription.isNotBlank()) "CONTEXT READY" else "ADD DESCRIPTION",
                    color = if (gameDescription.isNotBlank()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AiArtworkStyle.entries.forEach { style ->
                    val isSelected = selectedStyle == style
                    FilterChip(
                        selected = isSelected,
                        onClick = { viewModel.setAiArtworkStyle(style) },
                        label = { Text(style.label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ai_style_${style.name.lowercase()}"),
                    )
                }
            }

            OutlinedTextField(
                value = extraVisualNote,
                onValueChange = { extraVisualNote = it },
                label = { Text("Art direction note (optional)") },
                placeholder = { Text("e.g. glowing cyan crest, minimal geometric emblem") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_art_extra_note_input"),
            )

            Button(
                onClick = { triggerPickAndCreateIcon() },
                enabled = !isLoading && hasInputContext,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("ai_pick_create_icon_button"),
            ) {
                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isLoading) "Creating AI Artwork..." else "AI Pick & Create Icon")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { triggerAsset(AiAssetKind.GAME_LOGO) },
                    enabled = !isLoading && hasInputContext,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("ai_create_logo_button"),
                ) {
                    Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create Logo", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { triggerAsset(AiAssetKind.STORE_BANNER) },
                    enabled = !isLoading && hasInputContext,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("ai_create_banner_button"),
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create Banner", maxLines = 1)
                }
            }

            when (val state = studioState) {
                is AiIconStudioState.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
                is AiIconStudioState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_art_error_panel"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Artwork Generation Error",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { lastFailedAction?.invoke() ?: triggerPickAndCreateIcon() },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry")
                                }
                                TextButton(
                                    onClick = { viewModel.clearAiIconStudioError() },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
                else -> Unit
            }

            artBrief?.let { brief ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Selected Direction: ${brief.recommendedStyleLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        if (brief.rationale.isNotBlank()) {
                            Text(
                                text = brief.rationale,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(brief.concepts, key = { it.id }) { concept ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.width(214.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        ConsoleStatusPill(
                                            text = concept.kind.label.uppercase(),
                                            color = MaterialTheme.colorScheme.primary,
                                            showDot = false,
                                        )
                                        Text(
                                            text = concept.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = concept.artDirection,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (concept.colorPaletteHint.isNotBlank()) {
                                            Text(
                                                text = concept.colorPaletteHint,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        OutlinedButton(
                                            onClick = {
                                                val action = {
                                                    viewModel.generateSpecificAiAsset(
                                                        kind = concept.kind,
                                                        name = gameName,
                                                        category = category,
                                                        description = gameDescription,
                                                        style = selectedStyle,
                                                        concept = concept,
                                                        extraNote = extraVisualNote,
                                                        onApplied = { dataUrl ->
                                                            if (concept.kind == AiAssetKind.STORE_BANNER) {
                                                                onAddScreenshot(dataUrl)
                                                            } else {
                                                                onApplyIcon(dataUrl)
                                                            }
                                                        },
                                                    )
                                                }
                                                lastFailedAction = action
                                                action()
                                            },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Generate")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (generatedAssets.isNotEmpty()) {
                Text(
                    text = "GENERATED ASSETS (${generatedAssets.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(generatedAssets, key = { it.id }) { asset ->
                        val previewWidth = if (asset.kind == AiAssetKind.STORE_BANNER) 184.dp else 142.dp
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.width(previewWidth),
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(98.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                                ) {
                                    Image(
                                        bitmap = asset.bitmap.asImageBitmap(),
                                        contentDescription = asset.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Text(
                                    text = asset.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    TextButton(
                                        onClick = { viewModel.applyAiAssetAsTarget(asset, asIcon = true, onEncoded = onApplyIcon) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("use_ai_asset_icon_${asset.id}"),
                                    ) {
                                        Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Icon", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = { viewModel.applyAiAssetAsTarget(asset, asIcon = false, onEncoded = onAddScreenshot) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("use_ai_asset_shot_${asset.id}"),
                                    ) {
                                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Shot", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = {
                                            val action = {
                                                viewModel.generateSpecificAiAsset(
                                                    kind = asset.kind,
                                                    name = gameName,
                                                    category = category,
                                                    description = gameDescription,
                                                    style = selectedStyle,
                                                    extraNote = extraVisualNote,
                                                    remixBase = asset,
                                                    onApplied = { dataUrl ->
                                                        if (asset.kind == AiAssetKind.STORE_BANNER) {
                                                            onAddScreenshot(dataUrl)
                                                        } else {
                                                            onApplyIcon(dataUrl)
                                                        }
                                                    },
                                                )
                                            }
                                            lastFailedAction = action
                                            action()
                                        },
                                        enabled = !isLoading,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("remix_ai_asset_${asset.id}"),
                                    ) {
                                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Remix", style = MaterialTheme.typography.labelSmall)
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
