package com.example.util

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import com.example.data.model.AppType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit

enum class DetectedSourceType {
    WEB_CLOUD_RUN,
    GITHUB_REPO,
    DIRECT_APK_URL,
    UNKNOWN,
}

data class ImportedListingDraft(
    val detectedSourceType: DetectedSourceType,
    val appType: String,
    val isGame: Boolean,
    val name: String,
    val tagline: String,
    val description: String,
    val category: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val whatsNew: String,
    val webUrl: String,
    val apkUrl: String,
    val sha256Hash: String,
    val sizeBytes: Long,
    val permissions: List<String>,
    val iconUrl: String,
    val githubRepo: String,
    val sourceLink: String,
    val embeddable: Boolean,
    val usesAi: Boolean,
    val needsInternet: Boolean,
    val statusNote: String,
)

data class LocalHtmlDraftInfo(
    val title: String,
    val description: String,
    val category: String,
    val packageName: String,
    val usesAi: Boolean,
    val sizeBytes: Long,
)

enum class AiStudioLinkKind {
    NONE,
    DEV_PREVIEW,
    SHARED_PREVIEW,
    STUDIO_EDITOR,
}

object StudioImporter {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun extractNormalizedLink(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return ""
        val urlMatch = Regex("""https://[^\s<>"')]+""", RegexOption.IGNORE_CASE).find(trimmed)
        if (urlMatch != null) {
            return urlMatch.value.trimEnd('.', ',', ';', '!', '?')
        }
        return trimmed
    }

    fun classifyAiStudioLink(rawInput: String): AiStudioLinkKind {
        val normalized = extractNormalizedLink(rawInput)
        if (!normalized.startsWith("https://", ignoreCase = true)) return AiStudioLinkKind.NONE
        return runCatching {
            val uri = URI(normalized)
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty().lowercase()
            when {
                host.startsWith("ais-dev-") && host.endsWith(".run.app") -> AiStudioLinkKind.DEV_PREVIEW
                host.startsWith("ais-pre-") && host.endsWith(".run.app") -> AiStudioLinkKind.SHARED_PREVIEW
                host.endsWith(".scf.usercontent.goog") -> AiStudioLinkKind.SHARED_PREVIEW
                (host == "aistudio.google.com" || host == "www.aistudio.google.com") &&
                    (path.startsWith("/app") || path.startsWith("/apps")) -> AiStudioLinkKind.STUDIO_EDITOR
                else -> AiStudioLinkKind.NONE
            }
        }.getOrDefault(AiStudioLinkKind.NONE)
    }

    fun isAiStudioPreviewUrl(rawInput: String): Boolean =
        classifyAiStudioLink(rawInput) != AiStudioLinkKind.NONE

    fun isAuthenticatedAiStudioDevUrl(rawInput: String): Boolean =
        classifyAiStudioLink(rawInput) == AiStudioLinkKind.DEV_PREVIEW

    internal fun buildUnpublishedAiStudioDraft(url: String, kind: AiStudioLinkKind): ImportedListingDraft {
        val label = when (kind) {
            AiStudioLinkKind.SHARED_PREVIEW -> "AI Studio Shared Preview"
            AiStudioLinkKind.DEV_PREVIEW -> "AI Studio Dev Preview"
            AiStudioLinkKind.STUDIO_EDITOR -> "AI Studio App Draft"
            AiStudioLinkKind.NONE -> "AI Studio Game"
        }
        val statusNote = when (kind) {
            AiStudioLinkKind.SHARED_PREVIEW ->
                "Unpublished AI Studio shared preview linked — give your game a name and upload without deploying."
            AiStudioLinkKind.DEV_PREVIEW ->
                "Unpublished private AI Studio dev link ready. Since Google requires sign-in on ais-dev- links, you can launch it in your browser from the player or upload the exported ZIP for inline play."
            AiStudioLinkKind.STUDIO_EDITOR ->
                "Unpublished Google AI Studio app link saved. Enter your game name below; open in browser if prompted to sign in to Google."
            AiStudioLinkKind.NONE ->
                "Web link ready to save."
        }
        return ImportedListingDraft(
            detectedSourceType = DetectedSourceType.WEB_CLOUD_RUN,
            appType = AppType.WEB_GAME_URL,
            isGame = true,
            name = label,
            tagline = "Unpublished Google AI Studio preview",
            description = "Work-in-progress game linked directly from Google AI Studio before publishing.",
            category = "Arcade",
            packageName = sanitizePackageName("$label${url.hashCode().toUInt()}", "com.aistudio.preview"),
            versionName = "0.1.0",
            versionCode = 1L,
            whatsNew = "Linked unpublished Google AI Studio preview",
            webUrl = url,
            apkUrl = "",
            sha256Hash = "",
            sizeBytes = 0L,
            permissions = emptyList(),
            iconUrl = "",
            githubRepo = "",
            sourceLink = url,
            embeddable = kind == AiStudioLinkKind.SHARED_PREVIEW,
            usesAi = true,
            needsInternet = true,
            statusNote = statusNote,
        )
    }

