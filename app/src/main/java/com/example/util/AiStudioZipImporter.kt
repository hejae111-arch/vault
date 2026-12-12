package com.example.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class InspectedAiStudioZip(
    val uri: Uri,
    val fileName: String,
    val title: String,
    val description: String,
    val category: String,
    val packageName: String,
    val usesAi: Boolean,
    val fileCount: Int,
    val totalBytes: Long,
    val entryHtmlPath: String,
    val requiresTsxRuntime: Boolean,
    val isPrebuiltDist: Boolean,
)

object AiStudioZipImporter {
    const val MAX_ZIP_FILES = 300
    const val MAX_ZIP_UNCOMPRESSED_BYTES = 25L * 1024L * 1024L

    private val BLOCKED_EXTENSIONS = setOf(
        ".dex", ".jar", ".so", ".apk", ".aab", ".exe", ".dll", ".dylib", ".sh", ".bat", ".cmd", ".ps1", ".class",
    )
    private val IGNORED_SEGMENTS = setOf("__MACOSX", ".git", "node_modules", ".vscode", ".idea")
    private val IGNORED_FILES = setOf(".DS_Store", "Thumbs.db", "desktop.ini")
    private val PREBUILT_DIRS = listOf("dist", "build", "out", "public_html")

    fun isZipFileNameOrMime(fileName: String?, mimeType: String?): Boolean {
        val name = fileName?.lowercase().orEmpty()
        val mime = mimeType?.lowercase().orEmpty()
        return name.endsWith(".zip") ||
            mime == "application/zip" ||
            mime == "application/x-zip-compressed" ||
            mime == "multipart/x-zip"
    }

    fun looksLikeReactOrTsxCode(rawCode: String): Boolean {
        val trimmed = rawCode.trim()
        if (trimmed.isBlank()) return false
        if (trimmed.contains("<!doctype", ignoreCase = true) || trimmed.contains("<html", ignoreCase = true)) {
            return false
        }
        val hasModuleSyntax = Regex("""^\s*(import|export)\s+""", RegexOption.MULTILINE).containsMatchIn(trimmed)
        val hasReactHints = trimmed.contains("from 'react'") ||
            trimmed.contains("from \"react\"") ||
            trimmed.contains("React.FC") ||
            trimmed.contains("useState") ||
            trimmed.contains("useEffect") ||
            trimmed.contains("export default")
        val hasJsx = Regex("""<[A-Za-z][A-Za-z0-9]*[\s/>]""").containsMatchIn(trimmed)
        return hasModuleSyntax && (hasReactHints || hasJsx)
    }

    fun extractTitleFromTsxCode(rawCode: String, fallback: String = "AI Studio Game"): String {
        val heading = Regex("""<h1[^>]*>([^<{]{2,60})</h1>""", RegexOption.IGNORE_CASE)
            .find(rawCode)?.groupValues?.getOrNull(1)?.trim()
        if (!heading.isNullOrBlank()) return heading
        val fnName = Regex("""export\s+default\s+(?:function|class)\s+([A-Z][A-Za-z0-9]{1,50})""")
            .find(rawCode)?.groupValues?.getOrNull(1)
        if (!fnName.isNullOrBlank() && !fnName.equals("App", ignoreCase = true) && !fnName.equals("Game", ignoreCase = true)) {
            return fnName.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").trim()
        }
        return fallback
    }

