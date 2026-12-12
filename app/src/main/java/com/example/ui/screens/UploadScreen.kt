package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppType
import com.example.data.model.ConnectedAccount
import com.example.data.model.StoreApp
import com.example.data.model.UiState
import com.example.ui.components.AiIconLogoStudioPanel
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.ConsoleInfoCallout
import com.example.ui.components.ConsoleStatusPill
import com.example.ui.components.ConsoleSurfaceCard
import com.example.ui.components.GameOrAppToggle
import com.example.ui.components.LaptopTransferPanel
import com.example.ui.components.UnifiedSourcePickerCard
import com.example.ui.components.UploadChannel
import com.example.ui.components.UploadChannelSwitcher
import com.example.ui.components.UploadPickedFile
import com.example.ui.components.UploadSuccessCard
import com.example.ui.components.VaultStoredImage
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.AiStudioZipImporter
import com.example.util.ApkInspectorAndInstaller
import com.example.util.ClipboardImageOrUrl
import com.example.util.DetectedSourceType
import com.example.util.ImageEncodingHelper
import com.example.util.StudioImporter
import kotlinx.coroutines.launch

private val GAME_CATEGORIES = listOf("Arcade", "Action", "Puzzle", "Racing", "Strategy", "Simulation", "Casual")
private val APP_CATEGORIES = listOf("AI Tools", "Productivity", "Utilities", "Media", "Social", "Education", "Developer")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UploadScreen(
    viewModel: VaultViewModel,
    editingApp: StoreApp? = null,
    onCancelEdit: () -> Unit = {},
    onOpenAccountsTab: () -> Unit,
    onAfterUpload: () -> Unit,
    onOpenApp: (String) -> Unit,
    onPlayUploadedApp: (StoreApp) -> Unit,
    onScanQrCode: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val accounts by viewModel.connectedAccounts.collectAsStateWithLifecycle()
    val lastAccountId by viewModel.lastConnectedAccountId.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val importedDraft by viewModel.importedDraft.collectAsStateWithLifecycle()
    val incomingShareDraft by viewModel.incomingShareDraft.collectAsStateWithLifecycle()
    val laptopBridgeState by viewModel.laptopBridgeState.collectAsStateWithLifecycle()
    val lastRemoteUploadedApp by viewModel.lastRemoteUploadedApp.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val canPublishLive = (userProfileState as? UiState.Success)?.data?.isAdmin() == true

    var channel by remember { mutableStateOf(UploadChannel.THIS_PHONE) }
    var formIsGame by remember(editingApp?.id) { mutableStateOf(editingApp?.isGame ?: true) }
    var rawLink by remember(editingApp?.id) {
        mutableStateOf(
            editingApp?.let { it.webUrl.ifBlank { it.apkUrl.ifBlank { it.sourceLink.ifBlank { it.githubRepo } } } }.orEmpty()
        )
    }
    var pickedFile by remember(editingApp?.id) { mutableStateOf<UploadPickedFile?>(null) }
    var pickedApkUri by remember(editingApp?.id) { mutableStateOf<Uri?>(null) }
    var showCodeBox by remember { mutableStateOf(false) }
    var codeDraft by remember { mutableStateOf("") }
    var clipboardHint by remember { mutableStateOf<String?>(null) }

    var formName by remember(editingApp?.id) { mutableStateOf(editingApp?.name.orEmpty()) }
    var formCategory by remember(editingApp?.id) { mutableStateOf(editingApp?.category ?: "Arcade") }
    var formDescription by remember(editingApp?.id) { mutableStateOf(editingApp?.description.orEmpty()) }
    var formIconUrl by remember(editingApp?.id) { mutableStateOf(editingApp?.iconUrl.orEmpty()) }
    var formScreenshotUrls by remember(editingApp?.id) { mutableStateOf(editingApp?.screenshotUrls.orEmpty()) }
    var formPackageName by remember(editingApp?.id) { mutableStateOf(editingApp?.packageName.orEmpty()) }
    var formVersionName by remember(editingApp?.id) { mutableStateOf(editingApp?.versionName ?: "1.0.0") }
    var formVersionCode by remember(editingApp?.id) {
        mutableStateOf(editingApp?.let { (it.versionCode + 1L).toString() } ?: "1")
    }
    var formWhatsNew by remember(editingApp?.id) { mutableStateOf("") }
    var formUsesAi by remember(editingApp?.id) { mutableStateOf(editingApp?.usesAi ?: true) }
    var formNeedsInternet by remember(editingApp?.id) { mutableStateOf(editingApp?.needsInternet ?: true) }
    var publishLiveNow by remember { mutableStateOf(true) }
    var selectedAccountId by remember(editingApp?.id) { mutableStateOf(editingApp?.sourceAccountId.orEmpty()) }

    var showArtStudio by remember { mutableStateOf(false) }
    var showExtraDetails by remember { mutableStateOf(false) }
    var lastAutoFilledLink by remember { mutableStateOf("") }
    var lastUploadedApp by remember { mutableStateOf<StoreApp?>(null) }

    LaunchedEffect(Unit) {
        clipboardHint = ImageEncodingHelper.readClipboardLink(context)
    }

    LaunchedEffect(accounts, lastAccountId) {
        if (selectedAccountId.isBlank() || accounts.none { it.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.id == lastAccountId }?.id
                ?: accounts.firstOrNull()?.id.orEmpty()
        }
    }

    LaunchedEffect(lastRemoteUploadedApp) {
        val remote = lastRemoteUploadedApp ?: return@LaunchedEffect
        lastUploadedApp = remote
        viewModel.clearLastRemoteUploadedApp()
        listState.animateScrollToItem(0)
    }

    fun applyTextCode(fileName: String, content: String) {
        val isTsx = AiStudioZipImporter.looksLikeReactOrTsxCode(content)
        pickedApkUri = null
        pickedFile = if (content.isBlank()) null else UploadPickedFile.TextCode(fileName, content, isTsx)
        if (content.isNotBlank()) {
            if (isTsx) {
                val fallback = StudioImporter.prettifyFileName(fileName, fallback = if (formIsGame) "AI Studio Game" else "AI Studio App")
                val detected = AiStudioZipImporter.extractTitleFromTsxCode(content, fallback = fallback)
                if (formName.isBlank()) formName = detected
                if (formDescription.isBlank()) formDescription = "Interactive build imported directly from Google AI Studio."
                formCategory = StudioImporter.inferGenre("$detected ${content.take(500)}", isGame = formIsGame)
                if (formPackageName.isBlank()) {
                    formPackageName = "com.mikevault.local.${StudioImporter.sanitizePackageName(detected).substringAfterLast('.')}"
                }
            } else {
                val info = StudioImporter.extractLocalHtmlInfo(content, fileName)
                if (formName.isBlank()) formName = info.title
                if (formDescription.isBlank()) formDescription = info.description
                formCategory = info.category
                if (formPackageName.isBlank()) formPackageName = info.packageName
                formUsesAi = info.usesAi
            }
        }
    }

    fun handlePickedAnyUri(uri: Uri) {
        scope.launch {
            val (displayName, mime) = AiStudioZipImporter.getDisplayNameAndMime(context, uri)
            val isApk = displayName.lowercase().endsWith(".apk") ||
                mime.equals("application/vnd.android.package-archive", ignoreCase = true)

            when {
                isApk -> {
                    viewModel.inspectPickedApk(uri).fold(
                        onSuccess = { meta ->
                            pickedApkUri = uri
                            pickedFile = UploadPickedFile.ApkPackage(displayName, meta)
                            if (formName.isBlank()) {
                                formName = StudioImporter.prettifyFileName(
                                    rawFileName = displayName,
                                    fallback = meta.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifBlank { "Android App" },
                                )
                            }
                            formPackageName = meta.packageName
                            formVersionName = meta.versionName
                            formVersionCode = meta.versionCode.toString()
                            formCategory = StudioImporter.inferGenre("$formName $displayName", isGame = formIsGame)
                            viewModel.showMessage("APK ready: ${meta.packageName} v${meta.versionName}")
                        },
                        onFailure = { viewModel.showMessage(it.localizedMessage ?: "Selected file is not a valid APK.") },
                    )
                }
                AiStudioZipImporter.isZipFileNameOrMime(displayName, mime) -> {
                    viewModel.inspectAiStudioZip(uri).fold(
                        onSuccess = { zip ->
                            pickedApkUri = null
                            pickedFile = UploadPickedFile.ZipBundle(zip)
                            if (formName.isBlank()) formName = zip.title
                            if (formDescription.isBlank()) formDescription = zip.description
                            formCategory = zip.category
                            if (formPackageName.isBlank()) formPackageName = zip.packageName
                            formUsesAi = zip.usesAi
                            formNeedsInternet = zip.requiresTsxRuntime || zip.usesAi
                            viewModel.showMessage("ZIP ready: ${zip.fileName} (${zip.fileCount} files)")
                        },
                        onFailure = { viewModel.showMessage(it.localizedMessage ?: "Could not inspect ZIP file.") },
                    )
                }
                else -> {
                    viewModel.readPickedHtmlFile(uri).fold(
                        onSuccess = { (fileName, content) ->
                            codeDraft = content
                            applyTextCode(fileName, content)
                            viewModel.showMessage("Loaded $fileName — ready to upload!")
                        },
                        onFailure = { viewModel.showMessage(it.localizedMessage ?: "Could not read selected file.") },
                    )
                }
            }
        }
    }

    LaunchedEffect(incomingShareDraft) {
        val shared = incomingShareDraft ?: return@LaunchedEffect
        channel = UploadChannel.THIS_PHONE
        if (shared.sharedProjectUri != null) {
            handlePickedAnyUri(shared.sharedProjectUri)
        } else if (!shared.sharedLink.isNullOrBlank()) {
            val clean = StudioImporter.extractNormalizedLink(shared.sharedLink)
            rawLink = clean
            lastAutoFilledLink = clean
        }
        if (!shared.iconDataUrl.isNullOrBlank() && formIconUrl.isBlank()) {
            formIconUrl = shared.iconDataUrl
        }
        if (shared.screenshotDataUrls.isNotEmpty()) {
            formScreenshotUrls = (formScreenshotUrls + shared.screenshotDataUrls).distinct().take(6)
        }
        viewModel.clearIncomingShareDraft()
    }

    LaunchedEffect(importedDraft) {
        val draft = importedDraft ?: return@LaunchedEffect
        val fresh = lastAutoFilledLink == draft.sourceLink
        if (formName.isBlank() || fresh) formName = draft.name
        if (formDescription.isBlank() || fresh) formDescription = draft.description
        if (fresh) formCategory = draft.category
        if (formIconUrl.isBlank() && draft.iconUrl.isNotBlank()) formIconUrl = draft.iconUrl
        if (formPackageName.isBlank() || fresh) formPackageName = draft.packageName
        formVersionName = draft.versionName
        formVersionCode = draft.versionCode.toString()
        formIsGame = draft.isGame
        formUsesAi = draft.usesAi
        formNeedsInternet = draft.needsInternet
    }

    val unifiedFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) handlePickedAnyUri(uri)
    }
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.encodePickedIcon(uri) { formIconUrl = it }
    }
    val screenshotsPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.encodePickedScreenshots(uris) { added ->
                formScreenshotUrls = (formScreenshotUrls + added).distinct().take(6)
            }
        }
    }

    fun applyLink(link: String) {
        val clean = StudioImporter.extractNormalizedLink(link)
        rawLink = clean
        clipboardHint = null
        lastAutoFilledLink = clean
        viewModel.importListingFromLink(clean)
    }

    fun pasteClipboardCode() {
        val clip = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull()?.trim().orEmpty()
        if (clip.isBlank()) {
            viewModel.showMessage("Clipboard is empty. Copy HTML or React code first.")
            return
        }
        val name = if (AiStudioZipImporter.looksLikeReactOrTsxCode(clip)) "App.tsx" else "index.html"
        showCodeBox = true
        codeDraft = clip
        applyTextCode(name, clip)
    }

    fun resetAfterUpload(saved: StoreApp) {
        lastUploadedApp = saved
        pickedFile = null
        pickedApkUri = null
        rawLink = ""
        codeDraft = ""
        showCodeBox = false
        formName = ""
        formDescription = ""
        formIconUrl = ""
        formScreenshotUrls = emptyList()
        formPackageName = ""
        formVersionName = "1.0.0"
        formVersionCode = "1"
        formWhatsNew = ""
        showArtStudio = false
        showExtraDetails = false
        viewModel.clearImportedDraft()
        if (editingApp != null) onCancelEdit()
        scope.launch { listState.animateScrollToItem(0) }
    }

    val shouldPublishLive = canPublishLive && publishLiveNow
    val detectedLinkType = remember(rawLink) { StudioImporter.detectLinkType(rawLink) }
    val categories = if (formIsGame) GAME_CATEGORIES else APP_CATEGORIES
    if (formCategory !in categories) {
        LaunchedEffect(formIsGame) {
            if (formCategory !in categories) formCategory = categories.first()
        }
    }

    val hasSource = pickedFile != null || rawLink.isNotBlank()
    val canSubmit = if (editingApp != null) formName.isNotBlank() else hasSource

    val submitLabel = when {
        isBusy -> if (editingApp != null) "Saving..." else "Uploading..."
        editingApp != null -> "Save Changes"
        !shouldPublishLive -> if (formIsGame) "Save Game Draft" else "Save App Draft"
        else -> if (formIsGame) "Upload Game" else "Upload App"
    }

    fun submitUpload() {
        fun proceed(acc: ConnectedAccount) {
            viewModel.rememberConnectedAccount(acc.id)
            val vCode = formVersionCode.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
            val vName = formVersionName.trim().ifBlank { "1.0.0" }
            val chosenCategory = formCategory.trim().ifBlank { categories.first() }

            if (editingApp != null && pickedFile == null) {
                val cleanLink = StudioImporter.extractNormalizedLink(rawLink)
                val isWeb = editingApp.isWebApp()
                val updated = editingApp.copy(
                    name = formName.trim(),
                    isGame = formIsGame,
                    appType = if (isWeb) {
                        if (formIsGame) AppType.WEB_GAME_URL else AppType.WEB_URL
                    } else {
                        if (formIsGame) AppType.ANDROID_GAME_APK else AppType.ANDROID_APK
                    },
                    category = chosenCategory,
                    description = formDescription.trim(),
                    whatsNew = formWhatsNew.trim().ifBlank { editingApp.whatsNew },
                    packageName = formPackageName.trim().ifBlank { editingApp.packageName },
                    versionName = vName,
                    versionCode = vCode,
                    iconUrl = formIconUrl.trim(),
                    screenshotUrls = formScreenshotUrls.take(6),
                    webUrl = if (isWeb) cleanLink.ifBlank { editingApp.webUrl } else editingApp.webUrl,
                    apkUrl = if (!isWeb && cleanLink.startsWith("https://")) cleanLink else editingApp.apkUrl,
                    usesAi = formUsesAi,
                    needsInternet = formNeedsInternet,
                    sourceAccountId = acc.id,
                    sourceAccountLabel = acc.label,
                    sourceAccountEmail = acc.googleEmail,
                )
                viewModel.publishAppWithSafetyScan(
                    draftApp = updated,
                    existingAppId = editingApp.id,
                    publishImmediately = shouldPublishLive,
                    onSavedApp = ::resetAfterUpload,
                    onComplete = {},
                )
                return
            }

            when (val file = pickedFile) {
                is UploadPickedFile.ZipBundle -> {
                    val zip = file.zip
                    val appToSubmit = StoreApp(
                        name = formName.trim().ifBlank { zip.title },
                        tagline = if (zip.requiresTsxRuntime) "AI Studio build · ${zip.fileCount} files" else "Offline playable · ${zip.fileCount} files",
                        packageName = formPackageName.trim().ifBlank { zip.packageName },
                        appType = if (formIsGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
                        isGame = formIsGame,
                        category = chosenCategory,
                        description = formDescription.trim().ifBlank { zip.description },
                        whatsNew = formWhatsNew.trim().ifBlank { "Uploaded ZIP (${zip.fileName})" },
                        versionName = vName,
                        versionCode = vCode,
                        sizeBytes = zip.totalBytes,
                        iconUrl = formIconUrl.trim(),
                        screenshotUrls = formScreenshotUrls.take(6),
                        usesAi = formUsesAi,
                        needsInternet = zip.requiresTsxRuntime || formNeedsInternet,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = acc.id,
                        sourceAccountLabel = acc.label,
                        sourceAccountEmail = acc.googleEmail,
                        embeddable = true,
                    )
                    viewModel.submitAiStudioZipGame(zip.uri, appToSubmit, shouldPublishLive, ::resetAfterUpload)
                }

                is UploadPickedFile.TextCode -> {
                    val info = StudioImporter.extractLocalHtmlInfo(file.code, file.fileName)
                    val title = formName.trim().ifBlank {
                        if (file.isReactTsx) AiStudioZipImporter.extractTitleFromTsxCode(file.code, info.title) else info.title
                    }
                    val appToSubmit = StoreApp(
                        name = title,
                        tagline = if (file.isReactTsx) "React / AI Studio build" else "Offline HTML build",
                        packageName = formPackageName.trim().ifBlank { info.packageName },
                        appType = if (formIsGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
                        isGame = formIsGame,
                        category = chosenCategory,
                        description = formDescription.trim().ifBlank { info.description },
                        whatsNew = formWhatsNew.trim().ifBlank { "Uploaded code bundle" },
                        versionName = vName,
                        versionCode = vCode,
                        sizeBytes = info.sizeBytes,
                        iconUrl = formIconUrl.trim(),
                        screenshotUrls = formScreenshotUrls.take(6),
                        usesAi = formUsesAi,
                        needsInternet = file.isReactTsx || formUsesAi,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = acc.id,
                        sourceAccountLabel = acc.label,
                        sourceAccountEmail = acc.googleEmail,
                        embeddable = true,
                    )
                    viewModel.submitLocalHtmlGame(file.code, appToSubmit, shouldPublishLive, ::resetAfterUpload)
                }

                is UploadPickedFile.ApkPackage -> {
                    val uri = pickedApkUri ?: return
                    val meta = file.meta
                    val title = formName.trim().ifBlank {
                        StudioImporter.prettifyFileName(file.fileName, fallback = "Android App")
                    }
                    val appToSubmit = StoreApp(
                        name = title,
                        tagline = "Android APK · ${ApkInspectorAndInstaller.formatBytes(meta.sizeBytes)}",
                        packageName = formPackageName.trim().ifBlank { meta.packageName },
                        appType = if (formIsGame) AppType.ANDROID_GAME_APK else AppType.ANDROID_APK,
                        isGame = formIsGame,
                        category = chosenCategory,
                        description = formDescription.trim().ifBlank { "Installable Android build (${meta.packageName})." },
                        whatsNew = formWhatsNew.trim().ifBlank { "Uploaded APK v${meta.versionName}" },
                        versionName = vName,
                        versionCode = vCode,
                        sizeBytes = meta.sizeBytes,
                        sha256Hash = meta.sha256Hash,
                        iconUrl = formIconUrl.trim(),
                        screenshotUrls = formScreenshotUrls.take(6),
                        permissions = meta.permissions,
                        usesAi = formUsesAi,
                        needsInternet = formNeedsInternet,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = acc.id,
                        sourceAccountLabel = acc.label,
                        sourceAccountEmail = acc.googleEmail,
                        embeddable = false,
                    )
                    viewModel.submitLocalApkGame(uri, appToSubmit, shouldPublishLive, ::resetAfterUpload)
                }

                null -> {
                    val draft = importedDraft
                    val cleanLink = StudioImporter.extractNormalizedLink(rawLink)
                    val detected = StudioImporter.detectLinkType(cleanLink)
                    val isApkLink = detected == DetectedSourceType.DIRECT_APK_URL || detected == DetectedSourceType.GITHUB_REPO
                    val isWeb = if (draft != null) AppType.isWeb(draft.appType) else !isApkLink
                    val resolvedType = if (isWeb) {
                        if (formIsGame) AppType.WEB_GAME_URL else AppType.WEB_URL
                    } else {
                        if (formIsGame) AppType.ANDROID_GAME_APK else AppType.ANDROID_APK
                    }
                    val title = formName.trim().ifBlank {
                        draft?.name ?: StudioImporter.parseGitHubRepoSlug(cleanLink)?.substringAfter("/")
                            ?: if (formIsGame) "Uploaded Game" else "Uploaded App"
                    }
                    val appToSubmit = StoreApp(
                        name = title,
                        tagline = draft?.tagline.orEmpty(),
                        packageName = formPackageName.trim().ifBlank {
                            draft?.packageName ?: StudioImporter.sanitizePackageName(title)
                        },
                        appType = resolvedType,
                        isGame = formIsGame,
                        category = chosenCategory,
                        description = formDescription.trim(),
                        whatsNew = formWhatsNew.trim().ifBlank { "Uploaded to Mike Vault" },
                        versionName = vName,
                        versionCode = vCode,
                        sizeBytes = draft?.sizeBytes ?: 0L,
                        apkUrl = draft?.apkUrl.orEmpty(),
                        webUrl = if (isWeb) (draft?.webUrl?.ifBlank { cleanLink } ?: cleanLink) else "",
                        sha256Hash = draft?.sha256Hash.orEmpty(),
                        iconUrl = formIconUrl.trim(),
                        screenshotUrls = formScreenshotUrls.take(6),
                        permissions = draft?.permissions.orEmpty(),
                        githubRepo = draft?.githubRepo.orEmpty().ifBlank {
                            StudioImporter.parseGitHubRepoSlug(cleanLink).orEmpty()
                        },
                        usesAi = formUsesAi,
                        needsInternet = formNeedsInternet,
                        playerMode = "single",
                        controls = listOf("touch"),
                        sourceAccountId = acc.id,
                        sourceAccountLabel = acc.label,
                        sourceAccountEmail = acc.googleEmail,
                        sourceLink = draft?.sourceLink?.ifBlank { cleanLink } ?: cleanLink,
                        embeddable = draft?.embeddable ?: isWeb,
                    )
                    viewModel.submitListingWithAutoResolve(
                        rawLink = cleanLink,
                        draftApp = appToSubmit,
                        hasAutoFilledDraft = draft != null && draft.sourceLink == cleanLink,
                        publishImmediately = shouldPublishLive,
                        onSavedApp = ::resetAfterUpload,
                        onComplete = {},
                    )
                }
            }
        }

        val currentAcc = accounts.firstOrNull { it.id == selectedAccountId } ?: accounts.firstOrNull()
        if (currentAcc != null) {
            proceed(currentAcc)
        } else {
            viewModel.ensureQuickDefaultAccount { created ->
                selectedAccountId = created.id
                proceed(created)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AnimatedVisibility(visible = lastUploadedApp != null) {
                    lastUploadedApp?.let { uploaded ->
                        UploadSuccessCard(
                            app = uploaded,
                            onPlayOrInstall = { onPlayUploadedApp(uploaded) },
                            onOpenDetails = { onOpenApp(uploaded.id) },
                            onViewMyApps = onAfterUpload,
                            onDismiss = { lastUploadedApp = null },
                        )
                    }
                }
            }

            if (editingApp != null) {
                item {
                    ConsoleInfoCallout(
                        icon = Icons.Filled.Verified,
                        text = "Editing \"${editingApp.name}\" — change details or pick a newer build below.",
                        accentColor = MaterialTheme.colorScheme.secondary,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onCancelEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Text("Cancel Edit")
                        }
                    }
                }
            }

            item {
                UploadChannelSwitcher(
                    selected = channel,
                    onSelect = { channel = it },
                )
            }

            if (channel == UploadChannel.FROM_LAPTOP) {
                item {
                    ConsoleSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        highlightTop = true,
                    ) {
                        LaptopTransferPanel(
                            bridgeState = laptopBridgeState,
                            onStartReceiver = { viewModel.startLaptopBridge() },
                            onStopReceiver = { viewModel.stopLaptopBridge() },
                            onRefreshAddresses = { viewModel.refreshLaptopBridgeAddresses() },
                            onCopyConnectInfo = { text ->
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Mike Vault Link", text))
                                viewModel.showMessage("Copied laptop link & PIN")
                            },
                            onShareConnectInfo = { shareText ->
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Mike Vault Receiver")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(sendIntent, "Send link to your laptop")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            onScanLaptopQr = onScanQrCode,
                            onOpenReceivedApp = onOpenApp,
                        )
                    }
                }
            } else {
                // Step 1: Game/App + File/Link
                item {
                    ConsoleSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        highlightTop = true,
                    ) {
                        GameOrAppToggle(
                            isGame = formIsGame,
                            onChange = { formIsGame = it },
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        UnifiedSourcePickerCard(
                            pickedFile = pickedFile,
                            linkText = rawLink,
                            clipboardHint = clipboardHint,
                            detectedLinkType = detectedLinkType,
                            showCodeBox = showCodeBox,
                            codeText = codeDraft,
                            isBusy = isBusy,
                            isGame = formIsGame,
                            onPickAnyFile = {
                                unifiedFilePicker.launch(
                                    arrayOf(
                                        "application/vnd.android.package-archive",
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "text/html",
                                        "application/octet-stream",
                                        "*/*",
                                    )
                                )
                            },
                            onClearFile = {
                                pickedFile = null
                                pickedApkUri = null
                                codeDraft = ""
                            },
                            onLinkChange = { rawLink = it },
                            onPasteLink = {
                                val pasted = ImageEncodingHelper.readClipboardLink(context)
                                if (pasted.isNullOrBlank()) {
                                    viewModel.showMessage("No URL or GitHub repo found on clipboard.")
                                } else {
                                    applyLink(pasted)
                                }
                            },
                            onAutoFillLink = { applyLink(rawLink) },
                            onScanQr = onScanQrCode,
                            onToggleCodeBox = { showCodeBox = !showCodeBox },
                            onPasteCode = ::pasteClipboardCode,
                            onCodeChange = { updated ->
                                codeDraft = updated
                                val fallbackName = if (AiStudioZipImporter.looksLikeReactOrTsxCode(updated)) "App.tsx" else "index.html"
                                applyTextCode(fallbackName, updated)
                            },
                        )

                        importedDraft?.let {
                            Spacer(modifier = Modifier.height(8.dp))
                            ConsoleInfoCallout(
                                icon = Icons.Filled.Verified,
                                text = it.statusNote,
                                accentColor = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }

                // Step 2: Essential Info + Live Icon Preview + AI Icon Studio
                item {
                    ConsoleSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(modifier = Modifier.size(58.dp)) {
                                AppIconThumbnail(
                                    app = StoreApp(
                                        name = formName.ifBlank { if (formIsGame) "Game" else "App" },
                                        iconUrl = formIconUrl,
                                        isGame = formIsGame,
                                        appType = if (formIsGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
                                    ),
                                    sizeDp = 58,
                                    modifier = Modifier.clickable { showArtStudio = !showArtStudio },
                                )
                            }
                            OutlinedTextField(
                                value = formName,
                                onValueChange = { formName = it },
                                label = { Text(if (formIsGame) "Game Name" else "App Name") },
                                placeholder = { Text("Auto-filled when left blank") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("autofill_name_input"),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            categories.forEach { cat ->
                                FilterChip(
                                    selected = formCategory.equals(cat, ignoreCase = true),
                                    onClick = { formCategory = cat },
                                    label = { Text(cat) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = formDescription,
                            onValueChange = { formDescription = it },
                            label = { Text("Description (optional)") },
                            placeholder = { Text("One line about what it does") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { showArtStudio = !showArtStudio },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_brand_assets_section"),
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (showArtStudio) "Hide Icon & Art" else "Icon, Screenshots & AI Art")
                            }
                            if (formScreenshotUrls.isNotEmpty() || formIconUrl.isNotBlank()) {
                                ConsoleStatusPill(
                                    text = buildString {
                                        if (formIconUrl.isNotBlank()) append("ICON")
                                        if (formIconUrl.isNotBlank() && formScreenshotUrls.isNotEmpty()) append(" · ")
                                        if (formScreenshotUrls.isNotEmpty()) append("${formScreenshotUrls.size} IMG")
                                    },
                                    color = MaterialTheme.colorScheme.secondary,
                                    showDot = false,
                                )
                            }
                        }

                        AnimatedVisibility(visible = showArtStudio) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("pick_ai_icon_button"),
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Pick Icon")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            screenshotsPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("pick_ai_screenshots_button"),
                                    ) {
                                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Screenshots (${formScreenshotUrls.size})")
                                    }
                                    if (formIconUrl.isNotBlank()) {
                                        TextButton(
                                            onClick = { formIconUrl = "" },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Text("Clear Icon")
                                        }
                                    }
                                }

                                AiIconLogoStudioPanel(
                                    viewModel = viewModel,
                                    gameName = formName,
                                    category = formCategory,
                                    isGame = formIsGame,
                                    gameDescription = formDescription,
                                    onApplyIcon = { formIconUrl = it },
                                    onAddScreenshot = { dataUrl ->
                                        formScreenshotUrls = (formScreenshotUrls + dataUrl).distinct().take(6)
                                    },
                                )

                                if (formScreenshotUrls.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        itemsIndexed(formScreenshotUrls) { index, imgModel ->
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(width = 112.dp, height = 72.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .border(
                                                            1.dp,
                                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                                            RoundedCornerShape(10.dp),
                                                        ),
                                                ) {
                                                    VaultStoredImage(
                                                        model = imgModel,
                                                        contentDescription = "Screenshot ${index + 1}",
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop,
                                                    )
                                                    IconButton(
                                                        onClick = {
                                                            formScreenshotUrls = formScreenshotUrls.toMutableList().also { it.removeAt(index) }
                                                        },
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(22.dp)
                                                            .clip(RoundedCornerShape(11.dp))
                                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
                                                    ) {
                                                        Icon(Icons.Filled.Close, contentDescription = "Remove screenshot", modifier = Modifier.size(12.dp))
                                                    }
                                                }
                                                TextButton(
                                                    onClick = { formIconUrl = imgModel },
                                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                                ) {
                                                    Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(13.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Use Icon", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        if (canPublishLive) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                border = BorderStroke(
                                    1.dp,
                                    if (publishLiveNow) {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                    },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { publishLiveNow = !publishLiveNow }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = if (publishLiveNow) "Publish to Store immediately" else "Save as private Draft",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = if (publishLiveNow) {
                                                "Appears on Home & Games right away"
                                            } else {
                                                "Only visible in My Apps until you publish"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = publishLiveNow,
                                        onCheckedChange = { publishLiveNow = it },
                                        modifier = Modifier.testTag("publish_live_switch"),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        Button(
                            onClick = ::submitUpload,
                            enabled = !isBusy && canSubmit,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .height(54.dp)
                                .testTag("quick_send_game_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(submitLabel)
                        }
                    }
                }

                // Step 3: Collapsed Extra Settings (stays out of sight unless needed)
                item {
                    ConsoleSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showExtraDetails = !showExtraDetails }
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_more_options_section"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Text("Extra Settings (Version, Package ID, Account)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Icon(
                                imageVector = if (showExtraDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (showExtraDetails) "Collapse extra settings" else "Expand extra settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = showExtraDetails) {
                            Column(
                                modifier = Modifier.padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                                OutlinedTextField(
                                    value = formPackageName,
                                    onValueChange = { formPackageName = it },
                                    label = { Text("Package ID (auto-generated if blank)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = formVersionName,
                                        onValueChange = { formVersionName = it },
                                        label = { Text("Version") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = formVersionCode,
                                        onValueChange = { formVersionCode = it.filter(Char::isDigit) },
                                        label = { Text("Build #") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                OutlinedTextField(
                                    value = formWhatsNew,
                                    onValueChange = { formWhatsNew = it },
                                    label = { Text("What's New") },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Uses Gemini / AI Features", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = formUsesAi, onCheckedChange = { formUsesAi = it })
                                }
                                if (accounts.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Publishing Profile", style = MaterialTheme.typography.labelLarge)
                                        TextButton(onClick = onOpenAccountsTab) { Text("Manage") }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        accounts.forEach { acc ->
                                            FilterChip(
                                                selected = acc.id == selectedAccountId,
                                                onClick = {
                                                    selectedAccountId = acc.id
                                                    viewModel.rememberConnectedAccount(acc.id)
                                                },
                                                label = { Text(acc.label) },
                                                leadingIcon = { Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            )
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
}
