package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.LocalVaultRepository
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.firebase.configureAppCheck
import com.example.ui.components.FirstLaunchTourOverlay
import com.example.ui.components.HudBannerBar
import com.example.ui.components.LegalAndConsentDialog
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.DeveloperStudioScreen
import com.example.ui.screens.GamesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HomeSectionType
import com.example.ui.screens.MyAppsScreen
import com.example.ui.screens.ProfileAndSettingsScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SeeAllSectionScreen
import com.example.ui.screens.VoiceSearchOverlayScreen
import com.example.ui.screens.WebGameViewerScreen
import com.example.ui.theme.MikeVaultTheme
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DetectedSourceType
import com.example.util.DownloadState
import com.example.util.PreferencesManager
import com.example.util.StudioImporter
import com.example.util.ThemeMode
import com.example.util.VaultLocalizer
import com.example.util.VaultStrings

private enum class MainTab { HOME, GAMES, SEARCH, MY_APPS, PROFILE }

private sealed interface OverlayRoute {
    data class AppDetail(val appId: String) : OverlayRoute
    data class WebViewer(val app: StoreApp) : OverlayRoute
    data class SeeAll(val sectionType: HomeSectionType) : OverlayRoute
    data object DeveloperStudio : OverlayRoute
    data object AdminConsole : OverlayRoute
    data object QrScanner : OverlayRoute
    data object VoiceSearch : OverlayRoute
}

private data class IncomingSharePayload(
    val sharedText: String?,
    val imageUris: List<Uri>,
)

class MainActivity : ComponentActivity() {
    private var deepLinkAppId by mutableStateOf<String?>(null)
    private var incomingSharePayload by mutableStateOf<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory App Check configuration with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        deepLinkAppId = extractDeepLinkAppId(intent)
        incomingSharePayload = extractIncomingSharePayload(intent)

        val prefsManager = PreferencesManager(applicationContext)

        setContent {
            val themeMode by prefsManager.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)
            val languageCode by prefsManager.languageCode.collectAsStateWithLifecycle(initialValue = "auto")
            val textScale by prefsManager.textScale.collectAsStateWithLifecycle(initialValue = 1.0f)
            val systemDark = isSystemInDarkTheme()
            val useDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }
            val strings = remember(languageCode) { VaultLocalizer.stringsFor(languageCode) }

            MikeVaultTheme(darkTheme = useDark, textScale = textScale) {
                VaultRootNavigation(
                    strings = strings,
                    initialDeepLinkAppId = deepLinkAppId,
                    onConsumeDeepLink = { deepLinkAppId = null },
                    incomingSharePayload = incomingSharePayload,
                    onConsumeSharePayload = { incomingSharePayload = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractDeepLinkAppId(intent)?.let { deepLinkAppId = it }
        extractIncomingSharePayload(intent)?.let { incomingSharePayload = it }
    }

    private fun extractDeepLinkAppId(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        if (uri.scheme == "mikevault" && uri.host == "app") {
            return uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun extractIncomingSharePayload(intent: Intent?): IncomingSharePayload? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val singleUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val uris = listOfNotNull(singleUri)
                if (text.isNullOrBlank() && uris.isEmpty()) null else IncomingSharePayload(text, uris)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val list = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                if (text.isNullOrBlank() && list.isEmpty()) null else IncomingSharePayload(text, list)
            }
            else -> null
        }
    }
}

