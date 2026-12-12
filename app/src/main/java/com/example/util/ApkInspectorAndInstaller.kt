package com.example.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.set
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ParsedApkMetadata(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val sha256Hash: String,
    val permissions: List<String>,
)

data class WebLinkCheckResult(
    val reachable: Boolean,
    val isHttps: Boolean,
    val statusCode: Int,
    val embeddable: Boolean,
    val message: String,
)

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : DownloadState
    data class Paused(val downloadedBytes: Long, val totalBytes: Long) : DownloadState
    data object VerifyingHash : DownloadState
    data object Installing : DownloadState
    data class Success(val message: String) : DownloadState
    data class Error(val message: String) : DownloadState
}

data class InstallResultEvent(
    val appId: String,
    val status: Int,
    val message: String?,
)

object ApkInspectorAndInstaller {
    private val _installResults = MutableSharedFlow<InstallResultEvent>(extraBufferCapacity = 8)
    val installResults: SharedFlow<InstallResultEvent> = _installResults.asSharedFlow()

    internal fun emitInstallResult(event: InstallResultEvent) {
        _installResults.tryEmit(event)
    }
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun inspectPickedApk(context: Context, uri: Uri): Result<ParsedApkMetadata> = withContext(Dispatchers.IO) {
        try {
            val cacheDir = File(context.cacheDir, "inspected_apks").apply { mkdirs() }
            val tempFile = File(cacheDir, "inspect_${System.currentTimeMillis()}.apk")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { out -> input.copyTo(out) }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected APK file."))
            try {
                inspectApkFile(context, tempFile)
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectApkFile(context: Context, apkFile: File): Result<ParsedApkMetadata> = withContext(Dispatchers.IO) {
        try {
            if (!apkFile.exists() || apkFile.length() <= 0L) {
                return@withContext Result.failure(IllegalArgumentException("APK file is empty or missing."))
            }
            val sizeBytes = apkFile.length()
            val sha256 = sha256File(apkFile)
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS
            @Suppress("DEPRECATION")
            val pkgInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }

            if (pkgInfo == null) {
                return@withContext Result.failure(IllegalArgumentException("File is not a valid Android APK package."))
            }

            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            val perms = pkgInfo.requestedPermissions?.toList()?.distinct()?.take(60) ?: emptyList()

            Result.success(
                ParsedApkMetadata(
                    packageName = pkgInfo.packageName.orEmpty(),
                    versionName = pkgInfo.versionName ?: "1.0.0",
                    versionCode = vCode.coerceAtLeast(1L),
                    sizeBytes = sizeBytes,
                    sha256Hash = sha256,
                    permissions = perms,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkWebUrl(url: String): WebLinkCheckResult = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return@withContext WebLinkCheckResult(
                reachable = false,
                isHttps = false,
                statusCode = 0,
                embeddable = false,
                message = "URL must start with https:// (mixed-content HTTP is blocked)."
            )
        }
        try {
            val request = Request.Builder().url(trimmed).get().build()
            httpClient.newCall(request).execute().use { response ->
                val xfo = response.header("X-Frame-Options")?.lowercase().orEmpty()
                val csp = response.header("Content-Security-Policy")?.lowercase().orEmpty()
                val blocksFrame = xfo.contains("deny") || xfo.contains("sameorigin") ||
                    (csp.contains("frame-ancestors") && !csp.contains("frame-ancestors *"))
                val ok = response.code in 200..399
                WebLinkCheckResult(
                    reachable = ok,
                    isHttps = true,
                    statusCode = response.code,
                    embeddable = ok && !blocksFrame,
                    message = when {
                        !ok -> "HTTPS responded with HTTP ${response.code}."
                        blocksFrame -> "HTTPS reachable (HTTP ${response.code}), but embedding headers restrict inline frames — auto-browser fallback ready."
                        else -> "HTTPS verified (HTTP ${response.code}) and inline HUD viewer embedding is allowed."
                    }
                )
            }
        } catch (e: Exception) {
            WebLinkCheckResult(
                reachable = false,
                isHttps = true,
                statusCode = 0,
                embeddable = false,
                message = e.localizedMessage ?: "Failed to connect to URL."
            )
        }
    }

    suspend fun downloadWithResume(
        context: Context,
        appId: String,
        apkUrl: String,
        expectedSha256: String,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (!apkUrl.startsWith("https://", ignoreCase = true)) {
                return@withContext Result.failure(IllegalArgumentException("APK URL must use HTTPS."))
            }
            val dir = File(context.cacheDir, "vault_apks").apply { mkdirs() }
            val partFile = File(dir, "${appId}.apk.part")
            val finalFile = File(dir, "${appId}.apk")

            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val reqBuilder = Request.Builder().url(apkUrl)
            if (existingBytes > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingBytes-")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    return@withContext Result.failure(IllegalStateException("Download failed with HTTP ${response.code}"))
                }
                val isResumed = response.code == 206
                val contentLength = response.body?.contentLength() ?: -1L
                val totalBytes = if (isResumed && contentLength > 0) existingBytes + contentLength else contentLength
                val append = isResumed && existingBytes > 0L
                var downloaded = if (append) existingBytes else 0L

                val bodyStream = response.body?.byteStream()
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK response body."))

                bodyStream.use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                    }
                }

                if (!isActive) {
                    return@withContext Result.failure(IllegalStateException("Download paused"))
                }
            }

            val actualHash = sha256File(partFile)
            if (expectedSha256.isNotBlank() && !actualHash.equals(expectedSha256, ignoreCase = true)) {
                partFile.delete()
                return@withContext Result.failure(
                    SecurityException("SHA-256 verification failed! Expected ${expectedSha256.take(12)}..., got ${actualHash.take(12)}.... File deleted for safety.")
                )
            }

            if (finalFile.exists()) finalFile.delete()
            partFile.renameTo(finalFile)
            Result.success(finalFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearDownloadCache(context: Context, appId: String) {
        val dir = File(context.cacheDir, "vault_apks")
        File(dir, "${appId}.apk.part").delete()
        File(dir, "${appId}.apk").delete()
    }

    fun getDisplayFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    suspend fun cachePickedApk(context: Context, appId: String, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "vault_apks").apply { mkdirs() }
        val partFile = File(dir, "${appId}.apk.part")
        val finalFile = File(dir, "${appId}.apk")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { output -> input.copyTo(output) }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected APK file."))
            if (partFile.length() <= 0L) {
                partFile.delete()
                return@withContext Result.failure(IllegalArgumentException("Selected APK file is empty."))
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            Result.success(finalFile)
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    suspend fun cacheApkFile(context: Context, appId: String, sourceFile: File): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "vault_apks").apply { mkdirs() }
        val finalFile = File(dir, "${appId}.apk")
        try {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                return@withContext Result.failure(IllegalArgumentException("Uploaded APK file is empty."))
            }
            if (finalFile.exists()) finalFile.delete()
            sourceFile.copyTo(finalFile, overwrite = true)
            Result.success(finalFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getDownloadedApkFile(context: Context, appId: String): File? {
        if (appId.isBlank()) return null
        val file = File(File(context.cacheDir, "vault_apks"), "${appId}.apk")
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApkWithPackageInstaller(context: Context, apkFile: File, appId: String = ""): Result<Unit> {
        return try {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)

            session.use { s ->
                apkFile.inputStream().use { input ->
                    s.openWrite("mike_vault_pkg", 0, apkFile.length()).use { out ->
                        input.copyTo(out)
                        s.fsync(out)
                    }
                }
                val callbackIntent = Intent(context, InstallStatusReceiver::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                    putExtra(EXTRA_INSTALL_APP_ID, appId)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val reqCode = (appId.ifBlank { apkFile.name }).hashCode()
                val pendingIntent = PendingIntent.getBroadcast(context, reqCode, callbackIntent, flags)
                s.commit(pendingIntent.intentSender)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    const val ACTION_INSTALL_STATUS = "com.example.INSTALL_STATUS"
    const val EXTRA_INSTALL_APP_ID = "install_app_id"

    fun getInstalledVersionInfo(context: Context, packageName: String): Pair<Long, String>? {
        if (packageName.isBlank()) return null
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            code to (info.versionName ?: "1.0")
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun launchInstalledApp(context: Context, packageName: String): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun uninstallPackage(context: Context, packageName: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DELETE, "package:$packageName".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun pinWebAppShortcut(context: Context, appId: String, appName: String, url: String): Boolean {
        return try {
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
            val shortcutIntent = Intent(Intent.ACTION_VIEW, url.toUri())
            val shortcut = ShortcutInfoCompat.Builder(context, "mv_web_$appId")
                .setShortLabel(appName.take(24))
                .setLongLabel(appName.take(40))
                .setIcon(IconCompat.createWithResource(context, com.example.R.mipmap.ic_launcher))
                .setIntent(shortcutIntent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = createBitmap(matrix.width, matrix.height)
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) {
                    bmp[x, y] = if (matrix[x, y]) "#00E5FF".toColorInt() else "#030A12".toColorInt()
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Web App"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb) else String.format(Locale.US, "%.0f KB", kb)
    }
}
