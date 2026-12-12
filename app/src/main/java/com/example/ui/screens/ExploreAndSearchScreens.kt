package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AiRecommendationItem
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.AppCatalogCard
import com.example.ui.components.HorizontalStoreAppCard
import com.example.ui.components.HudBadge
import com.example.ui.components.HudEmptyStatePanel
import com.example.ui.components.HudErrorPanel
import com.example.ui.components.HudFrameCard
import com.example.ui.components.HudLoadingPanel
import com.example.ui.components.HudOfflinePanel
import com.example.ui.viewmodel.SearchFilters
import com.example.ui.viewmodel.SearchSortOption
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.ApkInspectorAndInstaller
import com.example.util.VaultStrings

enum class HomeSectionType {
    TRENDING,
    NEW_RELEASES,
    UPDATED,
    RECOMMENDED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    listState: LazyListState,
    onOpenApp: (String) -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenVoiceSearch: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenSeeAll: (HomeSectionType) -> Unit,
) {
    val context = LocalContext.current
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val recsState by viewModel.recommendations.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val filters by viewModel.searchFilters.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()

    var showFilterSheet by remember { mutableStateOf(false) }
    var permissionPromptApp by remember { mutableStateOf<StoreApp?>(null) }

    val aiRecEnabled = (userProfileState as? UiState.Success)?.data?.aiRecommendationsEnabled ?: true

    LaunchedEffect(appsState, aiRecEnabled) {
        if (aiRecEnabled && appsState is UiState.Success && recsState is UiState.Success && (recsState as UiState.Success).data.isEmpty()) {
            val catalog = (appsState as UiState.Success).data
            if (catalog.isNotEmpty()) {
                viewModel.refreshAiRecommendations()
            }
        }
    }

    val allApproved = (appsState as? UiState.Success)?.data.orEmpty()
    val availableCategories = remember(allApproved) {
        allApproved.mapNotNull { it.category.trim().takeIf { c -> c.isNotBlank() } }.distinct().sorted()
    }

    if (showFilterSheet) {
        FilterBottomSheet(
            catalog = allApproved,
            filters = filters,
            strings = strings,
            onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
            onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
            onDismiss = { showFilterSheet = false },
        )
    }

    permissionPromptApp?.let { targetApp ->
        InstallUnknownAppsPromptDialog(
            appName = targetApp.name,
            onOpenSettings = {
                permissionPromptApp = null
                ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
            },
            onDismiss = { permissionPromptApp = null },
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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

        // Hero HUD Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenSearch),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_vault_hero_banner),
                    contentDescription = "Mike Vault Command Deck",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                                )
                            )
                        )
                        .padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.CenterStart),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HudBadge(text = "AI STUDIO ECOSYSTEM // VERIFIED")
                        Text(
                            text = strings.storeTitle,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Native APKs & Cloud Run web games with SHA-256 & Gemini safety.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            }
        }

        // Quick Action Bar (Search, Send Game, Voice, QR, Filter)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .testTag("quick_search_button"),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.searchTab, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onOpenStudio,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .testTag("home_send_game_button"),
                ) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Game", maxLines = 1)
                }
                if (allApproved.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("home_filters_button"),
                    ) {
                        Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.filtersAction, maxLines = 1)
                    }
                }
                IconButton(
                    onClick = onOpenVoiceSearch,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .testTag("voice_search_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Voice search",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = onOpenQrScanner,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .testTag("qr_scan_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = "Scan QR code",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Dynamic Category Chips (hidden when zero apps exist, only shows categories with >= 1 app)
        if (availableCategories.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filters.category == "All",
                        onClick = { viewModel.updateSearchFilters { it.copy(category = "All") } },
                        label = { Text("All") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    availableCategories.forEach { cat ->
                        FilterChip(
                            selected = filters.category.equals(cat, ignoreCase = true),
                            onClick = { viewModel.updateSearchFilters { it.copy(category = cat) } },
                            label = { Text(cat) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }
        }

        // Active Removable Filter Chips + Clear All
        if (filters.hasActiveChipFilters()) {
            item {
                ActiveFilterChipsRow(
                    filters = filters,
                    strings = strings,
                    onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
                    onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
                )
            }
        }

        when (val state = appsState) {
            is UiState.Loading -> {
                item { HudLoadingPanel("SYNCING VAULT CATALOG...") }
            }
            is UiState.Error -> {
                item { HudErrorPanel(state.message, onRetry = { viewModel.retrySync() }) }
            }
            is UiState.Success -> {
                if (allApproved.isEmpty()) {
                    item {
                        HudEmptyStatePanel(
                            icon = Icons.Filled.RocketLaunch,
                            title = strings.emptyStoreTitle,
                            message = strings.emptyStoreMessage,
                            actionLabel = strings.studioAction,
                            onAction = onOpenStudio,
                            modifier = Modifier.testTag("empty_store_panel"),
                        )
                    }
                } else {
                    val filtered = viewModel.filterApprovedApps(allApproved, filters.copy(query = ""))
                    if (filtered.isEmpty()) {
                        item {
                            HudEmptyStatePanel(
                                icon = Icons.Filled.FilterList,
                                title = strings.emptySearchTitle,
                                message = strings.emptySearchMessage,
                                actionLabel = strings.clearAllAction,
                                onAction = { viewModel.clearAllFilters(keepQuery = true) },
                            )
                        }
                    } else {
                        val trending = filtered.sortedByDescending { it.recentDownloadCount }
                        if (trending.isNotEmpty()) {
                            item {
                                SectionRowHeader(
                                    title = strings.trendingHeader,
                                    seeAllLabel = strings.seeAllAction,
                                    onSeeAll = { onOpenSeeAll(HomeSectionType.TRENDING) },
                                )
                            }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(trending.take(10), key = { "trend_${it.id}" }) { app ->
                                        HorizontalStoreAppCard(
                                            app = app,
                                            strings = strings,
                                            installedInfo = viewModel.getInstalledStateForApp(app),
                                            onCardClick = { onOpenApp(app.id) },
                                            onPrimaryAction = {
                                                viewModel.performCardPrimaryAction(
                                                    app = app,
                                                    onOpenWebViewer = onOpenWebViewer,
                                                    onNeedsInstallPermission = { permissionPromptApp = it },
                                                )
                                            },
                                            downloadState = downloadStates[app.id],
                                            isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                            onDownloadClick = { viewModel.startGameDownload(app) },
                                        )
                                    }
                                }
                            }
                        }

                        val newest = filtered.sortedByDescending { it.createdAt?.seconds ?: 0L }
                        if (newest.isNotEmpty()) {
                            item {
                                SectionRowHeader(
                                    title = strings.newReleasesHeader,
                                    seeAllLabel = strings.seeAllAction,
                                    onSeeAll = { onOpenSeeAll(HomeSectionType.NEW_RELEASES) },
                                )
                            }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(newest.take(10), key = { "new_${it.id}" }) { app ->
                                        HorizontalStoreAppCard(
                                            app = app,
                                            strings = strings,
                                            installedInfo = viewModel.getInstalledStateForApp(app),
                                            onCardClick = { onOpenApp(app.id) },
                                            onPrimaryAction = {
                                                viewModel.performCardPrimaryAction(
                                                    app = app,
                                                    onOpenWebViewer = onOpenWebViewer,
                                                    onNeedsInstallPermission = { permissionPromptApp = it },
                                                )
                                            },
                                            downloadState = downloadStates[app.id],
                                            isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                            onDownloadClick = { viewModel.startGameDownload(app) },
                                        )
                                    }
                                }
                            }
                        }

                        val updated = filtered.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                        if (updated.isNotEmpty()) {
                            item {
                                SectionRowHeader(
                                    title = strings.updatedHeader,
                                    seeAllLabel = strings.seeAllAction,
                                    onSeeAll = { onOpenSeeAll(HomeSectionType.UPDATED) },
                                )
                            }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(updated.take(10), key = { "upd_${it.id}" }) { app ->
                                        HorizontalStoreAppCard(
                                            app = app,
                                            strings = strings,
                                            installedInfo = viewModel.getInstalledStateForApp(app),
                                            onCardClick = { onOpenApp(app.id) },
                                            onPrimaryAction = {
                                                viewModel.performCardPrimaryAction(
                                                    app = app,
                                                    onOpenWebViewer = onOpenWebViewer,
                                                    onNeedsInstallPermission = { permissionPromptApp = it },
                                                )
                                            },
                                            downloadState = downloadStates[app.id],
                                            isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                            onDownloadClick = { viewModel.startGameDownload(app) },
                                        )
                                    }
                                }
                            }
                        }

                        if (aiRecEnabled) {
                            when (val recState = recsState) {
                                is UiState.Loading -> {
                                    item { HudLoadingPanel("GEMINI ANALYZING PREFERENCES...", cardCount = 1) }
                                }
                                is UiState.Success -> {
                                    val byId = filtered.associateBy { it.id }
                                    val recApps = recState.data.mapNotNull { rec ->
                                        byId[rec.appId]?.let { it to rec }
                                    }
                                    if (recApps.isNotEmpty()) {
                                        item {
                                            SectionRowHeader(
                                                title = strings.recommendedHeader,
                                                seeAllLabel = strings.seeAllAction,
                                                onSeeAll = { onOpenSeeAll(HomeSectionType.RECOMMENDED) },
                                                leadingIcon = Icons.Filled.AutoAwesome,
                                            )
                                        }
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                items(recApps, key = { "rec_${it.first.id}" }) { (app, _) ->
                                                    HorizontalStoreAppCard(
                                                        app = app,
                                                        strings = strings,
                                                        installedInfo = viewModel.getInstalledStateForApp(app),
                                                        onCardClick = { onOpenApp(app.id) },
                                                        onPrimaryAction = {
                                                            viewModel.performCardPrimaryAction(
                                                                app = app,
                                                                onOpenWebViewer = onOpenWebViewer,
                                                                onNeedsInstallPermission = { permissionPromptApp = it },
                                                            )
                                                        },
                                                        downloadState = downloadStates[app.id],
                                                        isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                                        onDownloadClick = { viewModel.startGameDownload(app) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                is UiState.Error -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    listState: LazyListState,
    onOpenApp: (String) -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
) {
    val context = LocalContext.current
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val filters by viewModel.searchFilters.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()

    var showFilterSheet by remember { mutableStateOf(false) }
    var permissionPromptApp by remember { mutableStateOf<StoreApp?>(null) }

    val gamesOnly = remember(appsState) {
        (appsState as? UiState.Success)?.data.orEmpty().filter { it.isGame }
    }
    val gameCategories = remember(gamesOnly) {
        gamesOnly.mapNotNull { it.category.trim().takeIf { c -> c.isNotBlank() } }.distinct().sorted()
    }

    if (showFilterSheet) {
        FilterBottomSheet(
            catalog = gamesOnly,
            filters = filters,
            strings = strings,
            onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
            onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
            onDismiss = { showFilterSheet = false },
        )
    }

    permissionPromptApp?.let { targetApp ->
        InstallUnknownAppsPromptDialog(
            appName = targetApp.name,
            onOpenSettings = {
                permissionPromptApp = null
                ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
            },
            onDismiss = { permissionPromptApp = null },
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

        if (gamesOnly.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (gameCategories.isNotEmpty()) {
                            FilterChip(
                                selected = filters.category == "All",
                                onClick = { viewModel.updateSearchFilters { it.copy(category = "All") } },
                                label = { Text("All") },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                            gameCategories.forEach { cat ->
                                FilterChip(
                                    selected = filters.category.equals(cat, ignoreCase = true),
                                    onClick = { viewModel.updateSearchFilters { it.copy(category = cat) } },
                                    label = { Text(cat) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.minimumInteractiveComponentSize().height(48.dp).testTag("games_filters_button"),
                    ) {
                        Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.filtersAction)
                    }
                }
            }
        }

        if (filters.hasActiveChipFilters() && gamesOnly.isNotEmpty()) {
            item {
                ActiveFilterChipsRow(
                    filters = filters,
                    strings = strings,
                    onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
                    onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
                )
            }
        }

        when (val state = appsState) {
            is UiState.Loading -> {
                item { HudLoadingPanel("LOADING GAMES...") }
            }
            is UiState.Error -> {
                item { HudErrorPanel(state.message, onRetry = { viewModel.retrySync() }) }
            }
            is UiState.Success -> {
                if (gamesOnly.isEmpty()) {
                    item {
                        HudEmptyStatePanel(
                            icon = Icons.Filled.SportsEsports,
                            title = strings.emptyGamesTitle,
                            message = strings.emptyGamesMessage,
                            modifier = Modifier.testTag("empty_games_panel"),
                        )
                    }
                } else {
                    val filteredGames = viewModel.filterApprovedApps(gamesOnly, filters.copy(query = ""))
                    if (filteredGames.isEmpty()) {
                        item {
                            HudEmptyStatePanel(
                                icon = Icons.Filled.FilterList,
                                title = strings.emptySearchTitle,
                                message = strings.emptySearchMessage,
                                actionLabel = strings.clearAllAction,
                                onAction = { viewModel.clearAllFilters(keepQuery = true) },
                            )
                        }
                    } else {
                        items(filteredGames, key = { it.id }) { app ->
                            AppCatalogCard(
                                app = app,
                                strings = strings,
                                installedInfo = viewModel.getInstalledStateForApp(app),
                                onClick = { onOpenApp(app.id) },
                                onPrimaryAction = {
                                    viewModel.performCardPrimaryAction(
                                        app = app,
                                        onOpenWebViewer = onOpenWebViewer,
                                        onNeedsInstallPermission = { permissionPromptApp = it },
                                    )
                                },
                                downloadState = downloadStates[app.id],
                                isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                onDownloadClick = { viewModel.startGameDownload(app) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeeAllSectionScreen(
    sectionType: HomeSectionType,
    viewModel: VaultViewModel,
    strings: VaultStrings,
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
) {
    val context = LocalContext.current
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val recsState by viewModel.recommendations.collectAsStateWithLifecycle()
    val filters by viewModel.searchFilters.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()
    var permissionPromptApp by remember { mutableStateOf<StoreApp?>(null) }

    val sectionTitle = when (sectionType) {
        HomeSectionType.TRENDING -> strings.trendingHeader
        HomeSectionType.NEW_RELEASES -> strings.newReleasesHeader
        HomeSectionType.UPDATED -> strings.updatedHeader
        HomeSectionType.RECOMMENDED -> strings.recommendedHeader
    }

    permissionPromptApp?.let { targetApp ->
        InstallUnknownAppsPromptDialog(
            appName = targetApp.name,
            onOpenSettings = {
                permissionPromptApp = null
                ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
            },
            onDismiss = { permissionPromptApp = null },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = { Text(sectionTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        }
    ) { padding ->
        when (val state = appsState) {
            is UiState.Loading -> Box(modifier = Modifier.padding(padding).padding(16.dp)) {
                HudLoadingPanel()
            }
            is UiState.Error -> Box(modifier = Modifier.padding(padding).padding(16.dp)) {
                HudErrorPanel(state.message, onRetry = { viewModel.retrySync() })
            }
            is UiState.Success -> {
                val filtered = viewModel.filterApprovedApps(state.data, filters.copy(query = ""))
                val list = when (sectionType) {
                    HomeSectionType.TRENDING -> filtered.sortedByDescending { it.recentDownloadCount }
                    HomeSectionType.NEW_RELEASES -> filtered.sortedByDescending { it.createdAt?.seconds ?: 0L }
                    HomeSectionType.UPDATED -> filtered.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    HomeSectionType.RECOMMENDED -> {
                        val recs = (recsState as? UiState.Success)?.data.orEmpty().map { it.appId }.toSet()
                        filtered.filter { it.id in recs }
                    }
                }
                if (list.isEmpty()) {
                    Box(modifier = Modifier.padding(padding).padding(16.dp)) {
                        HudEmptyStatePanel(
                            icon = Icons.Filled.SportsEsports,
                            title = strings.emptyStoreTitle,
                            message = strings.emptyStoreMessage,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(list, key = { it.id }) { app ->
                            AppCatalogCard(
                                app = app,
                                strings = strings,
                                installedInfo = viewModel.getInstalledStateForApp(app),
                                onClick = { onOpenApp(app.id) },
                                onPrimaryAction = {
                                    viewModel.performCardPrimaryAction(
                                        app = app,
                                        onOpenWebViewer = onOpenWebViewer,
                                        onNeedsInstallPermission = { permissionPromptApp = it },
                                    )
                                },
                                downloadState = downloadStates[app.id],
                                isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                onDownloadClick = { viewModel.startGameDownload(app) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    listState: LazyListState,
    onOpenApp: (String) -> Unit,
    onOpenWebViewer: (StoreApp) -> Unit,
    onOpenVoiceSearch: () -> Unit,
    onOpenQrScanner: () -> Unit,
) {
    val context = LocalContext.current
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val filters by viewModel.searchFilters.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()

    var showFilterSheet by remember { mutableStateOf(false) }
    var permissionPromptApp by remember { mutableStateOf<StoreApp?>(null) }

    val catalog = (appsState as? UiState.Success)?.data.orEmpty()

    if (showFilterSheet) {
        FilterBottomSheet(
            catalog = catalog,
            filters = filters,
            strings = strings,
            onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
            onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
            onDismiss = { showFilterSheet = false },
        )
    }

    permissionPromptApp?.let { targetApp ->
        InstallUnknownAppsPromptDialog(
            appName = targetApp.name,
            onOpenSettings = {
                permissionPromptApp = null
                ApkInspectorAndInstaller.openInstallUnknownAppsSettings(context)
            },
            onDismiss = { permissionPromptApp = null },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!isOnline) {
            HudOfflinePanel(
                title = strings.offlineTitle,
                message = strings.offlineMessage,
                retryLabel = strings.retryAction,
                onRetry = { viewModel.retrySync() },
            )
        }

        OutlinedTextField(
            value = filters.query,
            onValueChange = { q -> viewModel.updateSearchFilters { it.copy(query = q) } },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_input"),
            placeholder = { Text(strings.searchPlaceholder) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                Row {
                    if (filters.query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.updateSearchFilters { it.copy(query = "") } },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                    IconButton(
                        onClick = onOpenVoiceSearch,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.Mic, contentDescription = "Voice search", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = onOpenQrScanner,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = "QR scan", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (filters.query.isNotBlank()) {
                        viewModel.recordSearchQuery(filters.query)
                    }
                }
            ),
            shape = RoundedCornerShape(14.dp),
        )

        // Sort Selector & Filters Button (shown when catalog has items or filters active)
        if (catalog.isNotEmpty() || filters.hasActiveChipFilters()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showFilterSheet = true },
                    modifier = Modifier.minimumInteractiveComponentSize().height(48.dp).testTag("search_filters_button"),
                ) {
                    Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.filtersAction)
                }
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                listOf(
                    SearchSortOption.MOST_DOWNLOADED to strings.sortMostDownloaded,
                    SearchSortOption.NEWEST to strings.sortNewest,
                    SearchSortOption.HIGHEST_RATED to strings.sortHighestRated,
                ).forEach { (option, label) ->
                    FilterChip(
                        selected = filters.sortBy == option,
                        onClick = { viewModel.updateSearchFilters { it.copy(sortBy = option) } },
                        label = { Text(label) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }
        }

        if (filters.hasActiveChipFilters()) {
            ActiveFilterChipsRow(
                filters = filters,
                strings = strings,
                onUpdateFilters = { transform -> viewModel.updateSearchFilters(transform) },
                onClearAll = { viewModel.clearAllFilters(keepQuery = true) },
            )
        }

        // Recent Searches when query is empty
        if (filters.query.isBlank() && recentSearches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.recentSearchesHeader, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(
                        onClick = { viewModel.clearRecentSearches() },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_recent_searches_button"),
                    ) {
                        Text(strings.clearAction)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    recentSearches.forEach { term ->
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.updateSearchFilters { it.copy(query = term) } },
                            label = { Text(term) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }
        }

        when (val state = appsState) {
            is UiState.Loading -> HudLoadingPanel("SCANNING INDEX...")
            is UiState.Error -> HudErrorPanel(state.message, onRetry = { viewModel.retrySync() })
            is UiState.Success -> {
                if (state.data.isEmpty()) {
                    HudEmptyStatePanel(
                        icon = Icons.Filled.Search,
                        title = strings.emptyStoreTitle,
                        message = strings.emptyStoreMessage,
                    )
                } else {
                    val results = viewModel.filterApprovedApps(state.data, filters)

                    // Live Suggestions as you type
                    if (filters.query.isNotBlank() && results.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            results.take(5).forEach { suggestion ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        viewModel.recordSearchQuery(suggestion.name)
                                        onOpenApp(suggestion.id)
                                    },
                                    label = { Text(suggestion.name) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                            }
                        }
                    }

                    if (results.isEmpty()) {
                        HudEmptyStatePanel(
                            icon = Icons.Filled.Search,
                            title = strings.emptySearchTitle,
                            message = strings.emptySearchMessage,
                            actionLabel = if (filters.hasActiveChipFilters() || filters.query.isNotBlank()) strings.clearAllAction else null,
                            onAction = if (filters.hasActiveChipFilters() || filters.query.isNotBlank()) {
                                { viewModel.clearAllFilters(keepQuery = false) }
                            } else null,
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            items(results, key = { it.id }) { app ->
                                AppCatalogCard(
                                    app = app,
                                    strings = strings,
                                    installedInfo = viewModel.getInstalledStateForApp(app),
                                    onClick = {
                                        if (filters.query.isNotBlank()) {
                                            viewModel.recordSearchQuery(filters.query)
                                        }
                                        onOpenApp(app.id)
                                    },
                                    onPrimaryAction = {
                                        viewModel.performCardPrimaryAction(
                                            app = app,
                                            onOpenWebViewer = onOpenWebViewer,
                                            onNeedsInstallPermission = { permissionPromptApp = it },
                                        )
                                    },
                                    downloadState = downloadStates[app.id],
                                    isOfflineDownloaded = offlineWebDownloads.containsKey(app.id),
                                    onDownloadClick = { viewModel.startGameDownload(app) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionRowHeader(
    title: String,
    seeAllLabel: String,
    onSeeAll: () -> Unit,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        TextButton(
            onClick = onSeeAll,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("see_all_${title.lowercase().replace(" ", "_")}"),
        ) {
            Text(seeAllLabel)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ActiveFilterChipsRow(
    filters: SearchFilters,
    strings: VaultStrings,
    onUpdateFilters: ((SearchFilters) -> SearchFilters) -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (filters.category != "All") {
            RemovableFilterChip(filters.category) { onUpdateFilters { it.copy(category = "All") } }
        }
        if (filters.appType != "All") {
            val label = when (filters.appType) {
                "web" -> "Web"
                "apk" -> "Android APK"
                "games" -> "Games"
                else -> filters.appType
            }
            RemovableFilterChip(label) { onUpdateFilters { it.copy(appType = "All") } }
        }
        if (filters.playerMode != "All") {
            RemovableFilterChip("Mode: ${filters.playerMode}") { onUpdateFilters { it.copy(playerMode = "All") } }
        }
        if (filters.control != "All") {
            RemovableFilterChip("Control: ${filters.control}") { onUpdateFilters { it.copy(control = "All") } }
        }
        if (filters.ageRating != "All") {
            RemovableFilterChip("Age: ${filters.ageRating}") { onUpdateFilters { it.copy(ageRating = "All") } }
        }
        if (filters.usesAiFilter != "All") {
            val label = if (filters.usesAiFilter == "ai_only") "Uses AI" else "No AI"
            RemovableFilterChip(label) { onUpdateFilters { it.copy(usesAiFilter = "All") } }
        }
        if (filters.internetFilter != "All") {
            val label = if (filters.internetFilter == "offline_ready") "Offline Ready" else "Needs Internet"
            RemovableFilterChip(label) { onUpdateFilters { it.copy(internetFilter = "All") } }
        }
        TextButton(
            onClick = onClearAll,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_all_filters_button"),
        ) {
            Text(strings.clearAllAction)
        }
    }
}

@Composable
private fun RemovableFilterChip(label: String, onRemove: () -> Unit) {
    FilterChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remove $label", modifier = Modifier.size(16.dp)) },
        modifier = Modifier.minimumInteractiveComponentSize(),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterBottomSheet(
    catalog: List<StoreApp>,
    filters: SearchFilters,
    strings: VaultStrings,
    onUpdateFilters: ((SearchFilters) -> SearchFilters) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(strings.filtersAction, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                if (filters.hasActiveChipFilters()) {
                    TextButton(onClick = onClearAll, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Text(strings.clearAllAction)
                    }
                }
            }

            // Platform (Web or Android)
            val hasWeb = catalog.any { it.isWebApp() }
            val hasApk = catalog.any { !it.isWebApp() }
            if (hasWeb || hasApk || filters.appType != "All") {
                Text("PLATFORM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.appType == "All",
                        onClick = { onUpdateFilters { it.copy(appType = "All") } },
                        label = { Text("All") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    if (hasWeb || filters.appType == "web") {
                        FilterChip(
                            selected = filters.appType == "web",
                            onClick = { onUpdateFilters { it.copy(appType = "web") } },
                            label = { Text("Web") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    if (hasApk || filters.appType == "apk") {
                        FilterChip(
                            selected = filters.appType == "apk",
                            onClick = { onUpdateFilters { it.copy(appType = "apk") } },
                            label = { Text("Android APK") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            // Player Mode
            val modes = listOf("single", "multiplayer").filter { m -> catalog.any { it.playerMode.equals(m, true) } || filters.playerMode == m }
            if (modes.isNotEmpty()) {
                Text("PLAYER MODE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.playerMode == "All",
                        onClick = { onUpdateFilters { it.copy(playerMode = "All") } },
                        label = { Text("Any") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    modes.forEach { mode ->
                        FilterChip(
                            selected = filters.playerMode == mode,
                            onClick = { onUpdateFilters { it.copy(playerMode = mode) } },
                            label = { Text(mode.replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            // Controls
            val controls = listOf("touch", "keyboard", "gamepad").filter { c ->
                catalog.any { app -> app.controls.any { it.equals(c, true) } } || filters.control == c
            }
            if (controls.isNotEmpty()) {
                Text("CONTROLS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.control == "All",
                        onClick = { onUpdateFilters { it.copy(control = "All") } },
                        label = { Text("Any") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    controls.forEach { ctrl ->
                        FilterChip(
                            selected = filters.control == ctrl,
                            onClick = { onUpdateFilters { it.copy(control = ctrl) } },
                            label = { Text(ctrl.replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            // Age Rating
            val ages = listOf("Everyone", "Teen", "17+").filter { a ->
                catalog.any { it.ageRating.equals(a, true) } || filters.ageRating == a
            }
            if (ages.isNotEmpty()) {
                Text("AGE RATING", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.ageRating == "All",
                        onClick = { onUpdateFilters { it.copy(ageRating = "All") } },
                        label = { Text("All Ages") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    ages.forEach { age ->
                        FilterChip(
                            selected = filters.ageRating == age,
                            onClick = { onUpdateFilters { it.copy(ageRating = age) } },
                            label = { Text(age) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            // Internet & AI
            val hasOffline = catalog.any { !it.needsInternet }
            val hasOnline = catalog.any { it.needsInternet }
            if (hasOffline || hasOnline || filters.internetFilter != "All") {
                Text("INTERNET", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.internetFilter == "All",
                        onClick = { onUpdateFilters { it.copy(internetFilter = "All") } },
                        label = { Text("Any") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    if (hasOffline || filters.internetFilter == "offline_ready") {
                        FilterChip(
                            selected = filters.internetFilter == "offline_ready",
                            onClick = { onUpdateFilters { it.copy(internetFilter = "offline_ready") } },
                            label = { Text("Offline ready") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    if (hasOnline || filters.internetFilter == "online_required") {
                        FilterChip(
                            selected = filters.internetFilter == "online_required",
                            onClick = { onUpdateFilters { it.copy(internetFilter = "online_required") } },
                            label = { Text("Needs internet") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            val hasAi = catalog.any { it.usesAi }
            val hasNoAi = catalog.any { !it.usesAi }
            if (hasAi || hasNoAi || filters.usesAiFilter != "All") {
                Text("AI FEATURES", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filters.usesAiFilter == "All",
                        onClick = { onUpdateFilters { it.copy(usesAiFilter = "All") } },
                        label = { Text("Any") },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                    if (hasAi || filters.usesAiFilter == "ai_only") {
                        FilterChip(
                            selected = filters.usesAiFilter == "ai_only",
                            onClick = { onUpdateFilters { it.copy(usesAiFilter = "ai_only") } },
                            label = { Text("Uses AI") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    if (hasNoAi || filters.usesAiFilter == "no_ai") {
                        FilterChip(
                            selected = filters.usesAiFilter == "no_ai",
                            onClick = { onUpdateFilters { it.copy(usesAiFilter = "no_ai") } },
                            label = { Text("No AI") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().height(48.dp),
            ) {
                Text("Done")
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun InstallUnknownAppsPromptDialog(
    appName: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ALLOW INSTALL UNKNOWN APPS") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("To install $appName, enable 'Allow from this source' for Mike Vault in Android Settings.")
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Cancel")
            }
        }
    )
}
