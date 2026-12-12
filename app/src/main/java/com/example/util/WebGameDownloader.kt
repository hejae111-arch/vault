package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class OfflineWebGameRecord(
    val appId: String,
    val appName: String,
    val webUrl: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val assetCount: Int,
    val sha256Hash: String,
    val downloadedAtMillis: Long,
    val hasPortableHtml: Boolean,
)

object WebGameDownloader {
    const val LOCAL_BUNDLE_HOST = "local.mikevault.app"
    const val MAX_LOCAL_HTML_BYTES = 10L * 1024L * 1024L
    private const val OFFLINE_DIR_NAME = "offline_games"
    private const val MAX_ASSETS = 32
    private const val MAX_TOTAL_BYTES = 25L * 1024L * 1024L

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun safeFolderName(appId: String): String =
        appId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "game" }

    fun buildLocalGameUrl(appId: String): String =
        "https://$LOCAL_BUNDLE_HOST/games/${safeFolderName(appId)}/index.html"

    fun isLocalBundleUrl(url: String): Boolean =
        url.trim().startsWith("https://$LOCAL_BUNDLE_HOST/", ignoreCase = true)

    suspend fun readHtmlFromUri(context: Context, uri: Uri): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            var displayName = "game.html"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: displayName
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val declaredSize = cursor.getLong(sizeIdx)
                        if (declaredSize > MAX_LOCAL_HTML_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("HTML file is larger than 10 MB. Upload a lighter single-file build or link a Cloud Run URL.")
                            )
                        }
                    }
                }
            }
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_LOCAL_HTML_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException("HTML file is larger than 10 MB.")
                        )
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read the selected HTML file."))

            val text = String(rawBytes, Charsets.UTF_8).trim()
            if (text.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("The selected HTML file is empty."))
            }
            Result.success(displayName to text)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveLocalHtmlGame(
        context: Context,
        appId: String,
        appName: String,
        rawHtml: String,
        versionName: String = "1.0.0",
        versionCode: Long = 1L,
    ): Result<OfflineWebGameRecord> = withContext(Dispatchers.IO) {
        val trimmedHtml = rawHtml.trim()
        if (trimmedHtml.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("HTML content cannot be empty."))
        }
        val normalizedHtml = if (
            trimmedHtml.contains("<html", ignoreCase = true) ||
            trimmedHtml.contains("<!doctype", ignoreCase = true)
        ) {
            trimmedHtml
        } else {
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <title>${appName.replace("<", "&lt;").replace(">", "&gt;")}</title>
            </head>
            <body>
            $trimmedHtml
            </body>
            </html>
            """.trimIndent()
        }
        val bytes = normalizedHtml.toByteArray(Charsets.UTF_8)
        if (bytes.size.toLong() > MAX_LOCAL_HTML_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("HTML game exceeds the 10 MB offline limit."))
        }
        val localUrl = buildLocalGameUrl(appId)
        val targetDir = getGameDir(context, appId)
        val stageDir = File(context.cacheDir, "offline_local_${safeFolderName(appId)}_${System.currentTimeMillis()}")
        try {
            stageDir.mkdirs()
            File(stageDir, "index.html").writeBytes(bytes)
            File(stageDir, "standalone.html").writeBytes(bytes)

            val urlMapJson = JSONObject()
            val indexMeta = JSONObject().apply {
                put("file", "index.html")
                put("mime", "text/html")
            }
            buildUrlKeys(localUrl, localUrl).forEach { key -> urlMapJson.put(key, indexMeta) }
            val folderRoot = "https://$LOCAL_BUNDLE_HOST/games/${safeFolderName(appId)}/"
            buildUrlKeys(folderRoot, folderRoot).forEach { key -> urlMapJson.put(key, indexMeta) }
            File(stageDir, "url_map.json").writeText(urlMapJson.toString())

            val sha256 = MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
            val now = System.currentTimeMillis()
            val record = OfflineWebGameRecord(
                appId = appId,
                appName = appName.ifBlank { "HTML5 Game" },
                webUrl = localUrl,
                versionName = versionName.ifBlank { "1.0.0" },
                versionCode = versionCode.coerceAtLeast(1L),
                sizeBytes = bytes.size.toLong(),
                assetCount = 1,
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
            }
            File(stageDir, "manifest.json").writeText(manifest.toString())

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            if (!stageDir.renameTo(targetDir)) {
                stageDir.copyRecursively(targetDir, overwrite = true)
                stageDir.deleteRecursively()
            }
            Result.success(record)
        } catch (e: Exception) {
            stageDir.deleteRecursively()
            Result.failure(e)
        }
    }

    fun getGameDir(context: Context, appId: String): File =
        File(File(context.filesDir, OFFLINE_DIR_NAME), safeFolderName(appId))

    fun getStandaloneHtmlFile(context: Context, appId: String): File? {
        val file = File(getGameDir(context, appId), "standalone.html")
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun getOfflineRecord(context: Context, appId: String): OfflineWebGameRecord? {
        if (appId.isBlank()) return null
        val dir = getGameDir(context, appId)
        val manifest = File(dir, "manifest.json")
        if (!manifest.exists()) return null
        return try {
            val obj = JSONObject(manifest.readText())
            OfflineWebGameRecord(
                appId = obj.optString("appId", appId),
                appName = obj.optString("appName", "Web Game"),
                webUrl = obj.optString("webUrl", ""),
                versionName = obj.optString("versionName", "1.0.0"),
                versionCode = obj.optLong("versionCode", 1L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                assetCount = obj.optInt("assetCount", 1),
                sha256Hash = obj.optString("sha256Hash", ""),
                downloadedAtMillis = obj.optLong("downloadedAtMillis", manifest.lastModified()),
                hasPortableHtml = File(dir, "standalone.html").exists(),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun getAllOfflineRecords(context: Context): List<OfflineWebGameRecord> {
        val root = File(context.filesDir, OFFLINE_DIR_NAME)
        if (!root.exists() || !root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val manifest = File(dir, "manifest.json")
                if (!manifest.exists()) return@mapNotNull null
                runCatching {
                    val obj = JSONObject(manifest.readText())
                    OfflineWebGameRecord(
                        appId = obj.optString("appId", dir.name),
                        appName = obj.optString("appName", "Web Game"),
                        webUrl = obj.optString("webUrl", ""),
                        versionName = obj.optString("versionName", "1.0.0"),
                        versionCode = obj.optLong("versionCode", 1L),
                        sizeBytes = obj.optLong("sizeBytes", 0L),
                        assetCount = obj.optInt("assetCount", 1),
                        sha256Hash = obj.optString("sha256Hash", ""),
                        downloadedAtMillis = obj.optLong("downloadedAtMillis", manifest.lastModified()),
                        hasPortableHtml = File(dir, "standalone.html").exists(),
                    )
                }.getOrNull()
            }
            ?.sortedByDescending { it.downloadedAtMillis }
            ?: emptyList()
    }

    fun deleteOfflineBundle(context: Context, appId: String) {
        try {
            getGameDir(context, appId).deleteRecursively()
        } catch (_: Exception) {
        }
    }

    suspend fun downloadWebGameBundle(
        context: Context,
        appId: String,
        appName: String,
        webUrl: String,
        versionName: String,
        versionCode: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<OfflineWebGameRecord> = withContext(Dispatchers.IO) {
        val trimmedUrl = webUrl.trim()
        if (!trimmedUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Web game URL must use HTTPS to download."))
        }

        val targetDir = getGameDir(context, appId)
        val stageDir = File(context.cacheDir, "offline_stage_${safeFolderName(appId)}_${System.currentTimeMillis()}")
        try {
            stageDir.mkdirs()

            val entryReq = Request.Builder()
                .url(trimmedUrl)
                .header("User-Agent", "MikeVault/1.0 (Offline Game Downloader)")
                .get()
                .build()

            var resolvedEntryUrl = trimmedUrl
            var entryMime = "text/html"
            val entryBytes: ByteArray = httpClient.newCall(entryReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Game server returned HTTP ${resp.code}.")
                    )
                }
                resolvedEntryUrl = resp.request.url.toString()
                entryMime = resp.header("Content-Type")?.substringBefore(';')?.trim()?.ifBlank { "text/html" } ?: "text/html"
                resp.body?.bytes() ?: return@withContext Result.failure(
                    IllegalStateException("Game server returned an empty page.")
                )
            }

            if (entryBytes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Downloaded game page is empty."))
            }

            val htmlText = String(entryBytes, Charsets.UTF_8)
            var totalDownloaded = entryBytes.size.toLong()
            val estimatedTotal = maxOf(totalDownloaded * 2L, 64L * 1024L)
            onProgress(totalDownloaded, estimatedTotal)

            val indexFile = File(stageDir, "index.html")
            indexFile.writeBytes(entryBytes)

            val urlMapJson = JSONObject()
            val entryKeys = buildUrlKeys(trimmedUrl, resolvedEntryUrl)
            val indexMeta = JSONObject().apply {
                put("file", "index.html")
                put("mime", entryMime)
            }
            entryKeys.forEach { k -> urlMapJson.put(k, indexMeta) }

            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(entryBytes)

            val discoveredAssets = extractAssetReferences(resolvedEntryUrl, htmlText)
                .take(MAX_ASSETS)

            val inlinedScripts = mutableMapOf<String, String>()
            val inlinedStyles = mutableMapOf<String, String>()
            var assetIndex = 0

            for (assetUrl in discoveredAssets) {
                if (!isActive) {
                    return@withContext Result.failure(IllegalStateException("Download cancelled"))
                }
                if (totalDownloaded >= MAX_TOTAL_BYTES) break

                runCatching {
                    val req = Request.Builder()
                        .url(assetUrl)
                        .header("User-Agent", "MikeVault/1.0 (Offline Game Downloader)")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val bytes = resp.body?.bytes() ?: return@use
                        if (bytes.isEmpty() || totalDownloaded + bytes.size > MAX_TOTAL_BYTES) return@use

                        val contentType = resp.header("Content-Type")
                            ?.substringBefore(';')
                            ?.trim()
                            ?.ifBlank { guessMimeType(assetUrl) }
                            ?: guessMimeType(assetUrl)

                        assetIndex++
                        val ext = guessExtension(assetUrl, contentType)
                        val fileName = "asset_$assetIndex$ext"
                        File(stageDir, fileName).writeBytes(bytes)
                        digest.update(bytes)
                        totalDownloaded += bytes.size
                        onProgress(totalDownloaded, maxOf(totalDownloaded, estimatedTotal))

                        val assetMeta = JSONObject().apply {
                            put("file", fileName)
                            put("mime", contentType)
                        }
                        buildUrlKeys(assetUrl, resp.request.url.toString()).forEach { k ->
                            urlMapJson.put(k, assetMeta)
                        }

                        if (contentType.contains("javascript", ignoreCase = true) || ext == ".js") {
                            inlinedScripts[assetUrl] = String(bytes, Charsets.UTF_8)
                        } else if (contentType.contains("css", ignoreCase = true) || ext == ".css") {
                            inlinedStyles[assetUrl] = String(bytes, Charsets.UTF_8)
                        }
                    }
                }
            }

            File(stageDir, "url_map.json").writeText(urlMapJson.toString())

            val portableHtml = buildStandaloneHtml(
                appName = appName,
                baseUrl = resolvedEntryUrl,
                originalHtml = htmlText,
                inlinedStyles = inlinedStyles,
                inlinedScripts = inlinedScripts,
            )
            val portableFile = File(stageDir, "standalone.html")
            portableFile.writeText(portableHtml, Charsets.UTF_8)

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val now = System.currentTimeMillis()
            val record = OfflineWebGameRecord(
                appId = appId,
                appName = appName,
                webUrl = trimmedUrl,
                versionName = versionName.ifBlank { "1.0.0" },
                versionCode = versionCode.coerceAtLeast(1L),
                sizeBytes = totalDownloaded,
                assetCount = 1 + assetIndex,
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
            }
            File(stageDir, "manifest.json").writeText(manifest.toString())

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            if (!stageDir.renameTo(targetDir)) {
                stageDir.copyRecursively(targetDir, overwrite = true)
                stageDir.deleteRecursively()
            }

            onProgress(totalDownloaded, totalDownloaded)
            Result.success(record)
        } catch (e: Exception) {
            stageDir.deleteRecursively()
            Result.failure(e)
        }
    }

    fun resolveInterceptedResource(context: Context, appId: String, requestUrl: String): WebResourceResponse? {
        if (appId.isBlank() || requestUrl.isBlank()) return null
        val dir = getGameDir(context, appId)
        val mapFile = File(dir, "url_map.json")
        if (!mapFile.exists()) return null

        return try {
            val map = JSONObject(mapFile.readText())
            val candidates = buildLookupCandidates(requestUrl)
            var matched: JSONObject? = null
            for (c in candidates) {
                if (map.has(c)) {
                    matched = map.optJSONObject(c)
                    break
                }
            }
            if (matched == null) return null
            val fileName = matched.optString("file")
            val mime = matched.optString("mime", "application/octet-stream")
            val target = File(dir, fileName)
            if (!target.exists() || !target.isFile) return null

            val headers = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "X-MikeVault-Offline" to "1",
            )
            val encoding = if (
                mime.startsWith("text/", ignoreCase = true) ||
                mime.contains("javascript", ignoreCase = true) ||
                mime.contains("json", ignoreCase = true) ||
                mime.contains("xml", ignoreCase = true)
            ) {
                "UTF-8"
            } else {
                null
            }
            WebResourceResponse(
                mime,
                encoding,
                200,
                "OK",
                headers,
                FileInputStream(target),
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun exportFileToDeviceDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return@withContext Result.failure(IllegalStateException("Downloaded file not found."))
        }
        val cleanName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "mikevault_game" }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MikeVault")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create file in Downloads."))
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                    } ?: return@withContext Result.failure(IllegalStateException("Could not write to Downloads."))
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
                Result.success("Saved to Downloads/MikeVault/$cleanName")
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                    "MikeVault"
                ).apply { mkdirs() }
                val dest = File(dir, cleanName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                Result.success("Saved file to ${dest.absolutePath}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun extractAssetReferences(baseUrl: String, html: String): List<String> {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return emptyList()
        val found = linkedSetOf<String>()

        val attrPatterns = listOf(
            Regex("""<script[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<link[^>]+href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<img[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<source[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
        )

        for (pattern in attrPatterns) {
            for (match in pattern.findAll(html)) {
                val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (raw.isBlank() || raw.startsWith("data:", ignoreCase = true) || raw.startsWith("blob:", ignoreCase = true)) {
                    continue
                }
                val resolved = runCatching { baseUri.resolve(raw).toString() }.getOrNull() ?: continue
                if (resolved.startsWith("https://", ignoreCase = true)) {
                    found.add(resolved)
                }
            }
        }
        return found.toList()
    }

    internal fun buildStandaloneHtml(
        appName: String,
        baseUrl: String,
        originalHtml: String,
        inlinedStyles: Map<String, String>,
        inlinedScripts: Map<String, String>,
    ): String {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull()
        var html = originalHtml

        if (!html.contains("<base", ignoreCase = true)) {
            html = html.replaceFirst(
                Regex("<head([^>]*)>", RegexOption.IGNORE_CASE),
                "<head$1>\n  <!-- Exported from Mike Vault ($appName) -->\n  <base href=\"$baseUrl\">"
            )
        }

        if (baseUri != null) {
            html = Regex("""<link[^>]+rel\s*=\s*["']stylesheet["'][^>]*href\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
                .replace(html) { m ->
                    val raw = m.groupValues[1]
                    val resolved = runCatching { baseUri.resolve(raw).toString() }.getOrNull()
                    val css = resolved?.let { inlinedStyles[it] }
                    if (css != null) "<style>\n$css\n</style>" else m.value
                }

            html = Regex("""<script([^>]*)src\s*=\s*["']([^"']+)["']([^>]*)>\s*</script>""", RegexOption.IGNORE_CASE)
                .replace(html) { m ->
                    val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
                    val isModule = attrs.contains("type=\"module\"", ignoreCase = true) ||
                        attrs.contains("type='module'", ignoreCase = true)
                    val raw = m.groupValues[2]
                    val resolved = runCatching { baseUri.resolve(raw).toString() }.getOrNull()
                    val js = resolved?.let { inlinedScripts[it] }
                    if (js != null && !isModule) {
                        "<script>\n${js.replace("</script>", "<\\/script>")}\n</script>"
                    } else {
                        m.value
                    }
                }
        }

        return html
    }

    internal fun buildUrlKeys(primaryUrl: String, finalUrl: String): Set<String> {
        val keys = linkedSetOf<String>()
        for (raw in listOf(primaryUrl, finalUrl)) {
            val clean = raw.trim()
            if (clean.isBlank()) continue
            keys.add(clean)
            keys.add(clean.substringBefore('#'))
            runCatching {
                val u = URI(clean)
                val originPath = "${u.scheme}://${u.authority}${u.rawPath.ifBlank { "/" }}"
                keys.add(originPath)
                if (u.rawQuery != null) {
                    keys.add("$originPath?${u.rawQuery}")
                }
                val pathOnly = u.rawPath.ifBlank { "/" }
                keys.add("path:$pathOnly")
            }
        }
        return keys
    }

    private fun buildLookupCandidates(requestUrl: String): List<String> {
        val clean = requestUrl.trim()
        val list = mutableListOf(clean, clean.substringBefore('#'))
        runCatching {
            val u = URI(clean)
            val originPath = "${u.scheme}://${u.authority}${u.rawPath.ifBlank { "/" }}"
            if (u.rawQuery != null) {
                list.add("$originPath?${u.rawQuery}")
            }
            list.add(originPath)
            list.add("path:${u.rawPath.ifBlank { "/" }}")
        }
        return list.distinct()
    }

    internal fun guessMimeType(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
            path.endsWith(".css") -> "text/css"
            path.endsWith(".html") || path.endsWith(".htm") -> "text/html"
            path.endsWith(".json") || path.endsWith(".webmanifest") -> "application/json"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".woff2") -> "font/woff2"
            path.endsWith(".woff") -> "font/woff"
            path.endsWith(".wasm") -> "application/wasm"
            path.endsWith(".mp3") -> "audio/mpeg"
            path.endsWith(".ogg") -> "audio/ogg"
            path.endsWith(".wav") -> "audio/wav"
            else -> "application/octet-stream"
        }
    }

    private fun guessExtension(url: String, mime: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val rawExt = path.substringAfterLast('/', "").substringAfterLast('.', "")
        if (rawExt.matches(Regex("^[a-z0-9]{1,8}$"))) {
            return ".$rawExt"
        }
        return when {
            mime.contains("javascript") -> ".js"
            mime.contains("css") -> ".css"
            mime.contains("html") -> ".html"
            mime.contains("json") -> ".json"
            mime.contains("png") -> ".png"
            mime.contains("webp") -> ".webp"
            mime.contains("jpeg") -> ".jpg"
            mime.contains("svg") -> ".svg"
            else -> ".bin"
        }
    }
}