    fun prettifyFileName(rawFileName: String, fallback: String = "My Game"): String {
        val base = rawFileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.')
            .replace(Regex("[-_]?(release|debug|unsigned|universal|standalone)$", RegexOption.IGNORE_CASE), "")
            .replace('-', ' ')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (base.isBlank() || base.equals("index", ignoreCase = true) || base.equals("game", ignoreCase = true)) {
            return fallback
        }
        return base.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { c -> c.uppercase() } }
            .take(80)
    }

    fun extractLocalHtmlInfo(html: String, fileName: String = "index.html"): LocalHtmlDraftInfo {
        val ogTitle = extractMetaContent(html, "property", "og:title")
        val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("<[^>]+>"), " ")
            ?.let(::decodeHtmlEntities)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
        val heading = Regex("<h1[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("<[^>]+>"), " ")
            ?.let(::decodeHtmlEntities)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
        val fallbackTitle = prettifyFileName(fileName, fallback = "HTML5 Game")
        val title = listOfNotNull(ogTitle, titleTag, heading)
            .firstOrNull { it.isNotBlank() && !it.equals("Document", ignoreCase = true) }
            ?.take(80)
            ?: fallbackTitle

        val ogDesc = extractMetaContent(html, "property", "og:description")
        val metaDesc = extractMetaContent(html, "name", "description")
        val description = listOfNotNull(ogDesc, metaDesc)
            .firstOrNull { it.isNotBlank() }
            ?.take(2000)
            ?: "Self-contained HTML game saved directly in Mike Vault for instant offline play."

        val combined = "$title $description ${html.take(8000)}"
        val usesAi = combined.contains("gemini", ignoreCase = true) ||
            combined.contains("generativelanguage", ignoreCase = true)
        return LocalHtmlDraftInfo(
            title = title,
            description = description,
            category = inferGenre(combined, isGame = true),
            packageName = sanitizePackageName(title, "com.mikevault.local"),
            usesAi = usesAi,
            sizeBytes = html.toByteArray(Charsets.UTF_8).size.toLong().coerceAtLeast(1L),
        )
    }

    fun detectLinkType(rawInput: String): DetectedSourceType {
        val trimmed = extractNormalizedLink(rawInput)
        if (trimmed.isBlank()) return DetectedSourceType.UNKNOWN
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            return try {
                val uri = URI(trimmed)
                val path = uri.path.orEmpty().lowercase()
                if (path.endsWith(".apk")) {
                    return DetectedSourceType.DIRECT_APK_URL
                }
                val host = uri.host?.lowercase().orEmpty()
                if (host == "github.com" || host == "www.github.com") {
                    if (parseGitHubRepoSlug(trimmed) != null) DetectedSourceType.GITHUB_REPO else DetectedSourceType.UNKNOWN
                } else if (host.isNotBlank()) {
                    DetectedSourceType.WEB_CLOUD_RUN
                } else {
                    DetectedSourceType.UNKNOWN
                }
            } catch (_: Exception) {
                DetectedSourceType.UNKNOWN
            }
        }
        if (parseGitHubRepoSlug(trimmed) != null) return DetectedSourceType.GITHUB_REPO
        return DetectedSourceType.UNKNOWN
    }

    fun parseGitHubRepoSlug(rawInput: String): String? {
        val trimmed = rawInput.trim().removeSuffix("/")
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            return try {
                val uri = URI(trimmed)
                val host = uri.host?.lowercase().orEmpty()
                if (host != "github.com" && host != "www.github.com") return null
                val segments = uri.path.trim('/').split('/').filter { it.isNotBlank() }
                if (segments.size < 2) return null
                val owner = segments[0]
                val repo = segments[1].removeSuffix(".git")
                if (isValidSlugSegment(owner) && isValidSlugSegment(repo)) "$owner/$repo" else null
            } catch (_: Exception) {
                null
            }
        }
        if (!trimmed.contains("://") && !trimmed.contains(" ")) {
            val cleaned = trimmed.removeSuffix(".git")
            val parts = cleaned.split('/').filter { it.isNotBlank() }
            if (parts.size == 2 && isValidSlugSegment(parts[0]) && isValidSlugSegment(parts[1])) {
                return "${parts[0]}/${parts[1]}"
            }
        }
        return null
    }

    private fun isValidSlugSegment(value: String): Boolean =
        value.matches(Regex("^[a-zA-Z0-9._-]+$"))

    fun parseVersionCodeFromTag(tag: String?, fallback: Long = 1L): Long {
        if (tag.isNullOrBlank()) return fallback
        val digits = Regex("(\\d+)").findAll(tag).mapNotNull { it.groupValues[1].toLongOrNull() }.toList()
        if (digits.isEmpty()) return fallback
        return when (digits.size) {
            1 -> digits[0].coerceAtLeast(1L)
            2 -> (digits[0] * 100L + digits[1]).coerceAtLeast(1L)
            else -> (digits[0] * 10000L + digits[1] * 100L + digits[2]).coerceAtLeast(1L)
        }
    }

    fun inferGenre(text: String, isGame: Boolean): String {
        val lower = text.lowercase()
        return when {
            lower.contains("puzzle") || lower.contains("sudoku") || lower.contains("word") -> "Puzzle"
            lower.contains("racing") || lower.contains("racer") || lower.contains("drift") || lower.contains("car") -> "Racing"
            lower.contains("strategy") || lower.contains("chess") || lower.contains("tactics") -> "Strategy"
            lower.contains("simulat") || lower.contains("sandbox") || lower.contains("tycoon") -> "Simulation"
            lower.contains("action") || lower.contains("battle") || lower.contains("combat") -> "Action"
            lower.contains("arcade") || lower.contains("retro") || lower.contains("shooter") -> "Arcade"
            isGame -> "Arcade"
            lower.contains("productiv") || lower.contains("note") || lower.contains("task") -> "Productivity"
            lower.contains("util") || lower.contains("tool") -> "Utilities"
            else -> "AI Tools"
        }
    }

    fun sanitizePackageName(rawName: String, fallbackPrefix: String = "com.aistudio"): String {
        val slug = rawName.lowercase().replace(Regex("[^a-z0-9]"), "").take(28).ifBlank { "game" }
        return "$fallbackPrefix.$slug"
    }

    fun parseHtmlMetadata(
        baseUrl: String,
        html: String,
        embeddable: Boolean,
        httpStatus: Int,
        existingAppId: String? = null,
    ): ImportedListingDraft {
        val ogTitle = extractMetaContent(html, "property", "og:title")
        val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()
        val hostFallback = try {
            URI(baseUrl).host?.substringBefore(".")?.replace("-", " ")?.replaceFirstChar { it.uppercase() }
                ?: "AI Studio Web Game"
        } catch (_: Exception) {
            "AI Studio Web Game"
        }
        val title = listOfNotNull(ogTitle, titleTag).firstOrNull { it.isNotBlank() }?.take(80) ?: hostFallback

        val ogDesc = extractMetaContent(html, "property", "og:description")
        val metaDesc = extractMetaContent(html, "name", "description")
        val pText = Regex("<p[^>]*>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), " ")
            ?.let(::decodeHtmlEntities)?.replace(Regex("\\s+"), " ")?.trim()
        val description = listOfNotNull(ogDesc, metaDesc, pText)
            .firstOrNull { it.isNotBlank() }
            ?.take(2000)
            ?: "Deployed via Google AI Studio on Cloud Run ($baseUrl)."

        val iconCandidate = extractIconHref(html)
            ?: extractMetaContent(html, "property", "og:image")
            ?: "/favicon.ico"
        val resolvedIcon = resolveUrl(baseUrl, iconCandidate).orEmpty()

        val combined = "$title $description $html"
        val isGame = combined.contains("game", ignoreCase = true) ||
            combined.contains("play", ignoreCase = true) ||
            combined.contains("score", ignoreCase = true) ||
            combined.contains("canvas", ignoreCase = true)
        val usesAi = combined.contains("gemini", ignoreCase = true) ||
            combined.contains("ai", ignoreCase = true) ||
            combined.contains("generative", ignoreCase = true)
        val genre = inferGenre(combined, isGame = true)

        return ImportedListingDraft(
            detectedSourceType = DetectedSourceType.WEB_CLOUD_RUN,
            appType = if (isGame) AppType.WEB_GAME_URL else AppType.WEB_URL,
            isGame = true,
            name = title,
            tagline = description.lineSequence().firstOrNull()?.take(110).orEmpty().ifBlank { "Live Cloud Run web game" },
            description = description,
            category = genre,
            packageName = sanitizePackageName(title, "com.aistudio.web"),
            versionName = "1.0.0",
            versionCode = if (existingAppId == null) 1L else 2L,
            whatsNew = "Synced live Cloud Run build from $baseUrl",
            webUrl = baseUrl,
            apkUrl = "",
            sha256Hash = "",
            sizeBytes = html.toByteArray().size.toLong().coerceAtLeast(1024L),
            permissions = emptyList(),
            iconUrl = resolvedIcon,
            githubRepo = "",
            sourceLink = baseUrl,
            embeddable = embeddable,
            usesAi = usesAi,
            needsInternet = true,
            statusNote = if (embeddable) {
                "HTTPS verified (HTTP $httpStatus) — inline HUD viewer embedding supported."
            } else {
                "HTTPS verified (HTTP $httpStatus) — site blocks inline iframes; browser viewer fallback enabled."
            },
        )
    }

    fun parseGitHubJsonMetadata(
        repoSlug: String,
        repoJsonStr: String?,
        readmeText: String?,
        releaseJsonStr: String?,
    ): ImportedListingDraft {
        val repoObj = repoJsonStr?.let { runCatching { JSONObject(it) }.getOrNull() }
        val repoName = repoObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: repoSlug.substringAfter("/")
        val niceName = repoName
            .replace("-", " ")
            .replace("_", " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }
            .take(80)
            .ifBlank { repoSlug }
        val repoDesc = repoObj?.optString("description")?.takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val homepageUrl = repoObj?.optString("homepage")
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            .orEmpty()
        val avatarUrl = repoObj?.optJSONObject("owner")?.optString("avatar_url").orEmpty()
        val topicsArr = repoObj?.optJSONArray("topics")
        val topics = buildList {
            if (topicsArr != null) {
                for (i in 0 until topicsArr.length()) {
                    add(topicsArr.optString(i))
                }
            }
        }

        val cleanReadme = readmeText.orEmpty()
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("`{1,3}"), "")
            .replace(Regex("^#+\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        val finalDesc = listOf(repoDesc, cleanReadme.take(1500))
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
            .ifBlank { "Android project from GitHub repository $repoSlug." }
            .take(3500)

        var versionName = "1.0.0"
        var versionCode = 1L
        var whatsNew = "Initial release from $repoSlug"
        var apkUrl = ""
        var apkSize = 0L

        val relObj = releaseJsonStr?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (relObj != null) {
            val tag = relObj.optString("tag_name").ifBlank { relObj.optString("name") }
            if (tag.isNotBlank()) {
                versionName = tag.removePrefix("v").removePrefix("V").take(36).ifBlank { "1.0.0" }
                versionCode = parseVersionCodeFromTag(tag, 1L)
            }
            val body = relObj.optString("body")
            if (body.isNotBlank() && body != "null") {
                whatsNew = body.trim().take(900)
            }
            val assets = relObj.optJSONArray("assets") ?: JSONArray()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name")
                if (assetName.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }

        val combinedText = "$niceName $finalDesc ${topics.joinToString(" ")}"
        val genre = inferGenre(combinedText, isGame = true)
        val usesAi = combinedText.contains("gemini", ignoreCase = true) ||
            combinedText.contains("ai", ignoreCase = true)
        val pkgName = "com.aistudio.${repoSlug.replace("/", ".").lowercase().replace(Regex("[^a-z0-9.]"), "")}"
            .take(120)
        val hasWebHomepageFallback = apkUrl.isBlank() && homepageUrl.isNotBlank()

        return ImportedListingDraft(
            detectedSourceType = DetectedSourceType.GITHUB_REPO,
            appType = if (hasWebHomepageFallback) AppType.WEB_GAME_URL else AppType.ANDROID_GAME_APK,
            isGame = true,
            name = niceName,
            tagline = repoDesc.take(110).ifBlank { "Built with Google AI Studio • $repoSlug" },
            description = finalDesc,
            category = genre,
            packageName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            whatsNew = whatsNew,
            webUrl = if (hasWebHomepageFallback) homepageUrl else "",
            apkUrl = apkUrl,
            sha256Hash = "",
            sizeBytes = apkSize,
            permissions = emptyList(),
            iconUrl = avatarUrl,
            githubRepo = repoSlug,
            sourceLink = "https://github.com/$repoSlug",
            embeddable = hasWebHomepageFallback,
            usesAi = usesAi,
            needsInternet = true,
            statusNote = when {
                apkUrl.isNotBlank() ->
                    "GitHub release $versionName found with attached APK asset."
                hasWebHomepageFallback ->
                    "GitHub repo links to live HTTPS site ($homepageUrl) — ready for Play & Offline Download."
                else ->
                    "GitHub repository loaded, but no .apk release was found yet. Publish a GitHub Release with an .apk or paste a direct .apk / Cloud Run URL."
            },
        )
    }

    suspend fun importFromWebUrl(rawUrl: String): Result<ImportedListingDraft> = withContext(Dispatchers.IO) {
        val url = extractNormalizedLink(rawUrl)
        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Web game URL must start with https://"))
        }
        val aiStudioKind = classifyAiStudioLink(url)
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "MikeVault/1.0 (Android Store Importer)")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val finalHost = response.request.url.host.lowercase()
                val redirectedToGoogleLogin = finalHost == "accounts.google.com" ||
                    finalHost.endsWith(".accounts.google.com")
                if (aiStudioKind != AiStudioLinkKind.NONE && (response.code == 401 || response.code == 403 || redirectedToGoogleLogin)) {
                    return@withContext Result.success(buildUnpublishedAiStudioDraft(url, aiStudioKind))
                }
                val xfo = response.header("X-Frame-Options")?.lowercase().orEmpty()
                val csp = response.header("Content-Security-Policy")?.lowercase().orEmpty()
                val blocksFrame = xfo.contains("deny") || xfo.contains("sameorigin") ||
                    (csp.contains("frame-ancestors") && !csp.contains("frame-ancestors *"))
                val embeddable = response.code in 200..399 && !blocksFrame
                val html = response.body?.string()?.take(250_000).orEmpty()
                if (response.code >= 400) {
                    if (aiStudioKind != AiStudioLinkKind.NONE) {
                        return@withContext Result.success(buildUnpublishedAiStudioDraft(url, aiStudioKind))
                    }
                    return@withContext Result.failure(
                        IllegalStateException("Web link returned HTTP ${response.code}. If this game isn't published yet, export its ZIP from Google AI Studio and upload it on the ZIP / Code tab.")
                    )
                }
                val parsed = parseHtmlMetadata(
                    baseUrl = if (redirectedToGoogleLogin) url else finalUrl,
                    html = html,
                    embeddable = embeddable,
                    httpStatus = response.code,
                )
                val looksLikeSignInPage = redirectedToGoogleLogin ||
                    parsed.name.startsWith("Sign in", ignoreCase = true) ||
                    parsed.name.contains("Google Accounts", ignoreCase = true)
                if (looksLikeSignInPage && aiStudioKind != AiStudioLinkKind.NONE) {
                    return@withContext Result.success(buildUnpublishedAiStudioDraft(url, aiStudioKind))
                }
                if (aiStudioKind == AiStudioLinkKind.SHARED_PREVIEW) {
                    return@withContext Result.success(
                        parsed.copy(
                            statusNote = "Unpublished AI Studio shared preview ready — no Cloud Run deploy needed."
                        )
                    )
                }
                Result.success(parsed)
            }
        } catch (e: Exception) {
            if (aiStudioKind != AiStudioLinkKind.NONE) {
                return@withContext Result.success(buildUnpublishedAiStudioDraft(url, aiStudioKind))
            }
            Result.failure(IllegalStateException("Could not reach $url: ${e.localizedMessage ?: "Network error"}"))
        }
    }

    suspend fun importFromGitHubRepo(
        context: Context,
        rawRepoOrUrl: String,
        verifyApkAsset: Boolean = true,
    ): Result<ImportedListingDraft> = withContext(Dispatchers.IO) {
        val slug = parseGitHubRepoSlug(rawRepoOrUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid GitHub link (https://github.com/owner/repo) or owner/repo.")
            )
        try {
            val (repoCode, repoJson) = fetchTextWithStatus(
                "https://api.github.com/repos/$slug",
                accept = "application/vnd.github+json",
            )
            if (repoJson == null) {
                val reason = when (repoCode) {
                    404 -> "GitHub returned 404 for '$slug'. Make sure the repository exists and is Public (Private repos are hidden from unauthenticated lookups), or paste a Cloud Run https:// URL / direct .apk link instead."
                    403, 429 -> "GitHub API rate limit reached (HTTP $repoCode). Try again shortly or paste a Cloud Run https:// URL / direct .apk link."
                    else -> "Could not read GitHub repository '$slug' (HTTP $repoCode)."
                }
                return@withContext Result.failure(IllegalStateException(reason))
            }

            val readmeText = fetchGitHubReadme(slug)
            var releaseJson = fetchText("https://api.github.com/repos/$slug/releases/latest", accept = "application/vnd.github+json")
            if (!hasApkAsset(releaseJson)) {
                val listJson = fetchText("https://api.github.com/repos/$slug/releases?per_page=10", accept = "application/vnd.github+json")
                val fallbackRelease = findFirstReleaseWithApk(listJson)
                if (fallbackRelease != null) {
                    releaseJson = fallbackRelease
                }
            }
            var draft = parseGitHubJsonMetadata(slug, repoJson, readmeText, releaseJson)

            if (verifyApkAsset && draft.apkUrl.startsWith("https://", ignoreCase = true)) {
                val verified = downloadAndInspectRemoteApk(context, draft.apkUrl)
                verified.onSuccess { meta ->
                    draft = draft.copy(
                        packageName = meta.packageName.ifBlank { draft.packageName },
                        versionName = meta.versionName.ifBlank { draft.versionName },
                        versionCode = meta.versionCode.coerceAtLeast(draft.versionCode),
                        sizeBytes = meta.sizeBytes,
                        sha256Hash = meta.sha256Hash,
                        permissions = meta.permissions,
                        statusNote = "Verified APK ${meta.packageName} v${meta.versionName} (SHA-256: ${meta.sha256Hash.take(12)}...)",
                    )
                }
            }
            Result.success(draft)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("GitHub import failed for $slug: ${e.localizedMessage ?: "Network error"}"))
        }
    }

    suspend fun importFromDirectApkUrl(
        context: Context,
        rawApkUrl: String,
    ): Result<ImportedListingDraft> = withContext(Dispatchers.IO) {
        val url = rawApkUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("APK link must start with https://"))
        }
        try {
            val meta = downloadAndInspectRemoteApk(context, url).getOrElse { err ->
                return@withContext Result.failure(err)
            }
            val fileSlug = runCatching {
                URI(url).path.substringAfterLast('/').removeSuffix(".apk")
            }.getOrNull().orEmpty()
            val niceName = fileSlug
                .replace(Regex("[-_]?(release|debug|unsigned|universal).*$", RegexOption.IGNORE_CASE), "")
                .replace('-', ' ')
                .replace('_', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                .ifBlank { meta.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() } }
                .ifBlank { "Android Game" }
                .take(80)
            val ghSlug = parseGitHubRepoSlug(url).orEmpty()

            Result.success(
                ImportedListingDraft(
                    detectedSourceType = DetectedSourceType.DIRECT_APK_URL,
                    appType = AppType.ANDROID_GAME_APK,
                    isGame = true,
                    name = niceName,
                    tagline = "Verified Android APK • ${ApkInspectorAndInstaller.formatBytes(meta.sizeBytes)}",
                    description = "Installable Android package (${meta.packageName}) verified with SHA-256 checksum.",
                    category = inferGenre(niceName, isGame = true),
                    packageName = meta.packageName.ifBlank { sanitizePackageName(niceName) },
                    versionName = meta.versionName.ifBlank { "1.0.0" },
                    versionCode = meta.versionCode.coerceAtLeast(1L),
                    whatsNew = "Direct APK v${meta.versionName}",
                    webUrl = "",
                    apkUrl = url,
                    sha256Hash = meta.sha256Hash,
                    sizeBytes = meta.sizeBytes,
                    permissions = meta.permissions,
                    iconUrl = "",
                    githubRepo = ghSlug,
                    sourceLink = url,
                    embeddable = false,
                    usesAi = false,
                    needsInternet = true,
                    statusNote = "Verified APK ${meta.packageName} v${meta.versionName} (${ApkInspectorAndInstaller.formatBytes(meta.sizeBytes)})",
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("APK import failed: ${e.localizedMessage ?: "Network error"}"))
        }
    }

    private fun hasApkAsset(releaseJsonStr: String?): Boolean {
        if (releaseJsonStr.isNullOrBlank()) return false
        return runCatching {
            val assets = JSONObject(releaseJsonStr).optJSONArray("assets") ?: return false
            (0 until assets.length()).any { idx ->
                assets.optJSONObject(idx)?.optString("name")?.endsWith(".apk", ignoreCase = true) == true
            }
        }.getOrDefault(false)
    }

    private fun findFirstReleaseWithApk(releasesArrayJsonStr: String?): String? {
        if (releasesArrayJsonStr.isNullOrBlank()) return null
        return runCatching {
            val arr = JSONArray(releasesArrayJsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val assets = obj.optJSONArray("assets") ?: continue
                val hasApk = (0 until assets.length()).any { idx ->
                    assets.optJSONObject(idx)?.optString("name")?.endsWith(".apk", ignoreCase = true) == true
                }
                if (hasApk) return@runCatching obj.toString()
            }
            null
        }.getOrNull()
    }

    suspend fun downloadAndInspectRemoteApk(
        context: Context,
        apkUrl: String,
        expectedPackageName: String? = null,
        minVersionCode: Long? = null,
    ): Result<ParsedApkMetadata> = withContext(Dispatchers.IO) {
        if (!apkUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("APK URL must use HTTPS."))
        }
        val cacheDir = File(context.cacheDir, "verified_remote_apks").apply { mkdirs() }
        val tempFile = File(cacheDir, "release_${System.currentTimeMillis()}.apk")
        try {
            val req = Request.Builder()
                .url(apkUrl)
                .header("User-Agent", "MikeVault/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("APK download returned HTTP ${resp.code}"))
                }
                val body = resp.body?.byteStream()
                    ?: return@withContext Result.failure(IllegalStateException("APK asset body is empty."))
                body.use { input ->
                    FileOutputStream(tempFile).use { out -> input.copyTo(out) }
                }
            }
            val sizeBytes = tempFile.length()
            val sha256 = ApkInspectorAndInstaller.sha256File(tempFile)
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS
            @Suppress("DEPRECATION")
            val pkgInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(tempFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(tempFile.absolutePath, flags)
            }
            if (pkgInfo == null) {
                return@withContext Result.failure(IllegalArgumentException("Downloaded asset is not a valid Android APK."))
            }
            val pkgName = pkgInfo.packageName.orEmpty()
            val vName = pkgInfo.versionName ?: "1.0.0"
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }.coerceAtLeast(1L)

            if (!expectedPackageName.isNullOrBlank() && pkgName != expectedPackageName) {
                return@withContext Result.failure(
                    IllegalArgumentException("APK package mismatch: expected '$expectedPackageName', found '$pkgName'.")
                )
            }
            if (minVersionCode != null && vCode <= minVersionCode) {
                return@withContext Result.failure(
                    IllegalArgumentException("Rejected version code $vCode: must be higher than current version $minVersionCode.")
                )
            }

            val perms = pkgInfo.requestedPermissions?.toList()?.distinct()?.take(60) ?: emptyList()
            Result.success(
                ParsedApkMetadata(
                    packageName = pkgName,
                    versionName = vName,
                    versionCode = vCode,
                    sizeBytes = sizeBytes,
                    sha256Hash = sha256,
                    permissions = perms,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile.delete()
        }
    }

    private fun fetchGitHubReadme(slug: String): String? {
        val apiJson = fetchText("https://api.github.com/repos/$slug/readme", accept = "application/vnd.github+json")
        if (apiJson != null) {
            runCatching {
                val obj = JSONObject(apiJson)
                val encoded = obj.optString("content").replace("\n", "").replace("\r", "")
                if (encoded.isNotBlank()) {
                    return String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                }
            }
        }
        return fetchText("https://raw.githubusercontent.com/$slug/HEAD/README.md")
    }

    private fun fetchText(url: String, accept: String? = null): String? =
        fetchTextWithStatus(url, accept).second

    private fun fetchTextWithStatus(url: String, accept: String? = null): Pair<Int, String?> {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", "MikeVault/1.0")
            if (accept != null) builder.header("Accept", accept)
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (resp.isSuccessful) resp.code to resp.body?.string() else resp.code to null
            }
        } catch (_: Exception) {
            0 to null
        }
    }

    private fun extractMetaContent(html: String, attrName: String, attrValue: String): String? {
        val pattern = Regex(
            "<meta\\s+[^>]*$attrName\\s*=\\s*[\"']${Regex.escape(attrValue)}[\"'][^>]*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val tag = pattern.find(html)?.value ?: return null
        val contentPattern = Regex("content\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        return contentPattern.find(tag)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()
    }

    private fun extractIconHref(html: String): String? {
        val linkMatches = Regex("<link\\s+[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
        for (m in linkMatches) {
            val tag = m.value
            val rel = Regex("rel\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
            if (rel.contains("icon") || rel.contains("apple-touch-icon")) {
                val href = Regex("href\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
                    .find(tag)?.groupValues?.getOrNull(1)?.trim()
                if (!href.isNullOrBlank()) return href
            }
        }
        return null
    }

    private fun resolveUrl(baseUrl: String, candidate: String): String? {
        return try {
            val resolved = URI(baseUrl).resolve(candidate).toString()
            if (resolved.startsWith("https://", ignoreCase = true)) resolved else null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeHtmlEntities(input: String): String =
        input.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
}
