package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.R
import com.example.data.ai.AiArtBriefResult
import com.example.data.ai.AiArtConcept
import com.example.data.ai.AiArtworkStyle
import com.example.data.ai.AiAssetKind
import com.example.data.ai.GeneratedAiAsset
import com.example.data.ai.VaultAiRepository
import com.example.data.local.LocalVaultRepository
import com.example.data.local.VaultDatabase
import com.example.data.model.AbuseReport
import com.example.data.model.AiListingDraft
import com.example.data.model.AiRecommendationItem
import com.example.data.model.AppReview
import com.example.data.model.AppStatus
import com.example.data.model.AppType
import com.example.data.model.AppVersion
import com.example.data.model.ConnectedAccount
import com.example.data.model.DeveloperToken
import com.example.data.model.DownloadRecord
import com.example.data.model.InstalledStoreAppInfo
import com.example.data.model.StoreApp
import com.example.data.model.StoreNotification
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.WishlistItem
import com.example.data.repository.StoreRepository
import com.example.util.AiStudioZipImporter
import com.example.util.ApkInspectorAndInstaller
import com.example.util.DetectedSourceType
import com.example.util.DownloadState
import com.example.util.ImageEncodingHelper
import com.example.util.ImportedListingDraft
import com.example.util.InspectedAiStudioZip
import com.example.util.LaptopBridgeServer
import com.example.util.LaptopBridgeState
import com.example.util.LaptopUploadPayload
import com.example.util.LaptopUploadResult
import com.example.util.OfflineWebGameRecord
import com.example.util.ParsedApkMetadata
import com.example.util.PreferencesManager
import com.example.util.StudioImporter
import com.example.util.ThemeMode
import com.example.util.VaultNotificationHelper
import com.example.util.WebGameDownloader
import com.example.util.WebLinkCheckResult
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class SearchSortOption {
    MOST_DOWNLOADED,
    NEWEST,
    HIGHEST_RATED,
}

data class SearchFilters(
    val query: String = "",
    val category: String = "All",
    val appType: String = "All", // All, apk, web, games
    val playerMode: String = "All",
    val control: String = "All",
    val ageRating: String = "All",
    val usesAiFilter: String = "All", // All, ai_only, no_ai
    val internetFilter: String = "All", // All, offline_ready, online_required
    val sortBy: SearchSortOption = SearchSortOption.MOST_DOWNLOADED,
) {
    fun hasActiveChipFilters(): Boolean =
        category != "All" ||
            appType != "All" ||
            playerMode != "All" ||
            control != "All" ||
            ageRating != "All" ||
            usesAiFilter != "All" ||
            internetFilter != "All"
}

enum class VoicePhase { IDLE, LISTENING, THINKING, SPEAKING }

data class IncomingShareDraft(
    val sharedLink: String? = null,
    val sharedProjectUri: Uri? = null,
    val iconDataUrl: String? = null,
    val screenshotDataUrls: List<String> = emptyList(),
    val nonce: Long = System.currentTimeMillis(),
)

