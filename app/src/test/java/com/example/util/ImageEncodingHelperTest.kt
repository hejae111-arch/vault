package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageEncodingHelperTest {

    @Test
    fun extractFirstLinkFromText_extractsCloudRunUrlFromParagraph() {
        val sharedText = "Check out my new AI Studio game at https://neon-blaster-42.us-central1.run.app/! Let me know what you think."
        assertEquals(
            "https://neon-blaster-42.us-central1.run.app/",
            ImageEncodingHelper.extractFirstLinkFromText(sharedText)
        )
    }

    @Test
    fun extractFirstLinkFromText_extractsGitHubUrlAndSlug() {
        val gitHubShare = "Repo link: (https://github.com/mike/cyber-quest)."
        assertEquals(
            "https://github.com/mike/cyber-quest",
            ImageEncodingHelper.extractFirstLinkFromText(gitHubShare)
        )

        val slugText = "Imported from repo mike/cyber-quest on AI Studio"
        assertEquals(
            "mike/cyber-quest",
            ImageEncodingHelper.extractFirstLinkFromText(slugText)
        )
    }

    @Test
    fun extractFirstLinkFromText_returnsNullForBlankOrNonLinks() {
        assertNull(ImageEncodingHelper.extractFirstLinkFromText(null))
        assertNull(ImageEncodingHelper.extractFirstLinkFromText("   "))
        assertNull(ImageEncodingHelper.extractFirstLinkFromText("http://insecure.example.com"))
        assertNull(ImageEncodingHelper.extractFirstLinkFromText("Just some game title without a link"))
    }

    @Test
    fun decodeDataUrlBitmap_decodesValidPngDataUrlAndRejectsInvalid() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        val dataUrl = "data:image/png;base64,$base64"

        val decoded = ImageEncodingHelper.decodeDataUrlBitmap(dataUrl)
        assertNotNull(decoded)
        assertEquals(4, decoded?.width)
        assertEquals(4, decoded?.height)

        assertNull(ImageEncodingHelper.decodeDataUrlBitmap("https://example.com/icon.png"))
        assertNull(ImageEncodingHelper.decodeDataUrlBitmap("data:image/png;base64,"))
        assertNull(ImageEncodingHelper.decodeDataUrlBitmap("data:image/png;base64,not_valid_base64!!!"))
    }

    @Test
    fun encodeBitmapAsIconDataUrl_cropsSquareFitsLimitAndPreservesSourceBitmap() = runBlocking {
        val source = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        val result = ImageEncodingHelper.encodeBitmapAsIconDataUrl(source)
        assertTrue(result.isSuccess)
        val dataUrl = result.getOrThrow()
        assertTrue(dataUrl.startsWith("data:image/"))
        assertTrue(dataUrl.length <= 34_000)
        assertFalse(source.isRecycled)

        val decoded = ImageEncodingHelper.decodeDataUrlBitmap(dataUrl)
        assertNotNull(decoded)
        assertEquals(192, decoded?.width)
        assertEquals(192, decoded?.height)
    }

    @Test
    fun encodeBitmapAsScreenshotDataUrl_scalesDownFitsLimitAndPreservesSourceBitmap() = runBlocking {
        val source = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        val result = ImageEncodingHelper.encodeBitmapAsScreenshotDataUrl(source)
        assertTrue(result.isSuccess)
        val dataUrl = result.getOrThrow()
        assertTrue(dataUrl.startsWith("data:image/"))
        assertTrue(dataUrl.length <= 90_000)
        assertFalse(source.isRecycled)

        val decoded = ImageEncodingHelper.decodeDataUrlBitmap(dataUrl)
        assertNotNull(decoded)
        assertEquals(720, decoded?.width)
        assertEquals(405, decoded?.height)
    }
}