@Composable
private fun VaultRootNavigation(
    strings: VaultStrings,
    initialDeepLinkAppId: String?,
    onConsumeDeepLink: () -> Unit,
    incomingSharePayload: IncomingSharePayload?,
    onConsumeSharePayload: () -> Unit,
) {
    val localOwnerId = LocalVaultRepository.LOCAL_OWNER_UID
    val viewModel: VaultViewModel = viewModel(
        key = localOwnerId,
        factory = VaultViewModel.factory(localOwnerId),
    )
    VaultStoreShell(
        viewModel = viewModel,
        strings = strings,
        initialDeepLinkAppId = initialDeepLinkAppId,
        onConsumeDeepLink = onConsumeDeepLink,
        incomingSharePayload = incomingSharePayload,
        onConsumeSharePayload = onConsumeSharePayload,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultStoreShell(
    viewModel: VaultViewModel,
    strings: VaultStrings,
    initialDeepLinkAppId: String?,
    onConsumeDeepLink: () -> Unit,
    incomingSharePayload: IncomingSharePayload?,
    onConsumeSharePayload: () -> Unit,
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    val tabBackStack = remember { mutableStateListOf<MainTab>() }
    val overlayStack = remember { mutableStateListOf<OverlayRoute>() }

    LaunchedEffect(initialDeepLinkAppId) {
        if (initialDeepLinkAppId != null) {
            overlayStack.add(OverlayRoute.AppDetail(initialDeepLinkAppId))
            onConsumeDeepLink()
        }
    }

    LaunchedEffect(incomingSharePayload) {
        if (incomingSharePayload != null) {
            viewModel.consumeIncomingShare(incomingSharePayload.sharedText, incomingSharePayload.imageUris)
            if (overlayStack.lastOrNull() !is OverlayRoute.DeveloperStudio) {
                overlayStack.add(OverlayRoute.DeveloperStudio)
            }
            onConsumeSharePayload()
        }
    }

    LaunchedEffect(viewModel) {
        ApkInspectorAndInstaller.installResults.collect { event ->
            viewModel.onPackageInstallerResult(
                appId = event.appId,
                status = event.status,
                message = event.message,
            )
        }
    }

    var showExitDialog by remember { mutableStateOf(false) }
    var replayingTour by remember { mutableStateOf(false) }

    // Preserved LazyListStates across tabs
    val homeListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val gamesListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val searchListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val myAppsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val profileListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val localConsent by viewModel.localConsentAccepted.collectAsStateWithLifecycle()
    val tourCompleted by viewModel.tourCompleted.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val appsState by viewModel.approvedApps.collectAsStateWithLifecycle()
    val offlineWebDownloads by viewModel.offlineWebDownloads.collectAsStateWithLifecycle()
    val installRefreshTick by viewModel.installRefreshTick.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data

    val catalog = (appsState as? UiState.Success)?.data.orEmpty()
    val updateCount = remember(catalog, offlineWebDownloads, installRefreshTick) {
        viewModel.computeInstalledStoreApps(catalog).count { it.hasUpdate }
    }

    fun navigateToTab(target: MainTab) {
        if (target == activeTab) return
        if (target == MainTab.HOME) {
            tabBackStack.clear()
        } else {
            tabBackStack.remove(activeTab)
            tabBackStack.add(activeTab)
        }
        activeTab = target
    }

    fun pushOverlay(route: OverlayRoute) {
        overlayStack.add(route)
    }

    fun popOverlay() {
        if (overlayStack.isNotEmpty()) {
            overlayStack.removeAt(overlayStack.lastIndex)
        }
    }

    // Legal consent gate
    if (!localConsent && profile != null && !profile.consentAccepted) {
        LegalAndConsentDialog(
            isFirstLaunchGate = true,
            onAccept = { viewModel.acceptLegalConsent() },
            onDismiss = { },
        )
    }

    // 3-screen First-Launch Tour (shown once after consent, or when replayed from Profile)
    if ((localConsent || profile?.consentAccepted == true) && (!tourCompleted || replayingTour)) {
        BackHandler {
            replayingTour = false
            viewModel.setTourCompleted(true)
        }
        FirstLaunchTourOverlay(
            strings = strings,
            onFinish = {
                replayingTour = false
                viewModel.setTourCompleted(true)
            },
        )
        return
    }

    // Active overlay rendering with back-stack navigation
    val topOverlay = overlayStack.lastOrNull()
    if (topOverlay != null) {
        when (topOverlay) {
            is OverlayRoute.WebViewer -> {
                // WebGameViewerScreen handles its own BackHandler ("Leave the game?")
                WebGameViewerScreen(
                    app = topOverlay.app,
                    strings = strings,
                    isOfflineDownloaded = offlineWebDownloads.containsKey(topOverlay.app.id),
                    downloadState = downloadStates[topOverlay.app.id] ?: DownloadState.Idle,
                    onDownloadClick = { viewModel.startWebGameDownload(topOverlay.app) },
                    onClose = { popOverlay() },
                )
            }
            is OverlayRoute.AppDetail -> {
                BackHandler { popOverlay() }
                Column(modifier = Modifier.fillMaxSize()) {
                    HudBannerBar(message = statusBanner, onDismiss = { viewModel.clearBanner() })
                    AppDetailScreen(
                        appId = topOverlay.appId,
                        viewModel = viewModel,
                        strings = strings,
                        onBack = { popOverlay() },
                        onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                    )
                }
            }
            is OverlayRoute.SeeAll -> {
                BackHandler { popOverlay() }
                Column(modifier = Modifier.fillMaxSize()) {
                    HudBannerBar(message = statusBanner, onDismiss = { viewModel.clearBanner() })
                    SeeAllSectionScreen(
                        sectionType = topOverlay.sectionType,
                        viewModel = viewModel,
                        strings = strings,
                        onBack = { popOverlay() },
                        onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                        onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                    )
                }
            }
            is OverlayRoute.DeveloperStudio -> {
                BackHandler { popOverlay() }
                Column(modifier = Modifier.fillMaxSize()) {
                    HudBannerBar(message = statusBanner, onDismiss = { viewModel.clearBanner() })
                    DeveloperStudioScreen(
                        viewModel = viewModel,
                        onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                        onBack = { popOverlay() },
                        onTestApp = { pendingApp ->
                            viewModel.testPendingApp(
                                app = pendingApp,
                                onOpenWebViewer = { webApp -> pushOverlay(OverlayRoute.WebViewer(webApp)) },
                                onNeedsInstallPermission = { pushOverlay(OverlayRoute.AppDetail(pendingApp.id)) },
                            )
                        },
                        onScanQrCode = { pushOverlay(OverlayRoute.QrScanner) },
                    )
                }
            }
            is OverlayRoute.AdminConsole -> {
                BackHandler { popOverlay() }
                Column(modifier = Modifier.fillMaxSize()) {
                    HudBannerBar(message = statusBanner, onDismiss = { viewModel.clearBanner() })
                    AdminPanelScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() },
                        onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                        onTestApp = { pendingApp ->
                            viewModel.testPendingApp(
                                app = pendingApp,
                                onOpenWebViewer = { webApp -> pushOverlay(OverlayRoute.WebViewer(webApp)) },
                                onNeedsInstallPermission = { pushOverlay(OverlayRoute.AppDetail(pendingApp.id)) },
                            )
                        },
                    )
                }
            }
            is OverlayRoute.QrScanner -> {
                BackHandler { popOverlay() }
                QrScannerScreen(
                    strings = strings,
                    onQrDetected = { raw ->
                        val trimmed = raw.trim()
                        popOverlay()
                        val normalizedLink = StudioImporter.extractNormalizedLink(trimmed)
                        val detectedLink = StudioImporter.detectLinkType(normalizedLink)
                        when {
                            trimmed.startsWith("mikevault://app/", ignoreCase = true) -> {
                                val appId = trimmed.removePrefix("mikevault://app/").trim()
                                if (appId.isNotBlank()) pushOverlay(OverlayRoute.AppDetail(appId))
                            }
                            !trimmed.contains("://") && !trimmed.contains("/") && trimmed.isNotBlank() && detectedLink == DetectedSourceType.UNKNOWN -> {
                                pushOverlay(OverlayRoute.AppDetail(trimmed))
                            }
                            detectedLink != DetectedSourceType.UNKNOWN -> {
                                viewModel.consumeIncomingShare(normalizedLink, emptyList())
                                viewModel.importListingFromLink(normalizedLink)
                                if (overlayStack.lastOrNull() != OverlayRoute.DeveloperStudio) {
                                    pushOverlay(OverlayRoute.DeveloperStudio)
                                }
                                viewModel.showMessage("Scanned link from laptop — ready to import!")
                            }
                            else -> {
                                viewModel.showMessage("Scanned QR: $trimmed")
                            }
                        }
                    },
                    onClose = { popOverlay() },
                )
            }
            is OverlayRoute.VoiceSearch -> {
                BackHandler { popOverlay() }
                VoiceSearchOverlayScreen(
                    viewModel = viewModel,
                    strings = strings,
                    onOpenApp = { id ->
                        popOverlay()
                        pushOverlay(OverlayRoute.AppDetail(id))
                    },
                    onClose = { popOverlay() },
                )
            }
        }
        return
    }

    // Tab BackHandler: non-Home tabs go back to previous tab/Home; Home prompts "Exit the store?"
    BackHandler {
        if (activeTab != MainTab.HOME) {
            val prev = if (tabBackStack.isNotEmpty()) tabBackStack.removeAt(tabBackStack.lastIndex) else MainTab.HOME
            activeTab = prev
        } else {
            showExitDialog = true
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(strings.exitStoreTitle) },
            text = { Text(strings.exitStoreMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        (context as? Activity)?.finish()
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_exit_store"),
                ) {
                    Text(strings.exitButton)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text(strings.stayButton)
                }
            }
        )
    }

    val navItems = listOf(
        Triple(MainTab.HOME, strings.homeTab, Icons.Filled.Home),
        Triple(MainTab.GAMES, strings.gamesTab, Icons.Filled.SportsEsports),
        Triple(MainTab.SEARCH, strings.searchTab, Icons.Filled.Search),
        Triple(MainTab.MY_APPS, strings.myAppsTab, Icons.Filled.Apps),
        Triple(MainTab.PROFILE, strings.profileTab, Icons.Filled.Person),
    )

    val activeScreenTitle = when (activeTab) {
        MainTab.HOME -> strings.homeTab
        MainTab.GAMES -> strings.gamesTab
        MainTab.SEARCH -> strings.searchTab
        MainTab.MY_APPS -> strings.myAppsTab
        MainTab.PROFILE -> strings.profileTab
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.primary,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column {
                                Text(
                                    text = strings.storeTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = activeScreenTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                            }
                            if (activeTab != MainTab.SEARCH) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .height(40.dp)
                                        .clickable { navigateToTab(MainTab.SEARCH) }
                                        .testTag("top_search_field"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Filled.Search,
                                            contentDescription = strings.searchTab,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = strings.searchPlaceholder,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { pushOverlay(OverlayRoute.VoiceSearch) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("top_mic_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Voice search",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (profile?.isAdmin() == true) {
                            IconButton(
                                onClick = { pushOverlay(OverlayRoute.AdminConsole) },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("top_admin_button"),
                            ) {
                                Text("ADMIN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    if (tab == MainTab.MY_APPS && updateCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$updateCount") } }) {
                                            Icon(icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = label)
                                    }
                                },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                val showUploadFab = activeTab == MainTab.HOME ||
                    activeTab == MainTab.GAMES ||
                    activeTab == MainTab.MY_APPS
                if (showUploadFab) {
                    val activeListState = when (activeTab) {
                        MainTab.GAMES -> gamesListState
                        MainTab.MY_APPS -> myAppsListState
                        else -> homeListState
                    }
                    val fabExpanded by remember(activeListState) {
                        derivedStateOf { activeListState.firstVisibleItemIndex == 0 }
                    }
                    ExtendedFloatingActionButton(
                        onClick = { pushOverlay(OverlayRoute.DeveloperStudio) },
                        expanded = fabExpanded,
                        icon = { Icon(Icons.Filled.Upload, contentDescription = "Upload game") },
                        text = { Text("Upload") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_open_upload_button"),
                    )
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { (tab, label, icon) ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    if (tab == MainTab.MY_APPS && updateCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$updateCount") } }) {
                                            Icon(icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = label)
                                    }
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("rail_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    HudBannerBar(message = statusBanner, onDismiss = { viewModel.clearBanner() })

                    when (activeTab) {
                        MainTab.HOME -> HomeScreen(
                            viewModel = viewModel,
                            strings = strings,
                            listState = homeListState,
                            onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                            onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                            onOpenSearch = { navigateToTab(MainTab.SEARCH) },
                            onOpenVoiceSearch = { pushOverlay(OverlayRoute.VoiceSearch) },
                            onOpenQrScanner = { pushOverlay(OverlayRoute.QrScanner) },
                            onOpenStudio = { pushOverlay(OverlayRoute.DeveloperStudio) },
                            onOpenSeeAll = { sec -> pushOverlay(OverlayRoute.SeeAll(sec)) },
                        )
                        MainTab.GAMES -> GamesScreen(
                            viewModel = viewModel,
                            strings = strings,
                            listState = gamesListState,
                            onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                            onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                        )
                        MainTab.SEARCH -> SearchScreen(
                            viewModel = viewModel,
                            strings = strings,
                            listState = searchListState,
                            onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                            onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                            onOpenVoiceSearch = { pushOverlay(OverlayRoute.VoiceSearch) },
                            onOpenQrScanner = { pushOverlay(OverlayRoute.QrScanner) },
                        )
                        MainTab.MY_APPS -> MyAppsScreen(
                            viewModel = viewModel,
                            strings = strings,
                            listState = myAppsListState,
                            onOpenApp = { id -> pushOverlay(OverlayRoute.AppDetail(id)) },
                            onOpenWebViewer = { app -> pushOverlay(OverlayRoute.WebViewer(app)) },
                            onExploreClick = { navigateToTab(MainTab.HOME) },
                        )
                        MainTab.PROFILE -> ProfileAndSettingsScreen(
                            viewModel = viewModel,
                            strings = strings,
                            listState = profileListState,
                            onOpenStudio = { pushOverlay(OverlayRoute.DeveloperStudio) },
                            onOpenAdmin = { pushOverlay(OverlayRoute.AdminConsole) },
                            onReplayTour = { replayingTour = true },
                        )
                    }
                }
            }
        }
    }
}