sealed interface AiIconStudioState {
    data object Idle : AiIconStudioState
    data class Loading(val statusMessage: String) : AiIconStudioState
    data class Ready(val brief: AiArtBriefResult?) : AiIconStudioState
    data class Error(val message: String) : AiIconStudioState
}

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(
    private val appContext: Context,
    private val repository: StoreRepository,
    private val aiRepository: VaultAiRepository,
    val preferencesManager: PreferencesManager,
    val currentUserId: String,
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _searchFilters = MutableStateFlow(SearchFilters())
    val searchFilters: StateFlow<SearchFilters> = _searchFilters.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()
    private val downloadJobs = mutableMapOf<String, Job>()

    private val _offlineWebDownloads = MutableStateFlow<Map<String, OfflineWebGameRecord>>(emptyMap())
    val offlineWebDownloads: StateFlow<Map<String, OfflineWebGameRecord>> = _offlineWebDownloads.asStateFlow()

    private val _installRefreshTick = MutableStateFlow(0)
    val installRefreshTick: StateFlow<Int> = _installRefreshTick.asStateFlow()

    private val _recommendations = MutableStateFlow<UiState<List<AiRecommendationItem>>>(UiState.Success(emptyList()))
    val recommendations: StateFlow<UiState<List<AiRecommendationItem>>> = _recommendations.asStateFlow()

    private val _voicePhase = MutableStateFlow(VoicePhase.IDLE)
    val voicePhase: StateFlow<VoicePhase> = _voicePhase.asStateFlow()

    private val _voiceTranscript = MutableStateFlow("")
    val voiceTranscript: StateFlow<String> = _voiceTranscript.asStateFlow()

    private val _voiceReply = MutableStateFlow("")
    val voiceReply: StateFlow<String> = _voiceReply.asStateFlow()

    private val _voiceMatchedApps = MutableStateFlow<List<StoreApp>>(emptyList())
    val voiceMatchedApps: StateFlow<List<StoreApp>> = _voiceMatchedApps.asStateFlow()

    private val _lastCreatedToken = MutableStateFlow<String?>(null)
    val lastCreatedToken: StateFlow<String?> = _lastCreatedToken.asStateFlow()

    private val _lastWebhookSecret = MutableStateFlow<String?>(null)
    val lastWebhookSecret: StateFlow<String?> = _lastWebhookSecret.asStateFlow()

    private val _importedDraft = MutableStateFlow<ImportedListingDraft?>(null)
    val importedDraft: StateFlow<ImportedListingDraft?> = _importedDraft.asStateFlow()

    private val _incomingShareDraft = MutableStateFlow<IncomingShareDraft?>(null)
    val incomingShareDraft: StateFlow<IncomingShareDraft?> = _incomingShareDraft.asStateFlow()

    private val _linkCheckResult = MutableStateFlow<WebLinkCheckResult?>(null)
    val linkCheckResult: StateFlow<WebLinkCheckResult?> = _linkCheckResult.asStateFlow()

    private val _lastRemoteUploadedApp = MutableStateFlow<StoreApp?>(null)
    val lastRemoteUploadedApp: StateFlow<StoreApp?> = _lastRemoteUploadedApp.asStateFlow()

    private val laptopBridgeServer = LaptopBridgeServer(
        context = appContext,
        onReceiveUpload = ::handleIncomingLaptopUpload,
    )
    val laptopBridgeState: StateFlow<LaptopBridgeState> = laptopBridgeServer.state

    fun startLaptopBridge() {
        val result = laptopBridgeServer.start()
        result.onSuccess { state ->
            _statusBanner.value = if (state.alternateUrls.isNotEmpty()) {
                "Laptop Receiver active · PIN ${state.pinCode}"
            } else {
                "Laptop Receiver ready — connect Phone & Laptop to same Wi-Fi/Hotspot"
            }
        }.onFailure { err ->
            _statusBanner.value = err.localizedMessage ?: "Could not start Laptop Receiver"
        }
    }

    fun stopLaptopBridge() {
        laptopBridgeServer.stop()
        _statusBanner.value = "Laptop Receiver stopped."
    }

    fun refreshLaptopBridgeAddresses() {
        laptopBridgeServer.refreshNetworkAddresses()
    }

    fun clearLastRemoteUploadedApp() {
        _lastRemoteUploadedApp.value = null
    }

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _aiIconStudioState = MutableStateFlow<AiIconStudioState>(AiIconStudioState.Idle)
    val aiIconStudioState: StateFlow<AiIconStudioState> = _aiIconStudioState.asStateFlow()

    private val _aiArtBrief = MutableStateFlow<AiArtBriefResult?>(null)
    val aiArtBrief: StateFlow<AiArtBriefResult?> = _aiArtBrief.asStateFlow()

    private val _generatedAiAssets = MutableStateFlow<List<GeneratedAiAsset>>(emptyList())
    val generatedAiAssets: StateFlow<List<GeneratedAiAsset>> = _generatedAiAssets.asStateFlow()

    private val _aiArtworkStyle = MutableStateFlow(AiArtworkStyle.AUTO)
    val aiArtworkStyle: StateFlow<AiArtworkStyle> = _aiArtworkStyle.asStateFlow()

    private var aiArtJob: Job? = null

    private val _refreshTrigger = MutableStateFlow(0)

    val isOnline: StateFlow<Boolean> = observeNetworkOnline(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), checkCurrentlyOnline(appContext))

    val themeMode: StateFlow<ThemeMode> = preferencesManager.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ThemeMode.DARK)

    val languageCode: StateFlow<String> = preferencesManager.languageCode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "auto")

    val localConsentAccepted: StateFlow<Boolean> = preferencesManager.localConsentAccepted
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val tourCompleted: StateFlow<Boolean> = preferencesManager.tourCompleted
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val textScale: StateFlow<Float> = preferencesManager.textScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1.0f)

    val recentSearches: StateFlow<List<String>> = preferencesManager.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val lastConnectedAccountId: StateFlow<String> = preferencesManager.lastConnectedAccountId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "")

    val userProfile: StateFlow<UiState<UserProfile?>> = _refreshTrigger
        .flatMapLatest {
            repository.observeCurrentUserProfile(currentUserId)
                .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
                .catch { err -> emit(UiState.Error(unwrapError(err))) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val approvedApps: StateFlow<UiState<List<StoreApp>>> = _refreshTrigger
        .flatMapLatest {
            repository.observeApprovedApps()
                .map<List<StoreApp>, UiState<List<StoreApp>>> { list ->
                    UiState.Success(list.sortedByDescending { it.recentDownloadCount })
                }
                .catch { err -> emit(UiState.Error(unwrapError(err))) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val developerApps: StateFlow<UiState<List<StoreApp>>> = _refreshTrigger
        .flatMapLatest {
            repository.observeDeveloperApps(currentUserId)
                .map<List<StoreApp>, UiState<List<StoreApp>>> { list ->
                    UiState.Success(list.sortedByDescending { it.updatedAt?.seconds ?: 0L })
                }
                .catch { err -> emit(UiState.Error(unwrapError(err))) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val wishlist: StateFlow<List<WishlistItem>> = repository.observeWishlist(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloads: StateFlow<List<DownloadRecord>> = repository.observeDownloadHistory(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<StoreNotification>> = repository.observeNotifications(currentUserId)
        .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val developerTokens: StateFlow<List<DeveloperToken>> = repository.observeDeveloperTokens(currentUserId)
        .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val connectedAccounts: StateFlow<List<ConnectedAccount>> = repository.observeConnectedAccounts(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _adminApps = MutableStateFlow<UiState<List<StoreApp>>>(UiState.Success(emptyList()))
    val adminApps: StateFlow<UiState<List<StoreApp>>> = _adminApps.asStateFlow()

    private val _adminReports = MutableStateFlow<UiState<List<AbuseReport>>>(UiState.Success(emptyList()))
    val adminReports: StateFlow<UiState<List<AbuseReport>>> = _adminReports.asStateFlow()

    private var adminListenersStarted = false

    init {
        syncProfileAndAdmin()
        refreshOfflineWebDownloads()
    }

    fun refreshOfflineWebDownloads() {
        viewModelScope.launch {
            try {
                val records = WebGameDownloader.getAllOfflineRecords(appContext)
                _offlineWebDownloads.value = records.associateBy { it.appId }
            } catch (_: Exception) {
            }
        }
    }

    private fun syncProfileAndAdmin() {
        viewModelScope.launch {
            try {
                repository.ensureUserProfile()
                    .onSuccess { profile ->
                        if (profile.isAdmin()) {
                            startAdminObservers()
                        }
                    }
                    .onFailure { e ->
                        _statusBanner.value = e.localizedMessage ?: "Failed to sync profile"
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to sync profile"
            }
        }
    }

    fun retrySync() {
        _refreshTrigger.update { it + 1 }
        syncProfileAndAdmin()
        if (!checkCurrentlyOnline(appContext)) {
            _statusBanner.value = "Still offline. Check Wi-Fi or mobile data and retry."
        }
    }

    fun startAdminObservers() {
        if (adminListenersStarted) return
        adminListenersStarted = true
        viewModelScope.launch {
            repository.observeAllAppsForAdmin()
                .catch { err -> _adminApps.value = UiState.Error(unwrapError(err)) }
                .collect { list ->
                    val sorted = list.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    _adminApps.value = UiState.Success(sorted)
                    notifyAdminAboutNewPending(sorted)
                }
        }
        viewModelScope.launch {
            repository.observeReportsForAdmin()
                .catch { err -> _adminReports.value = UiState.Error(unwrapError(err)) }
                .collect { list ->
                    _adminReports.value = UiState.Success(list.sortedByDescending { it.createdAt?.seconds ?: 0L })
                }
        }
    }

    private suspend fun notifyAdminAboutNewPending(apps: List<StoreApp>) {
        try {
            val notified = preferencesManager.notifiedPendingKeys.first()
            val pending = apps.filter { it.status == AppStatus.PENDING }
            for (app in pending) {
                val key = "${app.id}:${app.versionCode}"
                if (key !in notified) {
                    preferencesManager.markPendingNotified(key)
                    VaultNotificationHelper.showPendingApprovalNotification(appContext, app)
                    repository.recordAdminPendingNotice(app)
                }
            }
        } catch (_: Exception) {}
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showMessage(msg: String) {
        _statusBanner.value = msg
    }

    fun acceptLegalConsent() {
        viewModelScope.launch {
            try {
                preferencesManager.setLocalConsentAccepted(true)
                repository.updateUserSettings(mapOf("consentAccepted" to true))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to save consent"
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setLanguageCode(code: String) {
        viewModelScope.launch { preferencesManager.setLanguageCode(code) }
    }

    fun setTourCompleted(completed: Boolean) {
        viewModelScope.launch { preferencesManager.setTourCompleted(completed) }
    }

    fun setTextScale(scale: Float) {
        viewModelScope.launch { preferencesManager.setTextScale(scale) }
    }

    fun recordSearchQuery(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch { preferencesManager.addRecentSearch(query) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { preferencesManager.clearRecentSearches() }
    }

    fun updateUserPreferences(updates: Map<String, Any>) {
        viewModelScope.launch {
            try {
                repository.updateUserSettings(updates)
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update setting" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to update setting"
            }
        }
    }

    fun updateSearchFilters(transform: (SearchFilters) -> SearchFilters) {
        _searchFilters.update(transform)
    }

    fun clearAllFilters(keepQuery: Boolean = true) {
        _searchFilters.update { current ->
            SearchFilters(query = if (keepQuery) current.query else "")
        }
    }

    fun filterApprovedApps(apps: List<StoreApp>, filters: SearchFilters): List<StoreApp> {
        val q = filters.query.trim().lowercase()
        val filtered = apps.filter { app ->
            val matchesQuery = q.isEmpty() ||
                app.name.lowercase().contains(q) ||
                app.tagline.lowercase().contains(q) ||
                app.category.lowercase().contains(q) ||
                app.developerName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            val matchesCat = filters.category == "All" || app.category.equals(filters.category, ignoreCase = true)
            val matchesType = when (filters.appType) {
                "apk" -> !app.isWebApp()
                "web" -> app.isWebApp()
                "games" -> app.isGame
                else -> true
            }
            val matchesPlayer = filters.playerMode == "All" || app.playerMode.equals(filters.playerMode, ignoreCase = true)
            val matchesControl = filters.control == "All" || app.controls.any { it.equals(filters.control, ignoreCase = true) }
            val matchesAge = filters.ageRating == "All" || app.ageRating.equals(filters.ageRating, ignoreCase = true)
            val matchesAi = when (filters.usesAiFilter) {
                "ai_only" -> app.usesAi
                "no_ai" -> !app.usesAi
                else -> true
            }
            val matchesInternet = when (filters.internetFilter) {
                "offline_ready" -> !app.needsInternet
                "online_required" -> app.needsInternet
                else -> true
            }
            matchesQuery && matchesCat && matchesType && matchesPlayer && matchesControl && matchesAge && matchesAi && matchesInternet
        }
        return when (filters.sortBy) {
            SearchSortOption.MOST_DOWNLOADED -> filtered.sortedByDescending { it.downloadCount }
            SearchSortOption.NEWEST -> filtered.sortedByDescending { it.createdAt?.seconds ?: 0L }
            SearchSortOption.HIGHEST_RATED -> filtered.sortedWith(
                compareByDescending<StoreApp> { it.averageRating }.thenByDescending { it.ratingCount }
            )
        }
    }

    fun computeInstalledStoreApps(catalog: List<StoreApp>): List<InstalledStoreAppInfo> {
        return try {
            val offlineMap = _offlineWebDownloads.value
            catalog.mapNotNull { app ->
                if (app.isWebApp()) {
                    val offline = offlineMap[app.id] ?: return@mapNotNull null
                    InstalledStoreAppInfo(
                        app = app,
                        installedVersionCode = offline.versionCode,
                        installedVersionName = offline.versionName,
                        hasUpdate = app.versionCode > offline.versionCode,
                    )
                } else {
                    if (app.packageName.isBlank()) return@mapNotNull null
                    val installed = ApkInspectorAndInstaller.getInstalledVersionInfo(appContext, app.packageName) ?: return@mapNotNull null
                    InstalledStoreAppInfo(
                        app = app,
                        installedVersionCode = installed.first,
                        installedVersionName = installed.second,
                        hasUpdate = app.versionCode > installed.first,
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getInstalledStateForApp(app: StoreApp): InstalledStoreAppInfo? {
        if (app.isWebApp() || app.packageName.isBlank()) return null
        return try {
            val installed = ApkInspectorAndInstaller.getInstalledVersionInfo(appContext, app.packageName) ?: return null
            InstalledStoreAppInfo(
                app = app,
                installedVersionCode = installed.first,
                installedVersionName = installed.second,
                hasUpdate = app.versionCode > installed.first,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun performCardPrimaryAction(
        app: StoreApp,
        onOpenWebViewer: (StoreApp) -> Unit,
        onNeedsInstallPermission: (StoreApp) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                if (app.isWebApp()) {
                    val allowed = canPlayAiAppToday(app)
                    if (allowed) {
                        recordWebLaunch(app)
                        onOpenWebViewer(app)
                    } else {
                        _statusBanner.value = "Daily AI play limit (${app.aiPlayLimitPerUser}) reached for ${app.name}."
                    }
                } else {
                    val installed = getInstalledStateForApp(app)
                    if (installed != null && !installed.hasUpdate) {
                        if (!ApkInspectorAndInstaller.launchInstalledApp(appContext, app.packageName)) {
                            _statusBanner.value = "Unable to launch ${app.name} (${app.packageName})."
                        }
                    } else if (!ApkInspectorAndInstaller.canRequestPackageInstalls(appContext)) {
                        onNeedsInstallPermission(app)
                    } else {
                        startOrResumeApkDownload(app)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Action failed for ${app.name}"
            }
        }
    }

    fun refreshAiRecommendations() {
        val profile = (userProfile.value as? UiState.Success)?.data
        if (profile?.aiRecommendationsEnabled == false) {
            _recommendations.value = UiState.Success(emptyList())
            return
        }
        val catalog = (approvedApps.value as? UiState.Success)?.data.orEmpty()
        if (catalog.isEmpty()) {
            _recommendations.value = UiState.Success(emptyList())
            return
        }

        viewModelScope.launch {
            _recommendations.value = UiState.Loading
            try {
                val cats = downloads.value.mapNotNull { it.category.takeIf { c -> c.isNotBlank() } }.distinct()
                val wishNames = wishlist.value.map { it.appName }
                aiRepository.recommendApps(catalog, cats, wishNames)
                    .onSuccess { _recommendations.value = UiState.Success(it) }
                    .onFailure { e -> _recommendations.value = UiState.Error(e.localizedMessage ?: "AI recommendations unavailable") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _recommendations.value = UiState.Error(e.localizedMessage ?: "AI recommendations unavailable")
            }
        }
    }

    fun setVoicePhase(phase: VoicePhase, transcript: String = _voiceTranscript.value) {
        _voicePhase.value = phase
        _voiceTranscript.value = transcript
    }

    fun processVoiceQuery(spokenText: String, onSpeakReply: (String) -> Unit) {
        val catalog = (approvedApps.value as? UiState.Success)?.data.orEmpty()
        _voiceTranscript.value = spokenText
        _voicePhase.value = VoicePhase.THINKING
        viewModelScope.launch {
            try {
                recordSearchQuery(spokenText)
                aiRepository.interpretVoiceQuery(spokenText, catalog)
                    .onSuccess { res ->
                        val byId = catalog.associateBy { it.id }
                        val matched = res.matchedAppIds.mapNotNull { byId[it] }
                        _voiceMatchedApps.value = if (matched.isNotEmpty()) {
                            matched
                        } else {
                            filterApprovedApps(catalog, SearchFilters(query = spokenText))
                        }
                        _voiceReply.value = res.spokenReply
                        _voicePhase.value = VoicePhase.SPEAKING
                        onSpeakReply(res.spokenReply)
                    }
                    .onFailure { err ->
                        val fallback = filterApprovedApps(catalog, SearchFilters(query = spokenText))
                        _voiceMatchedApps.value = fallback
                        val msg = err.localizedMessage ?: "Voice AI encountered an error."
                        _voiceReply.value = msg
                        _voicePhase.value = VoicePhase.IDLE
                        _statusBanner.value = msg
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _voicePhase.value = VoicePhase.IDLE
                _statusBanner.value = e.localizedMessage ?: "Voice search failed"
            }
        }
    }

    fun startGameDownload(app: StoreApp) {
        if (app.isWebApp()) {
            startWebGameDownload(app)
        } else {
            startOrResumeApkDownload(app)
        }
    }

    fun startWebGameDownload(app: StoreApp) {
        val url = app.webUrl.trim().ifBlank { app.sourceLink.trim() }
        if (WebGameDownloader.isLocalBundleUrl(url)) {
            val message = if (_offlineWebDownloads.value.containsKey(app.id)) {
                "${app.name} is already saved on this device for offline play."
            } else {
                "Local HTML game files are stored only on the device where they were uploaded."
            }
            _statusBanner.value = message
            return
        }
        if (!url.startsWith("https://", ignoreCase = true)) {
            _statusBanner.value = "This game needs an HTTPS web link to download offline."
            return
        }
        downloadJobs[app.id]?.cancel()
        downloadJobs[app.id] = viewModelScope.launch {
            try {
                _downloadStates.update {
                    it + (app.id to DownloadState.Downloading(0L, app.sizeBytes.coerceAtLeast(64L * 1024L)))
                }
                val result = WebGameDownloader.downloadWebGameBundle(
                    context = appContext,
                    appId = app.id,
                    appName = app.name,
                    webUrl = url,
                    versionName = app.versionName,
                    versionCode = app.versionCode,
                    onProgress = { dl, total ->
                        _downloadStates.update { it + (app.id to DownloadState.Downloading(dl, total)) }
                    },
                )
                result.fold(
                    onSuccess = { record ->
                        _offlineWebDownloads.update { it + (app.id to record) }
                        repository.recordVerifiedDownload(app, record.sha256Hash)
                        _downloadStates.update {
                            it + (app.id to DownloadState.Success("Downloaded (${ApkInspectorAndInstaller.formatBytes(record.sizeBytes)}) — ready for offline play!"))
                        }
                        _statusBanner.value = "${app.name} downloaded for offline play!"
                    },
                    onFailure = { err ->
                        _downloadStates.update {
                            it + (app.id to DownloadState.Error(err.localizedMessage ?: "Failed to download web game"))
                        }
                    }
                )
            } catch (e: CancellationException) {
                _downloadStates.update { it + (app.id to DownloadState.Idle) }
                throw e
            } catch (e: Exception) {
                _downloadStates.update {
                    it + (app.id to DownloadState.Error(e.localizedMessage ?: "Failed to download web game"))
                }
            }
        }
    }

    fun saveGameToDeviceDownloads(app: StoreApp) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (app.isWebApp()) {
                    var portableFile = WebGameDownloader.getStandaloneHtmlFile(appContext, app.id)
                    if (portableFile == null) {
                        val url = app.webUrl.trim().ifBlank { app.sourceLink.trim() }
                        val res = WebGameDownloader.downloadWebGameBundle(
                            context = appContext,
                            appId = app.id,
                            appName = app.name,
                            webUrl = url,
                            versionName = app.versionName,
                            versionCode = app.versionCode,
                            onProgress = { dl, total ->
                                _downloadStates.update { it + (app.id to DownloadState.Downloading(dl, total)) }
                            },
                        )
                        val record = res.getOrElse { err ->
                            _statusBanner.value = err.localizedMessage ?: "Failed to package game for Downloads"
                            return@launch
                        }
                        _offlineWebDownloads.update { it + (app.id to record) }
                        repository.recordVerifiedDownload(app, record.sha256Hash)
                        portableFile = WebGameDownloader.getStandaloneHtmlFile(appContext, app.id)
                    }
                    if (portableFile == null) {
                        _statusBanner.value = "Could not build portable HTML game file."
                        return@launch
                    }
                    val fileName = "${app.name}-v${app.versionName}.html"
                    WebGameDownloader.exportFileToDeviceDownloads(appContext, portableFile, fileName, "text/html")
                        .onSuccess { msg ->
                            _downloadStates.update { it + (app.id to DownloadState.Success(msg)) }
                            _statusBanner.value = msg
                        }
                        .onFailure { err ->
                            _statusBanner.value = err.localizedMessage ?: "Could not save file to Downloads"
                        }
                } else {
                    var apkFile = ApkInspectorAndInstaller.getDownloadedApkFile(appContext, app.id)
                    if (apkFile == null) {
                        val url = app.apkUrl.trim()
                        if (url.isBlank()) {
                            _statusBanner.value = "No APK download URL attached to this listing."
                            return@launch
                        }
                        _downloadStates.update { it + (app.id to DownloadState.Downloading(0L, app.sizeBytes)) }
                        val res = ApkInspectorAndInstaller.downloadWithResume(
                            context = appContext,
                            appId = app.id,
                            apkUrl = url,
                            expectedSha256 = app.sha256Hash,
                            onProgress = { dl, total ->
                                _downloadStates.update { it + (app.id to DownloadState.Downloading(dl, total)) }
                            },
                        )
                        apkFile = res.getOrElse { err ->
                            _downloadStates.update { it + (app.id to DownloadState.Error(err.localizedMessage ?: "APK download failed")) }
                            return@launch
                        }
                        val sha = ApkInspectorAndInstaller.sha256File(apkFile)
                        repository.recordVerifiedDownload(app, sha)
                    }
                    val fileName = "${app.name}-v${app.versionName}.apk"
                    WebGameDownloader.exportFileToDeviceDownloads(
                        appContext,
                        apkFile,
                        fileName,
                        "application/vnd.android.package-archive",
                    ).onSuccess { msg ->
                        _downloadStates.update { it + (app.id to DownloadState.Success(msg)) }
                        _statusBanner.value = msg
                    }.onFailure { err ->
                        _statusBanner.value = err.localizedMessage ?: "Could not save APK to Downloads"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to save to Downloads"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun removeOfflineWebGame(appId: String) {
        WebGameDownloader.deleteOfflineBundle(appContext, appId)
        _offlineWebDownloads.update { it - appId }
        _downloadStates.update { it + (appId to DownloadState.Idle) }
        _statusBanner.value = "Removed offline game files from device."
    }

    fun installCachedApk(app: StoreApp) {
        val apkFile = ApkInspectorAndInstaller.getDownloadedApkFile(appContext, app.id)
        if (apkFile == null) {
            startOrResumeApkDownload(app)
            return
        }
        if (!ApkInspectorAndInstaller.canRequestPackageInstalls(appContext)) {
            _downloadStates.update {
                it + (app.id to DownloadState.Error("Permission needed: enable 'Install unknown apps' for Mike Vault first."))
            }
            return
        }
        _downloadStates.update { it + (app.id to DownloadState.Installing) }
        ApkInspectorAndInstaller.installApkWithPackageInstaller(appContext, apkFile, app.id)
            .onSuccess {
                _statusBanner.value = "Confirm the Android install dialog for ${app.name}."
            }
            .onFailure { err ->
                _downloadStates.update {
                    it + (app.id to DownloadState.Error(err.localizedMessage ?: "PackageInstaller failed"))
                }
            }
    }

    fun onPackageInstallerResult(appId: String, status: Int, message: String?) {
        _installRefreshTick.update { it + 1 }
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                if (appId.isNotBlank()) {
                    _downloadStates.update {
                        it + (appId to DownloadState.Success("Installed! Tap Open App to launch."))
                    }
                }
                _statusBanner.value = "App installed successfully!"
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                if (appId.isNotBlank()) {
                    _downloadStates.update { it + (appId to DownloadState.Idle) }
                }
                _statusBanner.value = "Installation cancelled."
            }
            else -> {
                val errText = message?.takeIf { it.isNotBlank() } ?: "Android installer failed (code $status)."
                if (appId.isNotBlank()) {
                    _downloadStates.update { it + (appId to DownloadState.Error(errText)) }
                }
                _statusBanner.value = errText
            }
        }
    }

    fun startOrResumeApkDownload(app: StoreApp, overrideUrl: String? = null, overrideSha: String? = null) {
        val url = overrideUrl ?: app.apkUrl
        val expectedSha = overrideSha ?: app.sha256Hash
        if (url.isBlank()) {
            _statusBanner.value = "No APK download URL attached to this listing yet."
            return
        }
        if (!ApkInspectorAndInstaller.canRequestPackageInstalls(appContext)) {
            _downloadStates.update {
                it + (app.id to DownloadState.Error("Permission needed: enable 'Install unknown apps' for Mike Vault first."))
            }
            return
        }
        downloadJobs[app.id]?.cancel()
        downloadJobs[app.id] = viewModelScope.launch {
            try {
                _downloadStates.update { it + (app.id to DownloadState.Downloading(0L, app.sizeBytes)) }
                val downloadResult = ApkInspectorAndInstaller.downloadWithResume(
                    context = appContext,
                    appId = app.id,
                    apkUrl = url,
                    expectedSha256 = expectedSha,
                    onProgress = { dl, total ->
                        _downloadStates.update { it + (app.id to DownloadState.Downloading(dl, total)) }
                    }
                )
                downloadResult.fold(
                    onSuccess = { apkFile: File ->
                        _downloadStates.update { it + (app.id to DownloadState.Installing) }
                        val sha = ApkInspectorAndInstaller.sha256File(apkFile)
                        repository.recordVerifiedDownload(app, sha)
                        val installRes = ApkInspectorAndInstaller.installApkWithPackageInstaller(appContext, apkFile, app.id)
                        installRes.fold(
                            onSuccess = {
                                _downloadStates.update {
                                    it + (app.id to DownloadState.Success("APK downloaded & verified! Confirm Android prompt to finish installing."))
                                }
                                _statusBanner.value = "Confirm the Android prompt to finish installing ${app.name}."
                            },
                            onFailure = { err ->
                                _downloadStates.update {
                                    it + (app.id to DownloadState.Error(err.localizedMessage ?: "PackageInstaller failed"))
                                }
                            }
                        )
                    },
                    onFailure = { err ->
                        if (err.message == "Download paused") {
                            val current = _downloadStates.value[app.id] as? DownloadState.Downloading
                            _downloadStates.update {
                                it + (app.id to DownloadState.Paused(current?.downloadedBytes ?: 0L, current?.totalBytes ?: app.sizeBytes))
                            }
                        } else {
                            _downloadStates.update {
                                it + (app.id to DownloadState.Error(err.localizedMessage ?: "Download failed"))
                            }
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _downloadStates.update {
                    it + (app.id to DownloadState.Error(e.localizedMessage ?: "Download failed"))
                }
            }
        }
    }

    fun pauseApkDownload(appId: String) {
        downloadJobs[appId]?.cancel()
    }

    fun cancelApkDownload(appId: String) {
        downloadJobs[appId]?.cancel()
        ApkInspectorAndInstaller.clearDownloadCache(appContext, appId)
        _downloadStates.update { it + (appId to DownloadState.Idle) }
    }

    fun observeAppDetail(appId: String): StateFlow<StoreApp?> =
        repository.observeAppById(appId)
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun observeVersions(appId: String, includeUnapproved: Boolean): StateFlow<List<AppVersion>> =
        repository.observeAppVersions(appId, includeUnapproved)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun observeReviews(appId: String): StateFlow<List<AppReview>> =
        repository.observeAppReviews(appId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun toggleWishlist(app: StoreApp, isSaved: Boolean) {
        viewModelScope.launch {
            try {
                repository.toggleWishlist(app, isSaved)
                    .onSuccess { _statusBanner.value = if (isSaved) "Removed from wishlist" else "Added to wishlist" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Wishlist update failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Wishlist update failed"
            }
        }
    }

    fun submitReview(app: StoreApp, rating: Long, comment: String, existing: AppReview?) {
        viewModelScope.launch {
            try {
                repository.submitReview(app, rating, comment, existing)
                    .onSuccess { _statusBanner.value = "Review saved" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save review" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to save review"
            }
        }
    }

    fun deleteReview(appId: String, reviewId: String) {
        viewModelScope.launch {
            try {
                repository.deleteReview(appId, reviewId)
                    .onSuccess { _statusBanner.value = "Review deleted" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Delete failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Delete failed"
            }
        }
    }

    fun replyToReview(appId: String, reviewId: String, reply: String) {
        viewModelScope.launch {
            try {
                repository.replyToReview(appId, reviewId, reply)
                    .onSuccess { _statusBanner.value = "Reply posted" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Reply failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Reply failed"
            }
        }
    }

    fun markReviewHelpful(appId: String, reviewId: String) {
        viewModelScope.launch {
            try {
                repository.markReviewHelpful(appId, reviewId)
            } catch (_: Exception) {}
        }
    }

    fun submitReport(appId: String, appName: String, reason: String, details: String) {
        viewModelScope.launch {
            try {
                repository.submitReport(appId, appName, reason, details)
                    .onSuccess { _statusBanner.value = "Report transmitted to Admin Console." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Report submission failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Report submission failed"
            }
        }
    }

    fun submitStoreProblem(details: String) {
        submitReport(
            appId = "mike_vault_store",
            appName = "Mike Vault Store",
            reason = "other",
            details = details.trim().ifBlank { "Store navigation or general feedback" },
        )
    }

    suspend fun canPlayAiAppToday(app: StoreApp): Boolean {
        return try {
            val result = repository.checkAndConsumeAiPlayLimit(app)
            result.getOrElse {
                _statusBanner.value = it.localizedMessage ?: "Could not verify play quota"
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _statusBanner.value = e.localizedMessage ?: "Could not verify play quota"
            false
        }
    }

    fun recordWebLaunch(app: StoreApp) {
        viewModelScope.launch {
            try {
                repository.recordVerifiedDownload(app, app.sha256Hash.ifBlank { "https_verified" })
            } catch (_: Exception) {}
        }
    }

    // Developer Studio Actions
    fun generateToken(label: String, githubRepo: String) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.createDeveloperToken(label, githubRepo)
                    .onSuccess { raw -> _lastCreatedToken.value = raw }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Token creation failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Token creation failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun dismissLastToken() {
        _lastCreatedToken.value = null
    }

    fun dismissWebhookSecret() {
        _lastWebhookSecret.value = null
    }

    fun clearImportedDraft() {
        _importedDraft.value = null
    }

    fun clearIncomingShareDraft() {
        _incomingShareDraft.value = null
    }

    fun rememberConnectedAccount(accountId: String) {
        if (accountId.isBlank()) return
        viewModelScope.launch { preferencesManager.setLastConnectedAccountId(accountId) }
    }

    fun ensureQuickDefaultAccount(onReady: (ConnectedAccount) -> Unit = {}) {
        val existing = connectedAccounts.value.firstOrNull()
        if (existing != null) {
            onReady(existing)
            return
        }
        val profile = (userProfile.value as? UiState.Success)?.data
        val email = profile?.email?.takeIf { it.contains("@") } ?: "studio@local.vault"
        addConnectedAccount(
            label = "Main account",
            googleEmail = email,
            githubRepo = "",
            generateWebhookSecret = false,
            onAdded = onReady,
        )
    }

    fun encodePickedIcon(uri: Uri, onEncoded: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                ImageEncodingHelper.encodeUriAsIconDataUrl(appContext, uri)
                    .onSuccess { dataUrl ->
                        onEncoded(dataUrl)
                        _statusBanner.value = "App icon ready!"
                    }
                    .onFailure { err ->
                        _statusBanner.value = err.localizedMessage ?: "Failed to load icon image"
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to load icon image"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun encodePickedScreenshots(uris: List<Uri>, onEncoded: (List<String>) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val encoded = uris.take(6).mapNotNull { uri ->
                    ImageEncodingHelper.encodeUriAsScreenshotDataUrl(appContext, uri).getOrNull()
                }
                if (encoded.isEmpty()) {
                    _statusBanner.value = "Could not read selected images."
                } else {
                    onEncoded(encoded)
                    _statusBanner.value = "Added ${encoded.size} AI image${if (encoded.size > 1) "s" else ""}."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to load images"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun consumeIncomingShare(sharedText: String?, imageUris: List<Uri>) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val extractedLink = ImageEncodingHelper.extractFirstLinkFromText(sharedText)
                var sharedProjectUri: Uri? = null
                val imageOnlyUris = mutableListOf<Uri>()
                for (uri in imageUris) {
                    val (name, mime) = AiStudioZipImporter.getDisplayNameAndMime(appContext, uri)
                    val isHtml = name.endsWith(".html", ignoreCase = true) ||
                        name.endsWith(".htm", ignoreCase = true) ||
                        mime.equals("text/html", ignoreCase = true)
                    if (sharedProjectUri == null && (AiStudioZipImporter.isZipFileNameOrMime(name, mime) || isHtml)) {
                        sharedProjectUri = uri
                    } else {
                        imageOnlyUris.add(uri)
                    }
                }
                val encodedScreenshots = mutableListOf<String>()
                var encodedIcon: String? = null
                if (imageOnlyUris.size == 1) {
                    ImageEncodingHelper.encodeUriAsIconDataUrl(appContext, imageOnlyUris.first())
                        .onSuccess { encodedIcon = it }
                } else if (imageOnlyUris.size > 1) {
                    ImageEncodingHelper.encodeUriAsIconDataUrl(appContext, imageOnlyUris.first())
                        .onSuccess { encodedIcon = it }
                    imageOnlyUris.drop(1).take(5).forEach { uri ->
                        ImageEncodingHelper.encodeUriAsScreenshotDataUrl(appContext, uri)
                            .onSuccess { encodedScreenshots.add(it) }
                    }
                }
                _incomingShareDraft.value = IncomingShareDraft(
                    sharedLink = extractedLink,
                    sharedProjectUri = sharedProjectUri,
                    iconDataUrl = encodedIcon,
                    screenshotDataUrls = encodedScreenshots,
                )
                if (!extractedLink.isNullOrBlank()) {
                    importListingFromLink(extractedLink)
                }
                if (sharedProjectUri != null) {
                    _statusBanner.value = "Shared AI Studio project file loaded — tap Upload to save!"
                } else if (encodedIcon != null || encodedScreenshots.isNotEmpty()) {
                    _statusBanner.value = "Shared AI images ready to send!"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Could not process shared item"
            } finally {
                _isBusy.value = false
            }
        }
    }

    // Step 1: Connected Google AI Studio Accounts
    fun addConnectedAccount(
        label: String,
        googleEmail: String,
        githubRepo: String = "",
        generateWebhookSecret: Boolean = true,
        onAdded: (ConnectedAccount) -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.addConnectedAccount(label, googleEmail, githubRepo, generateWebhookSecret)
                    .onSuccess { (account, rawSecret) ->
                        if (!rawSecret.isNullOrBlank()) {
                            _lastWebhookSecret.value = rawSecret
                        }
                        preferencesManager.setLastConnectedAccountId(account.id)
                        _statusBanner.value = "Account '${account.label}' connected."
                        onAdded(account)
                    }
                    .onFailure { err ->
                        _statusBanner.value = err.localizedMessage ?: "Could not add account"
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Could not add account"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun renameConnectedAccount(accountId: String, newLabel: String) {
        viewModelScope.launch {
            try {
                repository.renameConnectedAccount(accountId, newLabel)
                    .onSuccess { _statusBanner.value = "Account renamed to '${newLabel.trim()}'." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Rename failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Rename failed"
            }
        }
    }

    fun linkGitHubToConnectedAccount(accountId: String, githubRepo: String) {
        viewModelScope.launch {
            try {
                repository.linkGitHubToConnectedAccount(accountId, githubRepo)
                    .onSuccess { _statusBanner.value = "GitHub connection updated." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update GitHub link" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to update GitHub link"
            }
        }
    }

    fun removeConnectedAccount(accountId: String) {
        viewModelScope.launch {
            try {
                repository.removeConnectedAccount(accountId)
                    .onSuccess { _statusBanner.value = "Account removed. Published games were kept intact." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Remove failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Remove failed"
            }
        }
    }

    // Step 2 & Step 3: Auto-detect, fetch metadata & fill editable preview OR quick-send pending listing
    fun importListingFromLink(
        rawLink: String,
        onLoaded: (ImportedListingDraft) -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val normalizedLink = StudioImporter.extractNormalizedLink(rawLink)
                val detected = StudioImporter.detectLinkType(normalizedLink)
                val result = when (detected) {
                    DetectedSourceType.WEB_CLOUD_RUN -> StudioImporter.importFromWebUrl(normalizedLink)
                    DetectedSourceType.GITHUB_REPO -> StudioImporter.importFromGitHubRepo(appContext, normalizedLink, verifyApkAsset = true)
                    DetectedSourceType.DIRECT_APK_URL -> StudioImporter.importFromDirectApkUrl(appContext, normalizedLink)
                    DetectedSourceType.UNKNOWN -> Result.failure(
                        IllegalArgumentException("Enter a Google AI Studio link, Cloud Run HTTPS URL, .apk URL, or GitHub owner/repo.")
                    )
                }
                result.onSuccess { draft ->
                    _importedDraft.value = draft
                    _statusBanner.value = draft.statusNote
                    onLoaded(draft)
                }.onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not inspect link"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Import failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun submitListingWithAutoResolve(
        rawLink: String,
        draftApp: StoreApp,
        hasAutoFilledDraft: Boolean,
        publishImmediately: Boolean = false,
        onSavedApp: (StoreApp) -> Unit = {},
        onComplete: () -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                var enriched = draftApp
                val cleanLink = StudioImporter.extractNormalizedLink(rawLink)
                if (!hasAutoFilledDraft && cleanLink.isNotBlank()) {
                    val detected = StudioImporter.detectLinkType(cleanLink)
                    val autoDraft = when (detected) {
                        DetectedSourceType.WEB_CLOUD_RUN -> StudioImporter.importFromWebUrl(cleanLink).getOrNull()
                        DetectedSourceType.GITHUB_REPO -> StudioImporter.importFromGitHubRepo(appContext, cleanLink, verifyApkAsset = true).getOrNull()
                        DetectedSourceType.DIRECT_APK_URL -> StudioImporter.importFromDirectApkUrl(appContext, cleanLink).getOrNull()
                        DetectedSourceType.UNKNOWN -> null
                    }
                    if (autoDraft != null) {
                        val resolvedApk = enriched.apkUrl.ifBlank { autoDraft.apkUrl }
                        val resolvedWeb = enriched.webUrl.ifBlank { autoDraft.webUrl }
                        val resolvedAppType = if (resolvedApk.isBlank() && resolvedWeb.isNotBlank()) {
                            if (enriched.isGame) AppType.WEB_GAME_URL else AppType.WEB_URL
                        } else {
                            enriched.appType
                        }
                        enriched = enriched.copy(
                            appType = resolvedAppType,
                            apkUrl = resolvedApk,
                            webUrl = resolvedWeb,
                            sha256Hash = enriched.sha256Hash.ifBlank { autoDraft.sha256Hash },
                            sizeBytes = if (enriched.sizeBytes > 0L) enriched.sizeBytes else autoDraft.sizeBytes,
                            permissions = enriched.permissions.ifEmpty { autoDraft.permissions },
                            packageName = enriched.packageName.ifBlank { autoDraft.packageName },
                            versionName = if (autoDraft.versionCode > enriched.versionCode) autoDraft.versionName else enriched.versionName,
                            versionCode = maxOf(enriched.versionCode, autoDraft.versionCode),
                            iconUrl = enriched.iconUrl.ifBlank { autoDraft.iconUrl },
                            embeddable = autoDraft.embeddable,
                            githubRepo = enriched.githubRepo.ifBlank { autoDraft.githubRepo },
                        )
                    }
                } else if (enriched.apkUrl.isNotBlank() && enriched.sha256Hash.isBlank()) {
                    StudioImporter.downloadAndInspectRemoteApk(appContext, enriched.apkUrl).onSuccess { meta ->
                        enriched = enriched.copy(
                            sha256Hash = meta.sha256Hash,
                            sizeBytes = if (meta.sizeBytes > 0L) meta.sizeBytes else enriched.sizeBytes,
                            permissions = enriched.permissions.ifEmpty { meta.permissions },
                            packageName = enriched.packageName.ifBlank { meta.packageName },
                            versionCode = maxOf(enriched.versionCode, meta.versionCode),
                            versionName = enriched.versionName.ifBlank { meta.versionName },
                        )
                    }
                }
                val saved = saveListingWithSafetyScan(
                    draftApp = enriched,
                    existingAppId = null,
                    publishImmediately = publishImmediately,
                )
                if (saved != null) {
                    onSavedApp(saved)
                    onComplete()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to prepare download metadata"
            } finally {
                _isBusy.value = false
            }
        }
    }

    suspend fun readPickedHtmlFile(uri: Uri): Result<Pair<String, String>> =
        WebGameDownloader.readHtmlFromUri(appContext, uri)

    suspend fun inspectAiStudioZip(uri: Uri): Result<InspectedAiStudioZip> =
        AiStudioZipImporter.inspectZipUri(appContext, uri)

    fun submitAiStudioZipGame(
        zipUri: Uri,
        draftApp: StoreApp,
        publishImmediately: Boolean,
        onSavedApp: (StoreApp) -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val appId = "studio_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            try {
                val (record, requiresTsx) = AiStudioZipImporter.saveZipUriAsLocalBundle(
                    context = appContext,
                    uri = zipUri,
                    appId = appId,
                    appName = draftApp.name,
                    versionName = draftApp.versionName,
                    versionCode = draftApp.versionCode,
                ).getOrElse { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not import AI Studio ZIP archive."
                    return@launch
                }
                val enriched = draftApp.copy(
                    id = appId,
                    appType = if (draftApp.isGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
                    webUrl = record.webUrl,
                    apkUrl = "",
                    sizeBytes = record.sizeBytes,
                    sha256Hash = record.sha256Hash,
                    sourceLink = draftApp.sourceLink.ifBlank { record.webUrl },
                    embeddable = true,
                    needsInternet = requiresTsx || draftApp.usesAi,
                )
                val saved = saveListingWithSafetyScan(
                    draftApp = enriched,
                    existingAppId = appId,
                    publishImmediately = publishImmediately,
                )
                if (saved != null) {
                    _offlineWebDownloads.update { it + (saved.id to record) }
                    repository.recordVerifiedDownload(saved, record.sha256Hash)
                    onSavedApp(saved)
                } else {
                    WebGameDownloader.deleteOfflineBundle(appContext, appId)
                }
            } catch (e: CancellationException) {
                WebGameDownloader.deleteOfflineBundle(appContext, appId)
                throw e
            } catch (e: Exception) {
                WebGameDownloader.deleteOfflineBundle(appContext, appId)
                _statusBanner.value = e.localizedMessage ?: "Could not upload AI Studio ZIP."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun submitLocalHtmlGame(
        rawHtml: String,
        draftApp: StoreApp,
        publishImmediately: Boolean,
        onSavedApp: (StoreApp) -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val appId = "local_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            try {
                val isReactTsx = AiStudioZipImporter.looksLikeReactOrTsxCode(rawHtml)
                val bundleResult = if (isReactTsx) {
                    AiStudioZipImporter.savePastedReactOrTsxGame(
                        context = appContext,
                        appId = appId,
                        appName = draftApp.name,
                        tsxCode = rawHtml,
                        versionName = draftApp.versionName,
                        versionCode = draftApp.versionCode,
                    )
                } else {
                    WebGameDownloader.saveLocalHtmlGame(
                        context = appContext,
                        appId = appId,
                        appName = draftApp.name,
                        rawHtml = rawHtml,
                        versionName = draftApp.versionName,
                        versionCode = draftApp.versionCode,
                    )
                }
                val record = bundleResult.getOrElse { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not save game bundle."
                    return@launch
                }
                val enriched = draftApp.copy(
                    id = appId,
                    appType = if (draftApp.isGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
                    webUrl = record.webUrl,
                    apkUrl = "",
                    sizeBytes = record.sizeBytes,
                    sha256Hash = record.sha256Hash,
                    sourceLink = draftApp.sourceLink.ifBlank { record.webUrl },
                    embeddable = true,
                    needsInternet = isReactTsx || draftApp.usesAi,
                )
                val saved = saveListingWithSafetyScan(
                    draftApp = enriched,
                    existingAppId = appId,
                    publishImmediately = publishImmediately,
                )
                if (saved != null) {
                    _offlineWebDownloads.update { it + (saved.id to record) }
                    repository.recordVerifiedDownload(saved, record.sha256Hash)
                    onSavedApp(saved)
                } else {
                    WebGameDownloader.deleteOfflineBundle(appContext, appId)
                }
            } catch (e: CancellationException) {
                WebGameDownloader.deleteOfflineBundle(appContext, appId)
                throw e
            } catch (e: Exception) {
                WebGameDownloader.deleteOfflineBundle(appContext, appId)
                _statusBanner.value = e.localizedMessage ?: "Could not upload HTML game."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun submitLocalApkGame(
        apkUri: Uri,
        draftApp: StoreApp,
        publishImmediately: Boolean,
        onSavedApp: (StoreApp) -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val appId = "apk_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            try {
                val cachedFile = ApkInspectorAndInstaller.cachePickedApk(appContext, appId, apkUri)
                    .getOrElse { err ->
                        _statusBanner.value = err.localizedMessage ?: "Could not stage selected APK file."
                        return@launch
                    }
                val enriched = draftApp.copy(
                    id = appId,
                    appType = if (draftApp.isGame) AppType.ANDROID_GAME_APK else AppType.ANDROID_APK,
                    webUrl = "",
                    sizeBytes = maxOf(draftApp.sizeBytes, cachedFile.length()),
                    sha256Hash = draftApp.sha256Hash.ifBlank { ApkInspectorAndInstaller.sha256File(cachedFile) },
                    embeddable = false,
                )
                val saved = saveListingWithSafetyScan(
                    draftApp = enriched,
                    existingAppId = appId,
                    publishImmediately = publishImmediately,
                )
                if (saved != null) {
                    _installRefreshTick.update { it + 1 }
                    onSavedApp(saved)
                } else {
                    ApkInspectorAndInstaller.clearDownloadCache(appContext, appId)
                }
            } catch (e: CancellationException) {
                ApkInspectorAndInstaller.clearDownloadCache(appContext, appId)
                throw e
            } catch (e: Exception) {
                ApkInspectorAndInstaller.clearDownloadCache(appContext, appId)
                _statusBanner.value = e.localizedMessage ?: "Could not upload APK file."
            } finally {
                _isBusy.value = false
            }
        }
    }

    private suspend fun handleIncomingLaptopUpload(payload: LaptopUploadPayload): Result<LaptopUploadResult> {
        val encodedIcon = payload.iconBytes?.let { bytes ->
            ImageEncodingHelper.encodeBytesAsIconDataUrl(bytes).getOrNull()
        }.orEmpty()
        val acc = connectedAccounts.value.firstOrNull { it.id == lastConnectedAccountId.value }
            ?: connectedAccounts.value.firstOrNull()
        val accId = acc?.id.orEmpty()
        val accLabel = acc?.label ?: "Laptop Studio Sender"
        val accEmail = acc?.googleEmail.orEmpty()

        val fileBytes = payload.fileBytes
        val lowerFileName = payload.fileName.lowercase()

        return try {
            when {
                fileBytes != null && lowerFileName.endsWith(".zip") -> {
                    val tempZip = File(appContext.cacheDir, "laptop_drop_${UUID.randomUUID()}.zip")
                    val appId = "zip_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                    try {
                        tempZip.writeBytes(fileBytes)
                        val inspected = AiStudioZipImporter.inspectZipFile(appContext, tempZip, payload.fileName)
                            .getOrElse { return Result.failure(it) }
                        val title = payload.title.trim().ifBlank { inspected.title }
                        val chosenCategory = payload.category.trim().ifBlank { inspected.category }
                        val chosenDesc = payload.description.trim().ifBlank { inspected.description }

                        val (record, requiresTsx) = AiStudioZipImporter.saveZipFileAsLocalBundle(
                            context = appContext,
                            zipFile = tempZip,
                            appId = appId,
                            appName = title,
                            versionName = "1.0.0",
                            versionCode = 1L,
                        ).getOrElse { return Result.failure(it) }

                        val draftApp = StoreApp(
                            id = appId,
                            name = title,
                            tagline = if (requiresTsx) {
                                "Sent from Laptop · ${inspected.fileCount} files"
                            } else {
                                "Offline bundle from Laptop · ${inspected.fileCount} files"
                            },
                            packageName = inspected.packageName,
                            appType = AppType.WEB_GAME_URL,
                            isGame = true,
                            category = chosenCategory,
                            description = chosenDesc,
                            whatsNew = "Uploaded wirelessly from laptop (${payload.fileName})",
                            versionName = "1.0.0",
                            versionCode = 1L,
                            sizeBytes = record.sizeBytes,
                            webUrl = record.webUrl,
                            sha256Hash = record.sha256Hash,
                            iconUrl = encodedIcon,
                            usesAi = inspected.usesAi,
                            needsInternet = requiresTsx || inspected.usesAi,
                            playerMode = "single",
                            controls = listOf("touch"),
                            sourceAccountId = accId,
                            sourceAccountLabel = accLabel,
                            sourceAccountEmail = accEmail,
                            sourceLink = record.webUrl,
                            embeddable = true,
                        )
                        val saved = saveListingWithSafetyScan(draftApp, existingAppId = appId, publishImmediately = payload.publishNow)
                        if (saved == null) {
                            WebGameDownloader.deleteOfflineBundle(appContext, appId)
                            return Result.failure(IllegalStateException(_statusBanner.value ?: "Could not save ZIP game."))
                        }
                        _offlineWebDownloads.update { it + (saved.id to record) }
                        repository.recordVerifiedDownload(saved, record.sha256Hash)
                        _lastRemoteUploadedApp.value = saved
                        val live = saved.status == AppStatus.APPROVED
                        Result.success(
                            LaptopUploadResult(
                                appId = saved.id,
                                name = saved.name,
                                kind = if (requiresTsx) "AI Studio ZIP (React/TSX)" else "Offline ZIP",
                                isLive = live,
                                summary = if (live) "Published '${saved.name}' live in Mike Vault!" else "Saved '${saved.name}' as Draft in My Apps!",
                            )
                        )
                    } finally {
                        tempZip.delete()
                    }
                }

                fileBytes != null && lowerFileName.endsWith(".apk") -> {
                    val tempApk = File(appContext.cacheDir, "laptop_drop_${UUID.randomUUID()}.apk")
                    val appId = "apk_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                    try {
                        tempApk.writeBytes(fileBytes)
                        val meta = ApkInspectorAndInstaller.inspectApkFile(appContext, tempApk)
                            .getOrElse { return Result.failure(it) }
                        val cachedFile = ApkInspectorAndInstaller.cacheApkFile(appContext, appId, tempApk)
                            .getOrElse { return Result.failure(it) }

                        val title = payload.title.trim().ifBlank {
                            StudioImporter.prettifyFileName(payload.fileName, fallback = meta.packageName.substringAfterLast('.').ifBlank { "Android Game" })
                        }
                        val chosenCategory = payload.category.trim().ifBlank {
                            StudioImporter.inferGenre("$title ${payload.fileName}", isGame = true)
                        }
                        val chosenDesc = payload.description.trim().ifBlank {
                            "Android APK uploaded from laptop (${meta.packageName} v${meta.versionName})."
                        }
                        val draftApp = StoreApp(
                            id = appId,
                            name = title,
                            tagline = "Laptop APK · ${ApkInspectorAndInstaller.formatBytes(meta.sizeBytes)}",
                            packageName = meta.packageName,
                            appType = AppType.ANDROID_GAME_APK,
                            isGame = true,
                            category = chosenCategory,
                            description = chosenDesc,
                            whatsNew = "Uploaded from laptop (${payload.fileName})",
                            versionName = meta.versionName,
                            versionCode = meta.versionCode,
                            sizeBytes = cachedFile.length(),
                            sha256Hash = meta.sha256Hash,
                            iconUrl = encodedIcon,
                            permissions = meta.permissions,
                            usesAi = false,
                            needsInternet = true,
                            playerMode = "single",
                            controls = listOf("touch"),
                            sourceAccountId = accId,
                            sourceAccountLabel = accLabel,
                            sourceAccountEmail = accEmail,
                            embeddable = false,
                        )
                        val saved = saveListingWithSafetyScan(draftApp, existingAppId = appId, publishImmediately = payload.publishNow)
                        if (saved == null) {
                            ApkInspectorAndInstaller.clearDownloadCache(appContext, appId)
                            return Result.failure(IllegalStateException(_statusBanner.value ?: "Could not save APK."))
                        }
                        _installRefreshTick.update { it + 1 }
                        _lastRemoteUploadedApp.value = saved
                        val live = saved.status == AppStatus.APPROVED
                        Result.success(
                            LaptopUploadResult(
                                appId = saved.id,
                                name = saved.name,
                                kind = "Android APK",
                                isLive = live,
                                summary = if (live) "Published APK '${saved.name}' live in Mike Vault!" else "Saved APK '${saved.name}' as Draft — tap Install in My Apps!",
                            )
                        )
                    } finally {
                        tempApk.delete()
                    }
                }

                (fileBytes != null) || payload.sourceCode.isNotBlank() -> {
                    val rawCode = fileBytes?.toString(Charsets.UTF_8) ?: payload.sourceCode
                    if (rawCode.isBlank()) {
                        return Result.failure(IllegalArgumentException("Uploaded file or code was empty."))
                    }
                    val appId = "local_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                    val isTsx = AiStudioZipImporter.looksLikeReactOrTsxCode(rawCode) ||
                        lowerFileName.endsWith(".tsx") || lowerFileName.endsWith(".jsx")
                    val info = StudioImporter.extractLocalHtmlInfo(rawCode, payload.fileName.ifBlank { if (isTsx) "App.tsx" else "game.html" })
                    val title = payload.title.trim().ifBlank {
                        if (isTsx) AiStudioZipImporter.extractTitleFromTsxCode(rawCode, fallback = info.title) else info.title
                    }
                    val chosenCategory = payload.category.trim().ifBlank { info.category }
                    val chosenDesc = payload.description.trim().ifBlank {
                        if (isTsx) "React/TSX game sent wirelessly from laptop." else info.description
                    }

                    val bundleResult = if (isTsx) {
                        AiStudioZipImporter.savePastedReactOrTsxGame(appContext, appId, title, rawCode, "1.0.0", 1L)
                    } else {
                        WebGameDownloader.saveLocalHtmlGame(appContext, appId, title, rawCode, "1.0.0", 1L)
                    }
                    val record = bundleResult.getOrElse { return Result.failure(it) }
                    val draftApp = StoreApp(
                        id = appId,
                        name = title,
                        tagline = if (isTsx) "React/TSX game from Laptop" else "Offline HTML game from Laptop",
                        packageName = info.packageName,
                        appType = AppType.WEB_GAME_URL,
                        isGame = true,
                        category = chosenCategory,
                        description = chosenDesc,
                        whatsNew = "Sent wirelessly from laptop",
                        versionName = "1.0.0",
                        versionCode = 1L,
                        sizeBytes = record.sizeBytes,
                        webUrl = record.webUrl,
                        sha256Hash = record.sha256Hash,
                        iconUrl = encodedIcon,
                        usesAi = info.usesAi,
                        needsInternet = isTsx || info.usesAi,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = accId,
                        sourceAccountLabel = accLabel,
                        sourceAccountEmail = accEmail,
                        sourceLink = record.webUrl,
                        embeddable = true,
                    )
                    val saved = saveListingWithSafetyScan(draftApp, existingAppId = appId, publishImmediately = payload.publishNow)
                    if (saved == null) {
                        WebGameDownloader.deleteOfflineBundle(appContext, appId)
                        return Result.failure(IllegalStateException(_statusBanner.value ?: "Could not save uploaded code."))
                    }
                    _offlineWebDownloads.update { it + (saved.id to record) }
                    repository.recordVerifiedDownload(saved, record.sha256Hash)
                    _lastRemoteUploadedApp.value = saved
                    val live = saved.status == AppStatus.APPROVED
                    Result.success(
                        LaptopUploadResult(
                            appId = saved.id,
                            name = saved.name,
                            kind = if (isTsx) "React/TSX Code" else "Offline HTML",
                            isLive = live,
                            summary = if (live) "Published '${saved.name}' live in Mike Vault!" else "Saved '${saved.name}' as Draft in My Apps!",
                        )
                    )
                }

                payload.sourceUrl.isNotBlank() -> {
                    val cleanLink = StudioImporter.extractNormalizedLink(payload.sourceUrl)
                    val detected = StudioImporter.detectLinkType(cleanLink)
                    if (detected == DetectedSourceType.UNKNOWN) {
                        return Result.failure(IllegalArgumentException("Enter a Google AI Studio link, Cloud Run HTTPS URL, .apk URL, or GitHub owner/repo."))
                    }
                    val draft = when (detected) {
                        DetectedSourceType.WEB_CLOUD_RUN -> StudioImporter.importFromWebUrl(cleanLink).getOrNull()
                            ?: StudioImporter.parseHtmlMetadata(cleanLink, "", embeddable = true, httpStatus = 200)
                        DetectedSourceType.GITHUB_REPO -> {
                            val slug = StudioImporter.parseGitHubRepoSlug(cleanLink) ?: cleanLink
                            StudioImporter.importFromGitHubRepo(appContext, slug, verifyApkAsset = true).getOrNull()
                                ?: StudioImporter.parseGitHubJsonMetadata(slug, null, null, null)
                        }
                        DetectedSourceType.DIRECT_APK_URL -> StudioImporter.importFromDirectApkUrl(appContext, cleanLink)
                            .getOrElse { return Result.failure(it) }
                        DetectedSourceType.UNKNOWN -> return Result.failure(IllegalArgumentException("Unsupported URL format."))
                    }
                    val title = payload.title.trim().ifBlank { draft.name }
                    val chosenCategory = payload.category.trim().ifBlank { draft.category }
                    val chosenDesc = payload.description.trim().ifBlank { draft.description }
                    val draftApp = StoreApp(
                        name = title,
                        tagline = draft.tagline,
                        packageName = draft.packageName,
                        appType = draft.appType,
                        isGame = draft.isGame,
                        category = chosenCategory,
                        description = chosenDesc,
                        whatsNew = "Sent from laptop browser",
                        versionName = draft.versionName,
                        versionCode = draft.versionCode,
                        sizeBytes = draft.sizeBytes,
                        apkUrl = draft.apkUrl,
                        webUrl = draft.webUrl,
                        sha256Hash = draft.sha256Hash,
                        iconUrl = encodedIcon.ifBlank { draft.iconUrl },
                        permissions = draft.permissions,
                        githubRepo = draft.githubRepo,
                        usesAi = draft.usesAi,
                        needsInternet = draft.needsInternet,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = accId,
                        sourceAccountLabel = accLabel,
                        sourceAccountEmail = accEmail,
                        sourceLink = draft.sourceLink.ifBlank { cleanLink },
                        embeddable = draft.embeddable,
                    )
                    val saved = saveListingWithSafetyScan(draftApp, existingAppId = null, publishImmediately = payload.publishNow)
                        ?: return Result.failure(IllegalStateException(_statusBanner.value ?: "Could not save link."))
                    _lastRemoteUploadedApp.value = saved
                    val live = saved.status == AppStatus.APPROVED
                    Result.success(
                        LaptopUploadResult(
                            appId = saved.id,
                            name = saved.name,
                            kind = "AI Studio / Web Link",
                            isLive = live,
                            summary = if (live) "Published '${saved.name}' live in Mike Vault!" else "Saved '${saved.name}' as Draft in My Apps!",
                        )
                    )
                }

                else -> Result.failure(IllegalArgumentException("Choose a file, paste code, or enter a URL first."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun quickSendLinkAsPending(
        account: ConnectedAccount,
        rawLink: String,
        onComplete: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val detected = StudioImporter.detectLinkType(rawLink)
                if (detected == DetectedSourceType.UNKNOWN) {
                    _statusBanner.value = "Paste a live https:// Cloud Run URL, direct .apk URL, or GitHub repo link."
                    return@launch
                }

                val fetchedDraft = when (detected) {
                    DetectedSourceType.WEB_CLOUD_RUN -> StudioImporter.importFromWebUrl(rawLink).getOrNull()
                        ?: StudioImporter.parseHtmlMetadata(
                            baseUrl = rawLink.trim(),
                            html = "",
                            embeddable = true,
                            httpStatus = 200,
                        )
                    DetectedSourceType.GITHUB_REPO -> {
                        val slug = StudioImporter.parseGitHubRepoSlug(rawLink) ?: rawLink.trim()
                        StudioImporter.importFromGitHubRepo(appContext, slug, verifyApkAsset = true).getOrNull()
                            ?: StudioImporter.parseGitHubJsonMetadata(slug, null, null, null)
                    }
                    DetectedSourceType.DIRECT_APK_URL -> {
                        StudioImporter.importFromDirectApkUrl(appContext, rawLink).getOrNull()
                    }
                    DetectedSourceType.UNKNOWN -> null
                } ?: return@launch

                val appToSubmit = StoreApp(
                    name = fetchedDraft.name,
                    tagline = fetchedDraft.tagline,
                    packageName = fetchedDraft.packageName,
                    appType = fetchedDraft.appType,
                    isGame = fetchedDraft.isGame,
                    category = fetchedDraft.category,
                    description = fetchedDraft.description,
                    whatsNew = fetchedDraft.whatsNew,
                    versionName = fetchedDraft.versionName,
                    versionCode = fetchedDraft.versionCode,
                    sizeBytes = fetchedDraft.sizeBytes,
                    apkUrl = fetchedDraft.apkUrl,
                    webUrl = fetchedDraft.webUrl,
                    sha256Hash = fetchedDraft.sha256Hash,
                    iconUrl = fetchedDraft.iconUrl,
                    permissions = fetchedDraft.permissions,
                    githubRepo = fetchedDraft.githubRepo,
                    usesAi = fetchedDraft.usesAi,
                    needsInternet = fetchedDraft.needsInternet,
                    playerMode = "single",
                    controls = listOf("touch"),
                    sourceAccountId = account.id,
                    sourceAccountLabel = account.label,
                    sourceAccountEmail = account.googleEmail,
                    sourceLink = fetchedDraft.sourceLink,
                    embeddable = fetchedDraft.embeddable,
                )

                publishAppWithSafetyScan(appToSubmit, existingAppId = null, onComplete = onComplete)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Quick send failed"
                _isBusy.value = false
            }
        }
    }

    // Step 4: Repeat sending — re-import remembered link + account, update same listing cleanly
    fun sendNewVersionFromSource(
        existingApp: StoreApp,
        whatsNewNote: String,
        onComplete: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val rememberedLink = existingApp.sourceLink
                    .ifBlank { existingApp.webUrl }
                    .ifBlank { existingApp.githubRepo }
                if (rememberedLink.isBlank()) {
                    _statusBanner.value = "No remembered link found for ${existingApp.name}. Use Publish Update instead."
                    return@launch
                }

                val detected = StudioImporter.detectLinkType(rememberedLink)
                val nextCode = existingApp.versionCode + 1L
                val bumpedName = bumpVersionLabel(existingApp.versionName)
                val cleanedNote = whatsNewNote.trim().ifBlank { "Updated release v$bumpedName" }

                val updatedDraft = when (detected) {
                    DetectedSourceType.GITHUB_REPO -> {
                        val importedRes = StudioImporter.importFromGitHubRepo(appContext, rememberedLink, verifyApkAsset = true)
                        val imported = importedRes.getOrElse { err ->
                            _statusBanner.value = err.localizedMessage ?: "Failed to refresh GitHub release"
                            return@launch
                        }
                        if (imported.apkUrl.isNotBlank() && imported.sha256Hash.isBlank()) {
                            val verified = StudioImporter.downloadAndInspectRemoteApk(
                                context = appContext,
                                apkUrl = imported.apkUrl,
                                expectedPackageName = existingApp.packageName.ifBlank { null },
                                minVersionCode = existingApp.versionCode,
                            )
                            val meta = verified.getOrElse { err ->
                                _statusBanner.value = err.localizedMessage ?: "APK verification failed"
                                return@launch
                            }
                            existingApp.copy(
                                apkUrl = imported.apkUrl,
                                sha256Hash = meta.sha256Hash,
                                sizeBytes = meta.sizeBytes,
                                permissions = meta.permissions,
                                versionCode = meta.versionCode.coerceAtLeast(nextCode),
                                versionName = meta.versionName.ifBlank { bumpedName },
                                whatsNew = cleanedNote.ifBlank { imported.whatsNew },
                                sourceLink = imported.sourceLink,
                            )
                        } else {
                            existingApp.copy(
                                apkUrl = imported.apkUrl.ifBlank { existingApp.apkUrl },
                                sha256Hash = imported.sha256Hash.ifBlank { existingApp.sha256Hash },
                                sizeBytes = if (imported.sizeBytes > 0) imported.sizeBytes else existingApp.sizeBytes,
                                permissions = imported.permissions.ifEmpty { existingApp.permissions },
                                versionCode = maxOf(nextCode, imported.versionCode),
                                versionName = if (imported.versionCode > existingApp.versionCode) imported.versionName else bumpedName,
                                whatsNew = cleanedNote,
                                sourceLink = imported.sourceLink,
                            )
                        }
                    }
                    DetectedSourceType.DIRECT_APK_URL -> {
                        val verified = StudioImporter.downloadAndInspectRemoteApk(
                            context = appContext,
                            apkUrl = rememberedLink,
                            expectedPackageName = existingApp.packageName.ifBlank { null },
                            minVersionCode = existingApp.versionCode,
                        )
                        val meta = verified.getOrElse { err ->
                            _statusBanner.value = err.localizedMessage ?: "APK verification failed"
                            return@launch
                        }
                        existingApp.copy(
                            apkUrl = rememberedLink,
                            sha256Hash = meta.sha256Hash,
                            sizeBytes = meta.sizeBytes,
                            permissions = meta.permissions,
                            versionCode = meta.versionCode.coerceAtLeast(nextCode),
                            versionName = meta.versionName.ifBlank { bumpedName },
                            whatsNew = cleanedNote,
                            sourceLink = rememberedLink,
                        )
                    }
                    DetectedSourceType.WEB_CLOUD_RUN -> {
                        val imported = StudioImporter.importFromWebUrl(rememberedLink).getOrNull()
                        existingApp.copy(
                            webUrl = imported?.webUrl?.ifBlank { existingApp.webUrl } ?: existingApp.webUrl,
                            sizeBytes = imported?.sizeBytes?.takeIf { it > 0L } ?: existingApp.sizeBytes,
                            embeddable = imported?.embeddable ?: existingApp.embeddable,
                            versionCode = nextCode,
                            versionName = bumpedName,
                            whatsNew = cleanedNote,
                            sourceLink = rememberedLink,
                        )
                    }
                    else -> existingApp.copy(
                        versionCode = nextCode,
                        versionName = bumpedName,
                        whatsNew = cleanedNote,
                    )
                }

                publishAppWithSafetyScan(updatedDraft, existingAppId = existingApp.id, onComplete = onComplete)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to send new version"
                _isBusy.value = false
            }
        }
    }

    // Step 5: One-click GitHub Release APK verification & pending version creation for a connected account
    fun syncLatestGitHubReleaseForAccount(
        account: ConnectedAccount,
        onComplete: () -> Unit = {},
    ) {
        val repo = account.githubRepo.trim()
        if (repo.isBlank()) {
            _statusBanner.value = "Link a GitHub repository to '${account.label}' first."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val imported = StudioImporter.importFromGitHubRepo(appContext, repo, verifyApkAsset = true)
                    .getOrElse { err ->
                        _statusBanner.value = err.localizedMessage ?: "Could not check GitHub releases for $repo"
                        return@launch
                    }
                if (imported.apkUrl.isBlank()) {
                    _statusBanner.value = "No .apk asset found in the latest GitHub Release of $repo."
                    return@launch
                }

                val existingList = (developerApps.value as? UiState.Success)?.data.orEmpty()
                val matchedExisting = existingList.firstOrNull {
                    it.githubRepo.equals(imported.githubRepo, ignoreCase = true) ||
                        (imported.packageName.isNotBlank() && it.packageName == imported.packageName)
                }

                if (matchedExisting != null && imported.versionCode <= matchedExisting.versionCode) {
                    _statusBanner.value = "Latest GitHub Release (v${imported.versionName}, code ${imported.versionCode}) is not newer than v${matchedExisting.versionName} (${matchedExisting.versionCode})."
                    return@launch
                }
                if (matchedExisting != null && matchedExisting.packageName.isNotBlank() &&
                    imported.packageName.isNotBlank() &&
                    matchedExisting.packageName != imported.packageName
                ) {
                    _statusBanner.value = "Rejected APK: package '${imported.packageName}' does not match '${matchedExisting.packageName}'."
                    return@launch
                }

                val appPayload = (matchedExisting ?: StoreApp()).copy(
                    id = matchedExisting?.id.orEmpty(),
                    name = matchedExisting?.name?.ifBlank { imported.name } ?: imported.name,
                    tagline = matchedExisting?.tagline?.ifBlank { imported.tagline } ?: imported.tagline,
                    description = matchedExisting?.description?.ifBlank { imported.description } ?: imported.description,
                    category = matchedExisting?.category?.ifBlank { imported.category } ?: imported.category,
                    packageName = imported.packageName,
                    appType = AppType.ANDROID_GAME_APK,
                    isGame = true,
                    versionName = imported.versionName,
                    versionCode = imported.versionCode,
                    sizeBytes = imported.sizeBytes,
                    apkUrl = imported.apkUrl,
                    webUrl = "",
                    sha256Hash = imported.sha256Hash,
                    iconUrl = matchedExisting?.iconUrl?.ifBlank { imported.iconUrl } ?: imported.iconUrl,
                    permissions = imported.permissions,
                    githubRepo = imported.githubRepo,
                    whatsNew = imported.whatsNew,
                    usesAi = matchedExisting?.usesAi ?: imported.usesAi,
                    needsInternet = matchedExisting?.needsInternet ?: true,
                    sourceAccountId = account.id,
                    sourceAccountLabel = account.label,
                    sourceAccountEmail = account.googleEmail,
                    sourceLink = imported.sourceLink,
                    embeddable = false,
                )

                publishAppWithSafetyScan(appPayload, existingAppId = matchedExisting?.id, onComplete = onComplete)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "GitHub release sync failed"
                _isBusy.value = false
            }
        }
    }

    // Step 6: "Test my game" — opens pending game strictly for its developer or Admin without public exposure
    fun testPendingApp(
        app: StoreApp,
        onOpenWebViewer: (StoreApp) -> Unit,
        onNeedsInstallPermission: (StoreApp) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                if (app.isWebApp()) {
                    if (!app.webUrl.startsWith("https://", ignoreCase = true)) {
                        _statusBanner.value = "Cannot test: Web URL must start with https://."
                        return@launch
                    }
                    onOpenWebViewer(app)
                } else {
                    val installed = getInstalledStateForApp(app)
                    val hasCachedApk = ApkInspectorAndInstaller.getDownloadedApkFile(appContext, app.id) != null
                    if (installed != null && !installed.hasUpdate) {
                        if (!ApkInspectorAndInstaller.launchInstalledApp(appContext, app.packageName)) {
                            _statusBanner.value = "Installed build could not launch (${app.packageName})."
                        }
                    } else if (!hasCachedApk && app.apkUrl.isBlank()) {
                        _statusBanner.value = "No APK URL attached yet to install for testing."
                    } else if (!ApkInspectorAndInstaller.canRequestPackageInstalls(appContext)) {
                        onNeedsInstallPermission(app)
                    } else if (hasCachedApk) {
                        installCachedApk(app)
                    } else {
                        startOrResumeApkDownload(app)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to launch test game"
            }
        }
    }

    private fun bumpVersionLabel(current: String): String {
        val parts = current.trim().removePrefix("v").split(".").toMutableList()
        val last = parts.lastOrNull()?.toIntOrNull()
        return if (last != null) {
            parts[parts.lastIndex] = (last + 1).toString()
            parts.joinToString(".")
        } else {
            "${current.ifBlank { "1.0" }}.1"
        }
    }

    fun revokeToken(tokenId: String) {
        viewModelScope.launch {
            try {
                repository.revokeDeveloperToken(tokenId)
                    .onSuccess { _statusBanner.value = "Token revoked" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Revoke failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Revoke failed"
            }
        }
    }

    fun linkRepo(tokenId: String, repo: String) {
        viewModelScope.launch {
            try {
                repository.linkGithubRepoToToken(tokenId, repo)
                    .onSuccess { _statusBanner.value = "GitHub repo linked" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to link repo" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to link repo"
            }
        }
    }

    fun testWebUrl(url: String) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                _linkCheckResult.value = ApkInspectorAndInstaller.checkWebUrl(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "URL test failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    suspend fun inspectPickedApk(uri: Uri): Result<ParsedApkMetadata> =
        ApkInspectorAndInstaller.inspectPickedApk(appContext, uri)

    suspend fun draftListingWithAi(
        name: String,
        packageName: String,
        appType: String,
        isGame: Boolean,
        permissions: List<String>,
        notes: String,
    ): Result<AiListingDraft> =
        aiRepository.draftAppListing(name, packageName, appType, isGame, permissions, notes)

    fun setAiArtworkStyle(style: AiArtworkStyle) {
        _aiArtworkStyle.value = style
    }

    fun clearAiIconStudioError() {
        val brief = _aiArtBrief.value
        _aiIconStudioState.value = if (brief != null) AiIconStudioState.Ready(brief) else AiIconStudioState.Idle
    }

    fun pickAndGenerateAiIcon(
        name: String,
        category: String,
        isGame: Boolean,
        description: String,
        extraNote: String = "",
        style: AiArtworkStyle = _aiArtworkStyle.value,
        onIconApplied: (String) -> Unit,
    ) {
        aiArtJob?.cancel()
        aiArtJob = viewModelScope.launch {
            try {
                _aiIconStudioState.value = AiIconStudioState.Loading(
                    "AI Art Director analyzing description & picking visual concepts..."
                )
                val brief = aiRepository.suggestIconAndLogoConcepts(
                    name = name,
                    category = category,
                    isGame = isGame,
                    description = description,
                    preferredStyle = style,
                ).getOrElse { err ->
                    _aiIconStudioState.value = AiIconStudioState.Error(
                        err.localizedMessage ?: "AI art direction failed."
                    )
                    return@launch
                }
                _aiArtBrief.value = brief

                val primaryConcept = brief.concepts.firstOrNull { it.kind == AiAssetKind.APP_ICON }
                    ?: brief.concepts.firstOrNull()
                _aiIconStudioState.value = AiIconStudioState.Loading(
                    "Generating high-res ${brief.recommendedStyleLabel} icon (may take 30–60s)..."
                )
                val bitmap = aiRepository.generateIconOrLogoImage(
                    kind = AiAssetKind.APP_ICON,
                    style = style,
                    gameName = name,
                    category = category,
                    gameDescription = description,
                    conceptPrompt = primaryConcept?.imagePrompt,
                    extraNote = extraNote,
                ).getOrElse { err ->
                    _aiIconStudioState.value = AiIconStudioState.Error(
                        err.localizedMessage ?: "AI image generation failed."
                    )
                    return@launch
                }

                val dataUrl = ImageEncodingHelper.encodeBitmapAsIconDataUrl(bitmap).getOrElse { err ->
                    _aiIconStudioState.value = AiIconStudioState.Error(
                        err.localizedMessage ?: "Could not encode generated icon."
                    )
                    return@launch
                }

                val asset = GeneratedAiAsset(
                    id = "ai_${System.currentTimeMillis()}",
                    kind = AiAssetKind.APP_ICON,
                    style = style,
                    title = primaryConcept?.title ?: "${name.ifBlank { "Game" }} Icon",
                    promptUsed = primaryConcept?.imagePrompt ?: description,
                    bitmap = bitmap,
                    dataUrl = dataUrl,
                )
                _generatedAiAssets.update { (listOf(asset) + it).take(8) }
                _aiIconStudioState.value = AiIconStudioState.Ready(brief)
                onIconApplied(dataUrl)
                _statusBanner.value = "AI created & applied '${asset.title}'!"
            } catch (e: CancellationException) {
                clearAiIconStudioError()
                throw e
            } catch (e: Exception) {
                Log.e("VaultVM", "pickAndGenerateAiIcon failed", e)
                _aiIconStudioState.value = AiIconStudioState.Error(
                    e.localizedMessage ?: "AI icon generation failed."
                )
            }
        }
    }

    fun generateSpecificAiAsset(
        kind: AiAssetKind,
        name: String,
        category: String,
        description: String,
        style: AiArtworkStyle = _aiArtworkStyle.value,
        concept: AiArtConcept? = null,
        extraNote: String = "",
        remixBase: GeneratedAiAsset? = null,
        onApplied: (String) -> Unit,
    ) {
        aiArtJob?.cancel()
        aiArtJob = viewModelScope.launch {
            try {
                val actionLabel = if (remixBase != null) "Refining ${remixBase.title}" else "Generating ${kind.label}"
                _aiIconStudioState.value = AiIconStudioState.Loading("$actionLabel with Gemini Image (may take 30–60s)...")

                val bitmap = aiRepository.generateIconOrLogoImage(
                    kind = kind,
                    style = style,
                    gameName = name,
                    category = category,
                    gameDescription = description,
                    conceptPrompt = concept?.imagePrompt,
                    extraNote = extraNote,
                    baseBitmap = remixBase?.bitmap,
                ).getOrElse { err ->
                    _aiIconStudioState.value = AiIconStudioState.Error(
                        err.localizedMessage ?: "AI image generation failed."
                    )
                    return@launch
                }

                val encodedRes = if (kind == AiAssetKind.STORE_BANNER) {
                    ImageEncodingHelper.encodeBitmapAsScreenshotDataUrl(bitmap)
                } else {
                    ImageEncodingHelper.encodeBitmapAsIconDataUrl(bitmap)
                }
                val dataUrl = encodedRes.getOrElse { err ->
                    _aiIconStudioState.value = AiIconStudioState.Error(
                        err.localizedMessage ?: "Could not encode generated artwork."
                    )
                    return@launch
                }

                val asset = GeneratedAiAsset(
                    id = "ai_${System.currentTimeMillis()}",
                    kind = kind,
                    style = style,
                    title = concept?.title ?: remixBase?.title?.let { "$it Remix" } ?: "${name.ifBlank { "Game" }} ${kind.label}",
                    promptUsed = concept?.imagePrompt ?: extraNote.ifBlank { description },
                    bitmap = bitmap,
                    dataUrl = dataUrl,
                )
                _generatedAiAssets.update { (listOf(asset) + it).take(8) }
                _aiIconStudioState.value = AiIconStudioState.Ready(_aiArtBrief.value)
                onApplied(dataUrl)
                _statusBanner.value = "AI ${kind.label} ready!"
            } catch (e: CancellationException) {
                clearAiIconStudioError()
                throw e
            } catch (e: Exception) {
                Log.e("VaultVM", "generateSpecificAiAsset failed", e)
                _aiIconStudioState.value = AiIconStudioState.Error(
                    e.localizedMessage ?: "AI artwork generation failed."
                )
            }
        }
    }

    fun applyAiAssetAsTarget(
        asset: GeneratedAiAsset,
        asIcon: Boolean,
        onEncoded: (String) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val res = if (asIcon) {
                    ImageEncodingHelper.encodeBitmapAsIconDataUrl(asset.bitmap)
                } else {
                    ImageEncodingHelper.encodeBitmapAsScreenshotDataUrl(asset.bitmap)
                }
                res.onSuccess { dataUrl ->
                    onEncoded(dataUrl)
                    _statusBanner.value = if (asIcon) {
                        "Applied '${asset.title}' as Game Icon!"
                    } else {
                        "Added '${asset.title}' to Store Screenshots!"
                    }
                }.onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to apply artwork"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to apply artwork"
            }
        }
    }

    fun publishAppWithSafetyScan(
        draftApp: StoreApp,
        existingAppId: String?,
        publishImmediately: Boolean = false,
        onSavedApp: (StoreApp) -> Unit = {},
        onComplete: () -> Unit,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val saved = saveListingWithSafetyScan(
                    draftApp = draftApp,
                    existingAppId = existingAppId,
                    publishImmediately = publishImmediately,
                )
                if (saved != null) {
                    onSavedApp(saved)
                    onComplete()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Submission failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    private suspend fun saveListingWithSafetyScan(
        draftApp: StoreApp,
        existingAppId: String?,
        publishImmediately: Boolean,
    ): StoreApp? {
        if (draftApp.isWebApp() && !draftApp.webUrl.startsWith("https://", ignoreCase = true)) {
            _statusBanner.value = "Web apps/games must use a valid https:// URL."
            return null
        }
        val scanResult = aiRepository.analyzeAppSafety(
            name = draftApp.name,
            packageName = draftApp.packageName,
            appType = draftApp.appType,
            permissions = draftApp.permissions,
            description = draftApp.description,
            webUrl = draftApp.webUrl,
        )
        val (riskLabel, riskSummary) = scanResult.getOrElse {
            "Review Recommended" to "AI scan skipped offline; ready for manual check."
        }
        val canAutoApprove = publishImmediately && (userProfile.value as? UiState.Success)?.data?.isAdmin() == true
        val finalStatus = if (canAutoApprove) AppStatus.APPROVED else AppStatus.PENDING
        val enriched = draftApp.copy(
            status = finalStatus,
            aiSafetyRiskLabel = riskLabel,
            aiSafetySummary = riskSummary,
        )
        return repository.submitAppOrVersion(enriched, existingAppId, forcePending = !canAutoApprove)
            .fold(
                onSuccess = { savedId ->
                    _statusBanner.value = if (canAutoApprove) {
                        "Published '${enriched.name}' live to Mike Vault!"
                    } else {
                        "Saved '${enriched.name}' as Pending (AI Safety: $riskLabel)."
                    }
                    enriched.copy(id = savedId)
                },
                onFailure = { err ->
                    _statusBanner.value = err.localizedMessage ?: "Submission failed"
                    null
                },
            )
    }

    // Admin Actions
    fun adminApprove(appId: String) {
        viewModelScope.launch {
            try {
                repository.adminSetAppStatus(appId, AppStatus.APPROVED)
                    .onSuccess { _statusBanner.value = "App approved and live in store." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Approval failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Approval failed"
            }
        }
    }

    fun adminReject(appId: String) {
        viewModelScope.launch {
            try {
                repository.adminSetAppStatus(appId, AppStatus.REJECTED)
                    .onSuccess { _statusBanner.value = "App rejected." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Rejection failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Rejection failed"
            }
        }
    }

    fun adminRemove(appId: String) {
        viewModelScope.launch {
            try {
                repository.adminSetAppStatus(appId, AppStatus.REMOVED)
                    .onSuccess { _statusBanner.value = "App removed from store." }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Removal failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Removal failed"
            }
        }
    }

    fun adminToggleFeatured(app: StoreApp) {
        viewModelScope.launch {
            try {
                repository.adminSetAppStatus(app.id, app.status, featured = !app.isFeatured)
                    .onSuccess { _statusBanner.value = if (!app.isFeatured) "Marked as Featured" else "Removed from Featured" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Update failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Update failed"
            }
        }
    }

    fun adminBanUser(userId: String, banned: Boolean) {
        viewModelScope.launch {
            try {
                repository.adminBanDeveloper(userId, banned)
                    .onSuccess { _statusBanner.value = if (banned) "Developer banned" else "Ban lifted" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "User update failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "User update failed"
            }
        }
    }

    fun adminResolveReport(reportId: String, status: String) {
        viewModelScope.launch {
            try {
                repository.adminResolveReport(reportId, status)
                    .onSuccess { _statusBanner.value = "Report marked $status" }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Report update failed" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Report update failed"
            }
        }
    }

    fun adminRunWebHealthCheck() {
        val apps = (adminApps.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _isBusy.value = true
            try {
                var hiddenCount = 0
                for (app in apps) {
                    if (
                        app.isWebApp() &&
                        app.status == AppStatus.APPROVED &&
                        !WebGameDownloader.isLocalBundleUrl(app.webUrl) &&
                        !StudioImporter.isAiStudioPreviewUrl(app.webUrl)
                    ) {
                        val check = ApkInspectorAndInstaller.checkWebUrl(app.webUrl)
                        if (!check.reachable) {
                            repository.adminSetAppStatus(app.id, AppStatus.BROKEN_HIDDEN)
                            hiddenCount++
                        }
                    }
                }
                _statusBanner.value = "Web health sweep complete: $hiddenCount broken app(s) auto-hidden."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Web health check failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            try {
                repository.markNotificationRead(id)
            } catch (_: Exception) {}
        }
    }

    private fun unwrapError(error: Throwable): String {
        val firestoreErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreErr == null && error is CancellationException) throw error
        val root = firestoreErr ?: error
        Log.w("VaultVM", "Stream error", root)
        return root.localizedMessage ?: "Data sync failed"
    }

    private fun checkCurrentlyOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun observeNetworkOnline(context: Context): Flow<Boolean> = callbackFlow {
        val cm = try {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (_: Exception) {
            null
        }
        if (cm == null) {
            trySend(true)
            close()
            return@callbackFlow
        }
        trySend(checkCurrentlyOnline(context))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(checkCurrentlyOnline(context))
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            trySend(true)
        }
        awaitClose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
    }

    override fun onCleared() {
        laptopBridgeServer.stop()
        super.onCleared()
    }

    companion object {
        fun factory(currentUserId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val app = checkNotNull(extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) as Application
                    val dbId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(dbId)
                    val localStore = LocalVaultRepository(VaultDatabase.getInstance(app.applicationContext))
                    return VaultViewModel(
                        appContext = app.applicationContext,
                        repository = StoreRepository(db, localStore),
                        aiRepository = VaultAiRepository(),
                        preferencesManager = PreferencesManager(app.applicationContext),
                        currentUserId = currentUserId,
                    ) as T
                }
            }
    }
}
