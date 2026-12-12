package com.example.util

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

sealed interface ClipboardImageOrUrl {
    data class ImageUri(val uri: Uri) : ClipboardImageOrUrl
    data class RemoteUrl(val url: String) : ClipboardImageOrUrl
    data class DataUrl(val dataUrl: String) : ClipboardImageOrUrl
    data object Empty : ClipboardImageOrUrl
}

object ImageEncodingHelper {
    private const val MAX_ICON_DATA_URL_CHARS = 34_000
    private const val MAX_SCREENSHOT_DATA_URL_CHARS = 90_000

    fun extractFirstLinkFromText(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        val urlMatch = Regex("https://[^\\s<>\"'()]+", RegexOption.IGNORE_CASE).find(trimmed)
        if (urlMatch != null) {
            return urlMatch.value.trimEnd('.', ',', ';', '!', '?', ':', ')', ']')
        }
        val slugMatch = Regex("\\b([a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+)\\b").find(trimmed)
        if (slugMatch != null) {
            val candidate = slugMatch.groupValues[1]
            if (StudioImporter.parseGitHubRepoSlug(candidate) != null) {
                return candidate
            }
        }
        return null
    }

    fun readClipboardLink(context: Context): String? {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val clip = cm.primaryClip ?: return null
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                val text = item.coerceToText(context)?.toString()
                extractFirstLinkFromText(text)?.let { return it }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun readClipboardImageOrUrl(context: Context): ClipboardImageOrUrl {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ClipboardImageOrUrl.Empty
            val clip = cm.primaryClip ?: return ClipboardImageOrUrl.Empty
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                val uri = item.uri
                if (uri != null) {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    if (mime.startsWith("image/", ignoreCase = true) || uri.scheme == "content" || uri.scheme == "file") {
                        return ClipboardImageOrUrl.ImageUri(uri)
                    }
                }
                val text = item.coerceToText(context)?.toString()?.trim().orEmpty()
                if (text.startsWith("data:image/", ignoreCase = true)) {
                    return ClipboardImageOrUrl.DataUrl(text)
                }
                val link = extractFirstLinkFromText(text)
                if (link != null && link.startsWith("https://", ignoreCase = true)) {
                    return ClipboardImageOrUrl.RemoteUrl(link)
                }
            }
            ClipboardImageOrUrl.Empty
        } catch (_: Exception) {
            ClipboardImageOrUrl.Empty
        }
    }

    suspend fun encodeUriAsIconDataUrl(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaledBitmapFromUri(context, uri, targetMaxDim = 256)
                ?: return@withContext Result.failure(IllegalArgumentException("Could not read selected icon image."))
            val square = centerCropSquareAndScale(bitmap, 192)
            if (square !== bitmap) bitmap.recycle()
            val dataUrl = compressBitmapWithinLimit(square, MAX_ICON_DATA_URL_CHARS)
            square.recycle()
            dataUrl?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Icon image could not be compressed cleanly."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to prepare icon: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    suspend fun encodeUriAsScreenshotDataUrl(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaledBitmapFromUri(context, uri, targetMaxDim = 720)
                ?: return@withContext Result.failure(IllegalArgumentException("Could not read selected screenshot image."))
            val resized = scaleMaxSide(bitmap, 720)
            if (resized !== bitmap) bitmap.recycle()
            val dataUrl = compressBitmapWithinLimit(resized, MAX_SCREENSHOT_DATA_URL_CHARS)
            resized.recycle()
            dataUrl?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Screenshot image is too large to package cleanly."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to prepare screenshot: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    suspend fun encodeBitmapAsIconDataUrl(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        try {
            val square = centerCropSquareAndScale(bitmap, 192)
            val dataUrl = compressBitmapWithinLimit(square, MAX_ICON_DATA_URL_CHARS)
            if (square !== bitmap) square.recycle()
            dataUrl?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Icon image could not be compressed cleanly."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to prepare icon: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    suspend fun encodeBytesAsIconDataUrl(bytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Empty image data."))
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / (sample * 2) >= 256) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: return@withContext Result.failure(IllegalArgumentException("Unsupported image format."))
            val square = centerCropSquareAndScale(decoded, 192)
            if (square !== decoded) decoded.recycle()
            val dataUrl = compressBitmapWithinLimit(square, MAX_ICON_DATA_URL_CHARS)
            square.recycle()
            dataUrl?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Icon image could not be compressed cleanly."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to prepare icon: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    suspend fun encodeBitmapAsScreenshotDataUrl(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resized = scaleMaxSide(bitmap, 720)
            val dataUrl = compressBitmapWithinLimit(resized, MAX_SCREENSHOT_DATA_URL_CHARS)
            if (resized !== bitmap) resized.recycle()
            dataUrl?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Screenshot image is too large to package cleanly."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to prepare screenshot: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    fun decodeDataUrlBitmap(dataUrl: String): ImageBitmap? {
        if (!dataUrl.startsWith("data:image/", ignoreCase = true)) return null
        return try {
            val comma = dataUrl.indexOf(',')
            if (comma <= 0 || comma >= dataUrl.length - 1) return null
            val base64Part = dataUrl.substring(comma + 1).filterNot { it.isWhitespace() }
            if (base64Part.isEmpty() || !BASE64_BODY_REGEX.matches(base64Part)) return null
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    private val BASE64_BODY_REGEX = Regex("^[A-Za-z0-9+/=_-]+$")

    private fun decodeScaledBitmapFromUri(context: Context, uri: Uri, targetMaxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = max(info.size.width, info.size.height)
                    if (longest > targetMaxDim * 2) {
                        val ratio = longest.toFloat() / (targetMaxDim * 2).toFloat()
                        decoder.setTargetSize(
                            (info.size.width / ratio).roundToInt().coerceAtLeast(1),
                            (info.size.height / ratio).roundToInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } catch (_: Exception) {
                decodeWithBitmapFactory(context, uri, targetMaxDim)
            }
        }
        return decodeWithBitmapFactory(context, uri, targetMaxDim)
    }

    private fun decodeWithBitmapFactory(context: Context, uri: Uri, targetMaxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (maxSide > 0 && maxSide / sample > targetMaxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun centerCropSquareAndScale(src: Bitmap, sizePx: Int): Bitmap {
        val side = min(src.width, src.height).coerceAtLeast(1)
        val x = ((src.width - side) / 2).coerceAtLeast(0)
        val y = ((src.height - side) / 2).coerceAtLeast(0)
        val cropped = if (src.width == src.height) src else Bitmap.createBitmap(src, x, y, side, side)
        val scaled = if (cropped.width == sizePx) cropped else cropped.scale(sizePx, sizePx)
        if (cropped !== src && cropped !== scaled) cropped.recycle()
        return scaled
    }

    private fun scaleMaxSide(src: Bitmap, maxSidePx: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSidePx) return src
        val ratio = maxSidePx.toFloat() / longest.toFloat()
        val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return src.scale(w, h)
    }

    private fun compressBitmapWithinLimit(bitmap: Bitmap, maxDataUrlChars: Int): String? {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.JPEG
        }
        val mime = if (format == Bitmap.CompressFormat.JPEG) "image/jpeg" else "image/webp"

        var current = bitmap
        val qualities = listOf(84, 70, 54, 38)
        for (q in qualities) {
            val out = ByteArrayOutputStream()
            current.compress(format, q, out)
            val encoded = "data:$mime;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (encoded.length <= maxDataUrlChars) {
                if (current !== bitmap) current.recycle()
                return encoded
            }
        }
        val smaller = scaleMaxSide(bitmap, max(bitmap.width, bitmap.height) / 2)
        val out = ByteArrayOutputStream()
        smaller.compress(format, 60, out)
        if (smaller !== bitmap) smaller.recycle()
        val fallback = "data:$mime;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return fallback.takeIf { it.length <= maxDataUrlChars }
    }
}