    fun getDisplayNameAndMime(context: Context, uri: Uri): Pair<String, String?> {
        var displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "project.zip"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
            }
        }
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        return displayName to mime
    }

    suspend fun inspectZipUri(context: Context, uri: Uri): Result<InspectedAiStudioZip> = withContext(Dispatchers.IO) {
        val (fileName, _) = getDisplayNameAndMime(context, uri)
        val tempStage = File(context.cacheDir, "aistudio_zip_inspect_${System.currentTimeMillis()}")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open the selected ZIP file."))
            stream.use { input ->
                val extracted = extractZipSafely(input, tempStage).getOrElse { return@withContext Result.failure(it) }
                val summary = analyzeExtractedProject(tempStage, extracted, uri, fileName)
                Result.success(summary)
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Could not read ZIP archive: ${e.localizedMessage ?: "Invalid ZIP"}"))
        } finally {
            tempStage.deleteRecursively()
        }
    }

    suspend fun inspectZipFile(
        context: Context,
        zipFile: File,
        displayName: String = zipFile.name,
    ): Result<InspectedAiStudioZip> = withContext(Dispatchers.IO) {
        val tempStage = File(context.cacheDir, "aistudio_zip_inspect_${System.currentTimeMillis()}")
        try {
            FileInputStream(zipFile).use { input ->
                val extracted = extractZipSafely(input, tempStage).getOrElse { return@withContext Result.failure(it) }
                val summary = analyzeExtractedProject(tempStage, extracted, Uri.fromFile(zipFile), displayName)
                Result.success(summary)
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Could not read ZIP archive: ${e.localizedMessage ?: "Invalid ZIP"}"))
        } finally {
            tempStage.deleteRecursively()
        }
    }

    suspend fun saveZipUriAsLocalBundle(
        context: Context,
        uri: Uri,
        appId: String,
        appName: String,
        versionName: String = "1.0.0",
        versionCode: Long = 1L,
    ): Result<Pair<OfflineWebGameRecord, Boolean>> = withContext(Dispatchers.IO) {
        val (fileName, _) = getDisplayNameAndMime(context, uri)
        val rawExtractDir = File(context.cacheDir, "aistudio_zip_raw_${System.currentTimeMillis()}")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open the selected ZIP file."))
            stream.use { input ->
                val extracted = extractZipSafely(input, rawExtractDir).getOrElse { return@withContext Result.failure(it) }
                saveExtractedFilesAsLocalBundle(
                    context = context,
                    rawRoot = rawExtractDir,
                    extractedPaths = extracted,
                    sourceFileName = fileName,
                    appId = appId,
                    appName = appName,
                    versionName = versionName,
                    versionCode = versionCode,
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            rawExtractDir.deleteRecursively()
        }
    }

    suspend fun saveZipFileAsLocalBundle(
        context: Context,
        zipFile: File,
        appId: String,
        appName: String,
        versionName: String = "1.0.0",
        versionCode: Long = 1L,
    ): Result<Pair<OfflineWebGameRecord, Boolean>> = withContext(Dispatchers.IO) {
        val rawExtractDir = File(context.cacheDir, "aistudio_zip_raw_${System.currentTimeMillis()}")
        try {
            FileInputStream(zipFile).use { input ->
                val extracted = extractZipSafely(input, rawExtractDir).getOrElse { return@withContext Result.failure(it) }
                saveExtractedFilesAsLocalBundle(
                    context = context,
                    rawRoot = rawExtractDir,
                    extractedPaths = extracted,
                    sourceFileName = zipFile.name,
                    appId = appId,
                    appName = appName,
                    versionName = versionName,
                    versionCode = versionCode,
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            rawExtractDir.deleteRecursively()
        }
    }

    suspend fun savePastedReactOrTsxGame(
        context: Context,
        appId: String,
        appName: String,
        tsxCode: String,
        versionName: String = "1.0.0",
        versionCode: Long = 1L,
    ): Result<OfflineWebGameRecord> = withContext(Dispatchers.IO) {
        val rawDir = File(context.cacheDir, "aistudio_tsx_raw_${System.currentTimeMillis()}")
        try {
            rawDir.mkdirs()
            val safeTitle = appName.ifBlank { extractTitleFromTsxCode(tsxCode) }
            File(rawDir, "App.tsx").writeText(tsxCode.trim(), Charsets.UTF_8)
            File(rawDir, "index.tsx").writeText(
                """
                import React from 'react';
                import { createRoot } from 'react-dom/client';
                import App from './App.tsx';
                const rootEl = document.getElementById('root');
                if (rootEl) {
                  createRoot(rootEl).render(React.createElement(App));
                }
                """.trimIndent(),
                Charsets.UTF_8,
            )
            File(rawDir, "index.html").writeText(buildDefaultMountHtml(safeTitle, "./index.tsx"), Charsets.UTF_8)
            val saved = saveExtractedFilesAsLocalBundle(
                context = context,
                rawRoot = rawDir,
                extractedPaths = listOf("App.tsx", "index.tsx", "index.html"),
                sourceFileName = "$safeTitle.tsx",
                appId = appId,
                appName = safeTitle,
                versionName = versionName,
                versionCode = versionCode,
            ).getOrElse { return@withContext Result.failure(it) }
            Result.success(saved.first)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            rawDir.deleteRecursively()
        }
    }

    internal fun extractZipSafely(inputStream: InputStream, destRoot: File): Result<List<String>> {
        destRoot.mkdirs()
        val canonicalRoot = destRoot.canonicalPath
        val extracted = mutableListOf<String>()
        var totalBytes = 0L
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                try {
                    if (entry.isDirectory) continue
                    val normalized = normalizeZipEntryPath(entry.name) ?: continue
                    val lower = normalized.lowercase()
                    if (BLOCKED_EXTENSIONS.any { lower.endsWith(it) }) continue

                    if (extracted.size >= MAX_ZIP_FILES) {
                        return Result.failure(
                            IllegalArgumentException("ZIP archive has more than $MAX_ZIP_FILES files. Export without node_modules or upload the built dist folder.")
                        )
                    }

                    val targetFile = File(destRoot, normalized)
                    val canonicalTarget = targetFile.canonicalPath
                    if (!canonicalTarget.startsWith("$canonicalRoot${File.separator}")) {
                        return Result.failure(SecurityException("Blocked unsafe path inside ZIP archive: ${entry.name}"))
                    }
                    targetFile.parentFile?.mkdirs()

                    targetFile.outputStream().use { out ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            if (totalBytes > MAX_ZIP_UNCOMPRESSED_BYTES) {
                                return Result.failure(
                                    IllegalArgumentException("ZIP contents exceed the 25 MB limit. Remove unused media or node_modules and try again.")
                                )
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                    extracted.add(normalized)
                } finally {
                    zis.closeEntry()
                }
            }
        }

        if (extracted.isEmpty()) {
            return Result.failure(IllegalArgumentException("No usable web game files were found inside the ZIP archive."))
        }
        return Result.success(extracted)
    }

    private fun normalizeZipEntryPath(rawName: String): String? {
        val slashNormalized = rawName.replace('\\', '/').trim().trimStart('/')
        if (slashNormalized.isBlank()) return null
        val segments = slashNormalized.split('/').filter { it.isNotBlank() && it != "." }
        if (segments.isEmpty()) return null
        if (segments.any { it == ".." }) return null
        if (segments.any { it in IGNORED_SEGMENTS }) return null
        if (segments.last() in IGNORED_FILES) return null
        return segments.joinToString("/")
    }

    private data class ProjectLayout(
        val contentPrefix: String,
        val entryHtmlRelative: String?,
        val fallbackTsxEntryRelative: String?,
        val isPrebuiltDist: Boolean,
        val metadataRootPrefix: String,
    )

    private fun detectProjectLayout(paths: List<String>): ProjectLayout {
        val topSegments = paths.map { it.substringBefore('/') }.toSet()
        val commonTopFolder = if (topSegments.size == 1 && paths.all { it.contains('/') }) {
            "${topSegments.first()}/"
        } else {
            ""
        }

        // 1. Prefer a prebuilt dist/build/out folder with index.html if present
        for (dirName in PREBUILT_DIRS) {
            val candidatePrefix = "$commonTopFolder$dirName/"
            val exactIndex = "${candidatePrefix}index.html"
            if (paths.any { it.equals(exactIndex, ignoreCase = true) }) {
                val actual = paths.first { it.equals(exactIndex, ignoreCase = true) }
                return ProjectLayout(
                    contentPrefix = actual.substringBeforeLast('/') + "/",
                    entryHtmlRelative = "index.html",
                    fallbackTsxEntryRelative = null,
                    isPrebuiltDist = true,
                    metadataRootPrefix = commonTopFolder,
                )
            }
        }

        // 2. Otherwise pick shallowest index.html
        val indexCandidates = paths
            .filter { it.substringAfterLast('/').equals("index.html", ignoreCase = true) }
            .sortedBy { it.count { c -> c == '/' } }
        if (indexCandidates.isNotEmpty()) {
            val chosen = indexCandidates.first()
            val prefix = if (chosen.contains('/')) chosen.substringBeforeLast('/') + "/" else ""
            return ProjectLayout(
                contentPrefix = prefix,
                entryHtmlRelative = chosen.substringAfterLast('/'),
                fallbackTsxEntryRelative = null,
                isPrebuiltDist = false,
                metadataRootPrefix = commonTopFolder.ifBlank { prefix },
            )
        }

        // 3. Any shallowest .html file
        val htmlCandidates = paths
            .filter { it.lowercase().endsWith(".html") || it.lowercase().endsWith(".htm") }
            .sortedBy { it.count { c -> c == '/' } }
        if (htmlCandidates.isNotEmpty()) {
            val chosen = htmlCandidates.first()
            val prefix = if (chosen.contains('/')) chosen.substringBeforeLast('/') + "/" else ""
            return ProjectLayout(
                contentPrefix = prefix,
                entryHtmlRelative = chosen.substringAfterLast('/'),
                fallbackTsxEntryRelative = null,
                isPrebuiltDist = false,
                metadataRootPrefix = commonTopFolder.ifBlank { prefix },
            )
        }

        // 4. Raw TSX/JSX archive without index.html (e.g., zipped source folder)
        val tsxOrder = listOf("src/main.tsx", "src/index.tsx", "index.tsx", "main.tsx", "src/App.tsx", "App.tsx", "App.jsx")
        val relativeToTop = paths.map { it.removePrefix(commonTopFolder) }
        val matchedTsx = tsxOrder.firstOrNull { candidate ->
            relativeToTop.any { it.equals(candidate, ignoreCase = true) }
        } ?: relativeToTop.firstOrNull {
            val l = it.lowercase()
            l.endsWith(".tsx") || l.endsWith(".jsx")
        }
        return ProjectLayout(
            contentPrefix = commonTopFolder,
            entryHtmlRelative = null,
            fallbackTsxEntryRelative = matchedTsx,
            isPrebuiltDist = false,
            metadataRootPrefix = commonTopFolder,
        )
    }

    private fun readOptionalJson(root: File, prefix: String, fileName: String): JSONObject? {
        val file = File(root, "$prefix$fileName").takeIf { it.exists() && it.isFile }
            ?: File(root, fileName).takeIf { it.exists() && it.isFile }
            ?: return null
        return runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    private fun findTsxEntryInHtml(html: String): String? {
        val scriptRegex = Regex(
            """<script[^>]+src\s*=\s*["']([^"']+\.(?:tsx|ts|jsx)(?:\?[^"']*)?)["'][^>]*>\s*</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        return scriptRegex.find(html)?.groupValues?.getOrNull(1)?.substringBefore('?')?.trim()
    }

    private fun isGenericTemplateTitle(title: String?): Boolean {
        if (title.isNullOrBlank()) return true
        val lower = title.trim().lowercase()
        return lower in setOf(
            "document",
            "react app",
            "vite app",
            "vite + react",
            "vite + react + ts",
            "vite + ts",
            "google ai studio app",
            "my google ai studio app",
            "ai studio app",
            "index",
        )
    }

    private fun analyzeExtractedProject(
        rawRoot: File,
        extractedPaths: List<String>,
        uri: Uri,
        sourceFileName: String,
    ): InspectedAiStudioZip {
        val layout = detectProjectLayout(extractedPaths)
        val scopedPaths = extractedPaths.filter { it.startsWith(layout.contentPrefix) }
        val totalBytes = scopedPaths.sumOf { File(rawRoot, it).length() }

        val metadataJson = readOptionalJson(rawRoot, layout.metadataRootPrefix, "metadata.json")
        val packageJson = readOptionalJson(rawRoot, layout.metadataRootPrefix, "package.json")
        val entryHtmlFile = layout.entryHtmlRelative?.let { File(rawRoot, "${layout.contentPrefix}$it") }
        val entryHtmlText = entryHtmlFile?.takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty()

        val requiresTsx = when {
            layout.isPrebuiltDist -> false
            layout.entryHtmlRelative == null && layout.fallbackTsxEntryRelative != null -> true
            entryHtmlText.isNotBlank() -> findTsxEntryInHtml(entryHtmlText) != null
            else -> false
        }

        val htmlInfo = if (entryHtmlText.isNotBlank()) {
            StudioImporter.extractLocalHtmlInfo(entryHtmlText, sourceFileName)
        } else {
            null
        }
        val metaName = metadataJson?.optString("name")?.trim()?.takeIf { !isGenericTemplateTitle(it) }
        val pkgName = packageJson?.optString("name")?.trim()?.takeIf { !isGenericTemplateTitle(it) }
            ?.let { StudioImporter.prettifyFileName("$it.zip", fallback = it) }
        val htmlName = htmlInfo?.title?.takeIf { !isGenericTemplateTitle(it) }
        val title = listOfNotNull(metaName, htmlName, pkgName)
            .firstOrNull { it.isNotBlank() }
            ?: StudioImporter.prettifyFileName(sourceFileName, fallback = "AI Studio Game")

        val metaDesc = metadataJson?.optString("description")?.trim()?.takeIf { it.isNotBlank() }
        val pkgDesc = packageJson?.optString("description")?.trim()?.takeIf { it.isNotBlank() }
        val description = listOfNotNull(metaDesc, pkgDesc, htmlInfo?.description)
            .firstOrNull { it.isNotBlank() }
            ?: "Unpublished Google AI Studio project imported directly into Mike Vault."

        val depsText = packageJson?.optJSONObject("dependencies")?.toString().orEmpty()
        val combined = "$title $description $depsText ${entryHtmlText.take(4000)}"
        val usesAi = combined.contains("gemini", ignoreCase = true) ||
            combined.contains("@google/genai", ignoreCase = true) ||
            combined.contains("generativelanguage", ignoreCase = true)

        val entryDisplay = layout.entryHtmlRelative ?: layout.fallbackTsxEntryRelative ?: "index.html"
        return InspectedAiStudioZip(
            uri = uri,
            fileName = sourceFileName,
            title = title.take(80),
            description = description.take(2000),
            category = StudioImporter.inferGenre(combined, isGame = true),
            packageName = StudioImporter.sanitizePackageName(title, "com.mikevault.local"),
            usesAi = usesAi,
            fileCount = scopedPaths.size,
            totalBytes = totalBytes,
            entryHtmlPath = entryDisplay,
            requiresTsxRuntime = requiresTsx,
            isPrebuiltDist = layout.isPrebuiltDist,
        )
    }

    private fun saveExtractedFilesAsLocalBundle(
        context: Context,
        rawRoot: File,
        extractedPaths: List<String>,
        sourceFileName: String,
        appId: String,
        appName: String,
        versionName: String,
        versionCode: Long,
    ): Result<Pair<OfflineWebGameRecord, Boolean>> {
        val layout = detectProjectLayout(extractedPaths)
        if (layout.entryHtmlRelative == null && layout.fallbackTsxEntryRelative == null) {
            return Result.failure(
                IllegalArgumentException("Could not find index.html or App.tsx in $sourceFileName.")
            )
        }

        val packageJson = readOptionalJson(rawRoot, layout.metadataRootPrefix, "package.json")
        val targetDir = WebGameDownloader.getGameDir(context, appId)
        val stageDir = File(context.cacheDir, "offline_zip_stage_${System.currentTimeMillis()}")
        val filesDir = File(stageDir, "site").apply { mkdirs() }

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val urlMapJson = JSONObject()
            val relativeFiles = mutableListOf<String>()
            var totalBytes = 0L

            val folderSegment = appId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "game" }
            val localBase = "https://${WebGameDownloader.LOCAL_BUNDLE_HOST}/games/$folderSegment/"
            val localIndexUrl = "${localBase}index.html"

            val scopedPaths = extractedPaths.filter { it.startsWith(layout.contentPrefix) }
            for (fullRel in scopedPaths) {
                val rel = fullRel.removePrefix(layout.contentPrefix).trimStart('/')
                if (rel.isBlank()) continue
                val src = File(rawRoot, fullRel)
                if (!src.exists() || !src.isFile) continue
                val dst = File(filesDir, rel)
                dst.parentFile?.mkdirs()
                val bytes = src.readBytes()
                dst.writeBytes(bytes)
                digest.update(bytes)
                totalBytes += bytes.size
                relativeFiles.add(rel)

                val mime = mimeForBundleFile(rel)
                registerPathInUrlMap(urlMapJson, localBase, rel, "site/$rel", mime)
            }

            // Synthesize index.html if the archive only contained App.tsx / main.tsx
            val originalEntryHtml = if (layout.entryHtmlRelative != null) {
                File(filesDir, layout.entryHtmlRelative).readText(Charsets.UTF_8)
            } else {
                val entryTsx = layout.fallbackTsxEntryRelative!!
                if (entryTsx.substringAfterLast('/').startsWith("App.", ignoreCase = true)) {
                    val mountCode = """
                        import React from 'react';
                        import { createRoot } from 'react-dom/client';
                        import App from './$entryTsx';
                        const rootEl = document.getElementById('root');
                        if (rootEl) {
                          createRoot(rootEl).render(React.createElement(App));
                        }
                    """.trimIndent()
                    val mountFile = File(filesDir, "__mv_entry.tsx")
                    mountFile.writeText(mountCode, Charsets.UTF_8)
                    relativeFiles.add("__mv_entry.tsx")
                    registerPathInUrlMap(urlMapJson, localBase, "__mv_entry.tsx", "site/__mv_entry.tsx", "text/plain")
                    buildDefaultMountHtml(appName.ifBlank { "AI Studio Game" }, "./__mv_entry.tsx")
                } else {
                    buildDefaultMountHtml(appName.ifBlank { "AI Studio Game" }, "./$entryTsx")
                }
            }

            val tsxEntry = if (layout.isPrebuiltDist) null else findTsxEntryInHtml(originalEntryHtml)
            val requiresTsxRuntime = tsxEntry != null
            val finalIndexHtml = if (tsxEntry != null) {
                buildTsxBootstrappedHtml(
                    originalHtml = originalEntryHtml,
                    entryScript = tsxEntry,
                    availableFiles = relativeFiles,
                    packageJson = packageJson,
                    localBase = localBase,
                )
            } else {
                ensureBaseHref(originalEntryHtml, localBase)
            }

            val indexBytes = finalIndexHtml.toByteArray(Charsets.UTF_8)
            File(stageDir, "index.html").writeBytes(indexBytes)
            File(stageDir, "standalone.html").writeBytes(indexBytes)

            val indexMeta = JSONObject().apply {
                put("file", "index.html")
                put("mime", "text/html")
            }
            WebGameDownloader.buildUrlKeys(localIndexUrl, localIndexUrl).forEach { urlMapJson.put(it, indexMeta) }
            WebGameDownloader.buildUrlKeys(localBase, localBase).forEach { urlMapJson.put(it, indexMeta) }
            urlMapJson.put("https://${WebGameDownloader.LOCAL_BUNDLE_HOST}/", indexMeta)
            urlMapJson.put("https://${WebGameDownloader.LOCAL_BUNDLE_HOST}/index.html", indexMeta)

            File(stageDir, "url_map.json").writeText(urlMapJson.toString())

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val now = System.currentTimeMillis()
            val record = OfflineWebGameRecord(
                appId = appId,
                appName = appName.ifBlank { "AI Studio Game" },
                webUrl = localIndexUrl,
                versionName = versionName.ifBlank { "1.0.0" },
                versionCode = versionCode.coerceAtLeast(1L),
                sizeBytes = maxOf(totalBytes, indexBytes.size.toLong()),
                assetCount = relativeFiles.size.coerceAtLeast(1),
                sha256Hash = sha256,
                downloadedAtMillis = now,
                hasPortableHtml = true,
            )

            val manifest = JSONObject().apply {
                put("appId", record.appId)
                put("appName", record.appName)
                put("webUrl", record.webUrl)
                put("versionName", record.versionName)
                put("versionCode", record.versionCode)
                put("sizeBytes", record.sizeBytes)
                put("assetCount", record.assetCount)
                put("sha256Hash", record.sha256Hash)
                put("downloadedAtMillis", record.downloadedAtMillis)
                put("requiresTsxRuntime", requiresTsxRuntime)
            }
            File(stageDir, "manifest.json").writeText(manifest.toString())

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            if (!stageDir.renameTo(targetDir)) {
                stageDir.copyRecursively(targetDir, overwrite = true)
                stageDir.deleteRecursively()
            }
            return Result.success(record to requiresTsxRuntime)
        } catch (e: Exception) {
            stageDir.deleteRecursively()
            return Result.failure(e)
        }
    }

    private fun registerPathInUrlMap(
        urlMapJson: JSONObject,
        localBase: String,
        relativePath: String,
        storedFile: String,
        mime: String,
    ) {
        val cleanRel = relativePath.trimStart('/')
        val meta = JSONObject().apply {
            put("file", storedFile)
            put("mime", mime)
        }
        val scopedUrl = "$localBase$cleanRel"
        val originUrl = "https://${WebGameDownloader.LOCAL_BUNDLE_HOST}/$cleanRel"
        urlMapJson.put(scopedUrl, meta)
        urlMapJson.put(originUrl, meta)
        urlMapJson.put("path:/$cleanRel", meta)
        val encodedRel = cleanRel.split('/').joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        if (encodedRel != cleanRel) {
            urlMapJson.put("$localBase$encodedRel", meta)
            urlMapJson.put("https://${WebGameDownloader.LOCAL_BUNDLE_HOST}/$encodedRel", meta)
            urlMapJson.put("path:/$encodedRel", meta)
        }
    }

    private fun mimeForBundleFile(relativePath: String): String {
        val lower = relativePath.lowercase()
        return when {
            lower.endsWith(".ts") || lower.endsWith(".tsx") || lower.endsWith(".jsx") -> "text/plain"
            lower.endsWith(".ico") -> "image/x-icon"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".ttf") -> "font/ttf"
            lower.endsWith(".otf") -> "font/otf"
            lower.endsWith(".glb") -> "model/gltf-binary"
            else -> WebGameDownloader.guessMimeType(relativePath)
        }
    }

    private fun ensureBaseHref(html: String, localBase: String): String {
        if (html.contains("<base", ignoreCase = true)) return html
        return if (html.contains("<head", ignoreCase = true)) {
            html.replaceFirst(
                Regex("<head([^>]*)>", RegexOption.IGNORE_CASE),
                "<head$1>\n  <base href=\"$localBase\">",
            )
        } else {
            "<base href=\"$localBase\">\n$html"
        }
    }

    private fun buildDefaultMountHtml(title: String, entryScript: String): String {
        val escapedTitle = title.replace("<", "&lt;").replace(">", "&gt;")
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <title>$escapedTitle</title>
              <script src="https://cdn.tailwindcss.com"></script>
            </head>
            <body class="bg-slate-950 text-white m-0 p-0">
              <div id="root"></div>
              <script type="module" src="$entryScript"></script>
            </body>
            </html>
        """.trimIndent()
    }

    internal fun buildTsxBootstrappedHtml(
        originalHtml: String,
        entryScript: String,
        availableFiles: List<String>,
        packageJson: JSONObject?,
        localBase: String,
    ): String {
        // Strip the raw <script type="module" src="...tsx|ts|jsx"> tag so the browser does not fail parsing TSX
        val scriptPattern = Regex(
            """<script[^>]+src\s*=\s*["']${Regex.escape(entryScript)}(?:\?[^"']*)?["'][^>]*>\s*</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        var html = scriptPattern.replaceFirst(originalHtml, "")
        html = ensureBaseHref(html, localBase)

        // Merge any existing importmap with sensible React + package.json defaults via esm.sh
        val importsObj = JSONObject()
        val existingMapRegex = Regex(
            """<script[^>]+type\s*=\s*["']importmap["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val existingMatch = existingMapRegex.find(html)
        if (existingMatch != null) {
            runCatching {
                val parsed = JSONObject(existingMatch.groupValues[1].trim()).optJSONObject("imports")
                parsed?.keys()?.forEach { key -> importsObj.put(key, parsed.getString(key)) }
            }
        }

        val defaultReactVer = extractCleanSemver(packageJson?.optJSONObject("dependencies")?.optString("react")) ?: "19"
        fun putIfMissing(key: String, url: String) {
            if (!importsObj.has(key)) importsObj.put(key, url)
        }
        putIfMissing("react", "https://esm.sh/react@$defaultReactVer")
        putIfMissing("react/jsx-runtime", "https://esm.sh/react@$defaultReactVer/jsx-runtime")
        putIfMissing("react/jsx-dev-runtime", "https://esm.sh/react@$defaultReactVer/jsx-runtime")
        putIfMissing("react-dom", "https://esm.sh/react-dom@$defaultReactVer?deps=react@$defaultReactVer")
        putIfMissing("react-dom/client", "https://esm.sh/react-dom@$defaultReactVer/client?deps=react@$defaultReactVer")

        val deps = packageJson?.optJSONObject("dependencies")
        deps?.keys()?.forEach { pkg ->
            if (pkg == "react" || pkg == "react-dom") return@forEach
            val ver = extractCleanSemver(deps.optString(pkg))
            val verSuffix = if (ver != null) "@$ver" else ""
            putIfMissing(pkg, "https://esm.sh/$pkg$verSuffix?deps=react@$defaultReactVer")
            putIfMissing("$pkg/", "https://esm.sh/$pkg$verSuffix/")
        }

        val mergedImportMapJson = JSONObject().put("imports", importsObj).toString()
        val importMapTag = "<script type=\"importmap\">\n$mergedImportMapJson\n</script>"
        html = if (existingMatch != null) {
            html.replaceRange(existingMatch.range, importMapTag)
        } else {
            insertInHead(html, importMapTag)
        }

        val envShim = """
            <script>
              window.process = window.process || { env: { NODE_ENV: 'production', API_KEY: '', GEMINI_API_KEY: '' } };
            </script>
        """.trimIndent()
        html = insertInHead(html, envShim)

        val usesTailwind = !html.contains("cdn.tailwindcss.com", ignoreCase = true) && (
            packageJson?.optJSONObject("devDependencies")?.has("tailwindcss") == true ||
                packageJson?.optJSONObject("dependencies")?.has("tailwindcss") == true
            )
        if (usesTailwind) {
            html = insertInHead(html, "<script src=\"https://cdn.tailwindcss.com\"></script>")
        }

        val filesJson = JSONArray(availableFiles).toString()
        val escapedEntry = JSONObject.quote(entryScript)
        val escapedBase = JSONObject.quote(localBase)
        val hasSrcFolder = availableFiles.any { it.startsWith("src/") }

        val loaderScript = """
            <div id="__mv_boot" style="position:fixed;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;background:#070d16;color:#e2e8f0;font-family:system-ui,-apple-system,sans-serif;padding:24px;text-align:center;z-index:999999;">
              <div style="font-size:15px;font-weight:600;margin-bottom:8px;color:#38bdf8;">Building AI Studio preview…</div>
              <div id="__mv_boot_msg" style="font-size:12px;color:#94a3b8;max-width:340px;">Compiling TypeScript &amp; React modules on-device</div>
            </div>
            <script type="module">
              const BASE = $escapedBase;
              const ENTRY = $escapedEntry;
              const FILES = new Set($filesJson);
              const HAS_SRC = $hasSrcFolder;
              const bootEl = document.getElementById('__mv_boot');
              const msgEl = document.getElementById('__mv_boot_msg');

              function showBootError(title, detail) {
                if (!bootEl) return;
                bootEl.innerHTML =
                  '<div style="max-width:420px;background:#0f172a;border:1px solid #334155;border-radius:14px;padding:18px;text-align:left;">' +
                  '<div style="color:#f87171;font-weight:700;font-size:14px;margin-bottom:6px;">' + title + '</div>' +
                  '<pre style="white-space:pre-wrap;word-break:break-word;font-size:11px;color:#cbd5e1;margin:0 0 10px 0;">' + detail + '</pre>' +
                  '<div style="font-size:11px;color:#94a3b8;">Tip: Raw AI Studio React/TSX ZIPs need internet on load to fetch React modules. Single-file HTML games and built dist/ ZIPs work 100% offline.</div>' +
                  '</div>';
              }

              window.addEventListener('error', (ev) => {
                if (bootEl && bootEl.isConnected && ev.message) {
                  showBootError('Preview runtime error', String(ev.message));
                }
              });

              async function loadTranspiler() {
                try {
                  const mod = await import('https://esm.sh/sucrase@3.35.0');
                  return (code, path) => {
                    const lower = path.toLowerCase();
                    const transforms = [];
                    if (lower.endsWith('.ts') || lower.endsWith('.tsx')) transforms.push('typescript');
                    if (lower.endsWith('.tsx') || lower.endsWith('.jsx')) transforms.push('jsx');
                    if (transforms.length === 0) return code;
                    return mod.transform(code, {
                      transforms,
                      jsxRuntime: 'automatic',
                      production: true,
                      filePath: path,
                    }).code;
                  };
                } catch (e1) {
                  const babelMod = await import('https://esm.sh/@babel/standalone@7.26.4');
                  const Babel = babelMod.default || babelMod;
                  return (code, path) => {
                    const lower = path.toLowerCase();
                    const presets = [];
                    if (lower.endsWith('.ts') || lower.endsWith('.tsx')) presets.push('typescript');
                    if (lower.endsWith('.tsx') || lower.endsWith('.jsx')) presets.push(['react', { runtime: 'automatic' }]);
                    if (presets.length === 0) return code;
                    return Babel.transform(code, { filename: path, presets }).code;
                  };
                }
              }

              function normalizePath(p) {
                const parts = p.replace(/^\/+/, '').split('/');
                const out = [];
                for (const part of parts) {
                  if (!part || part === '.') continue;
                  if (part === '..') out.pop();
                  else out.push(part);
                }
                return out.join('/');
              }

              function resolveLocal(spec, importer) {
                let raw = spec.split('?')[0].split('#')[0];
                let candidate = null;
                if (raw.startsWith('./') || raw.startsWith('../')) {
                  const dir = importer.includes('/') ? importer.slice(0, importer.lastIndexOf('/') + 1) : '';
                  candidate = normalizePath(dir + raw);
                } else if (raw.startsWith('/')) {
                  candidate = normalizePath(raw);
                } else if (raw.startsWith('@/')) {
                  candidate = normalizePath((HAS_SRC ? 'src/' : '') + raw.slice(2));
                } else {
                  return null;
                }
                const exts = ['', '.tsx', '.ts', '.jsx', '.js', '.mjs', '.json', '.css'];
                for (const ext of exts) {
                  if (FILES.has(candidate + ext)) return candidate + ext;
                }
                const idxExts = ['/index.tsx', '/index.ts', '/index.jsx', '/index.js'];
                for (const ext of idxExts) {
                  if (FILES.has(candidate + ext)) return candidate + ext;
                }
                return null;
              }

              const blobCache = new Map();
              const importRe = /((?:import|export)\s+(?:[\s\S]*?\s+from\s+)?|import\s*\(\s*)(['"])([^'"]+)\2/g;

              async function replaceAsync(str, regex, fn) {
                const matches = [];
                str.replace(regex, (...args) => { matches.push(args); return args[0]; });
                let result = '';
                let lastIndex = 0;
                for (const args of matches) {
                  const match = args[0];
                  const index = args[args.length - 2];
                  result += str.slice(lastIndex, index);
                  result += await fn(...args);
                  lastIndex = index + match.length;
                }
                result += str.slice(lastIndex);
                return result;
              }

              async function compileModule(relPath, transpile) {
                if (blobCache.has(relPath)) return blobCache.get(relPath);
                const promise = (async () => {
                  const resp = await fetch(BASE + relPath);
                  if (!resp.ok) throw new Error('Missing file: ' + relPath);
                  const raw = await resp.text();
                  const lower = relPath.toLowerCase();
                  if (lower.endsWith('.css')) {
                    const style = document.createElement('style');
                    style.setAttribute('data-mv-file', relPath);
                    style.textContent = raw;
                    document.head.appendChild(style);
                    return URL.createObjectURL(new Blob(['export default "";'], { type: 'text/javascript' }));
                  }
                  if (lower.endsWith('.json')) {
                    return URL.createObjectURL(new Blob(['export default ' + raw + ';'], { type: 'text/javascript' }));
                  }
                  const withEnv = raw.replace(/\bimport\.meta\.env\b/g, '({MODE:"production",DEV:false,PROD:true,BASE_URL:"./"})');
                  const js = transpile(withEnv, relPath);
                  const rewritten = await replaceAsync(js, importRe, async (full, prefix, quote, spec) => {
                    const resolved = resolveLocal(spec, relPath);
                    if (!resolved) return full;
                    const childBlob = await compileModule(resolved, transpile);
                    return prefix + quote + childBlob + quote;
                  });
                  return URL.createObjectURL(new Blob([rewritten], { type: 'text/javascript' }));
                })();
                blobCache.set(relPath, promise);
                return promise;
              }

              try {
                const transpile = await loadTranspiler();
                const entryPath = resolveLocal(ENTRY, 'index.html') || normalizePath(ENTRY);
                if (msgEl) msgEl.textContent = 'Launching ' + entryPath + '…';
                const entryUrl = await compileModule(entryPath, transpile);
                await import(entryUrl);
                if (bootEl) bootEl.remove();
              } catch (err) {
                showBootError('Could not launch AI Studio project', String(err && err.stack ? err.stack : err));
              }
            </script>
        """.trimIndent()

        return if (html.contains("</body>", ignoreCase = true)) {
            html.replaceFirst(Regex("</body>", RegexOption.IGNORE_CASE), "$loaderScript\n</body>")
        } else {
            "$html\n$loaderScript"
        }
    }

    private fun extractCleanSemver(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("^").removePrefix("~").removePrefix(">=").trim()
        return cleaned.takeIf { it.matches(Regex("""^\d+(?:\.\d+){0,2}(?:-[a-zA-Z0-9.-]+)?$""")) }
    }

    private fun insertInHead(html: String, snippet: String): String {
        return if (html.contains("<head", ignoreCase = true)) {
            html.replaceFirst(Regex("<head([^>]*)>", RegexOption.IGNORE_CASE), "<head$1>\n$snippet")
        } else {
            "$snippet\n$html"
        }
    }
}
