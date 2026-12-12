package com.example.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class WebGameDownloaderTest {

    @Test
    fun extractAssetReferences_resolvesHttpsScriptsCssAndImages_skipsDataUris() {
        val html = """
            <html>
              <head>
                <link rel="stylesheet" href="/assets/style.css" />
                <script src="./game.js"></script>
                <script type="module" src="https://cdn.example.com/engine.mjs"></script>
                <img src="data:image/png;base64,AAAA" />
              </head>
              <body>
                <img src="sprites/hero.png" />
                <source src="sfx/jump.mp3" />
              </body>
            </html>
        """.trimIndent()

        val assets = WebGameDownloader.extractAssetReferences("https://arcade.run.app/play/index.html", html)

        assertTrue(assets.contains("https://arcade.run.app/assets/style.css"))
        assertTrue(assets.contains("https://arcade.run.app/play/game.js"))
        assertTrue(assets.contains("https://cdn.example.com/engine.mjs"))
        assertTrue(assets.contains("https://arcade.run.app/play/sprites/hero.png"))
        assertTrue(assets.contains("https://arcade.run.app/play/sfx/jump.mp3"))
        assertEquals(5, assets.size)
    }

    @Test
    fun buildStandaloneHtml_inlinesCssAndClassicScripts_preservesModuleScripts() {
        val html = """
            <html>
              <head>
                <link rel="stylesheet" href="/app.css" />
                <script src="/main.js"></script>
                <script type="module" src="/mod.js"></script>
              </head>
              <body><canvas id="c"></canvas></body>
            </html>
        """.trimIndent()

        val result = WebGameDownloader.buildStandaloneHtml(
            appName = "Star Blaster",
            baseUrl = "https://star.run.app/index.html",
            originalHtml = html,
            inlinedStyles = mapOf("https://star.run.app/app.css" to "body { background: #000; }"),
            inlinedScripts = mapOf(
                "https://star.run.app/main.js" to "console.log('ready');",
                "https://star.run.app/mod.js" to "export const x = 1;",
            ),
        )

        assertTrue(result.contains("<base href=\"https://star.run.app/index.html\">"))
        assertTrue(result.contains("<style>\nbody { background: #000; }\n</style>"))
        assertTrue(result.contains("<script>\nconsole.log('ready');\n</script>"))
        assertTrue(result.contains("type=\"module\" src=\"/mod.js\""))
    }

    @Test
    fun offlineBundleStorage_resolvesInterceptedAssets_andDeletesCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appId = "unit_test_game_1"
        val dir = WebGameDownloader.getGameDir(context, appId)
        dir.deleteRecursively()
        dir.mkdirs()

        File(dir, "index.html").writeText("<html><body>Hello Vault</body></html>")
        File(dir, "standalone.html").writeText("<html><body>Standalone Vault</body></html>")
        File(dir, "asset_1.js").writeText("window.GAME_READY = true;")
        File(dir, "url_map.json").writeText(
            """
            {
              "https://demo.run.app/": { "file": "index.html", "mime": "text/html" },
              "path:/game.js": { "file": "asset_1.js", "mime": "application/javascript" }
            }
            """.trimIndent()
        )
        File(dir, "manifest.json").writeText(
            """
            {
              "appId": "$appId",
              "appName": "Demo Runner",
              "webUrl": "https://demo.run.app/",
              "versionName": "1.2.0",
              "versionCode": 3,
              "sizeBytes": 2048,
              "assetCount": 2,
              "sha256Hash": "abc123",
              "downloadedAtMillis": 1700000000000
            }
            """.trimIndent()
        )

        val record = WebGameDownloader.getOfflineRecord(context, appId)
        assertNotNull(record)
        assertEquals("Demo Runner", record?.appName)
        assertEquals(3L, record?.versionCode)
        assertTrue(record?.hasPortableHtml == true)

        val htmlResp = WebGameDownloader.resolveInterceptedResource(context, appId, "https://demo.run.app/")
        assertNotNull(htmlResp)
        assertEquals("text/html", htmlResp?.mimeType)
        htmlResp?.data?.close()

        val jsResp = WebGameDownloader.resolveInterceptedResource(context, appId, "https://demo.run.app/game.js")
        assertNotNull(jsResp)
        assertEquals("application/javascript", jsResp?.mimeType)
        jsResp?.data?.close()

        WebGameDownloader.deleteOfflineBundle(context, appId)
        assertNull(WebGameDownloader.getOfflineRecord(context, appId))
    }

    @Test
    fun saveLocalHtmlGame_wrapsSnippetCreatesOfflineBundleAndInterceptsUrl() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appId = "unit_local_html_1"
        WebGameDownloader.deleteOfflineBundle(context, appId)

        val result = WebGameDownloader.saveLocalHtmlGame(
            context = context,
            appId = appId,
            appName = "Tap Rocket",
            rawHtml = "<canvas id=\"game\"></canvas><script>window.ok=1;</script>",
        )
        assertTrue(result.isSuccess)
        val record = result.getOrThrow()
        assertTrue(WebGameDownloader.isLocalBundleUrl(record.webUrl))
        assertFalse(WebGameDownloader.isLocalBundleUrl("https://example.run.app/"))
        assertTrue(record.hasPortableHtml)
        assertNotNull(WebGameDownloader.getStandaloneHtmlFile(context, appId))

        val intercepted = WebGameDownloader.resolveInterceptedResource(context, appId, record.webUrl)
        assertNotNull(intercepted)
        assertEquals("text/html", intercepted?.mimeType)
        val servedHtml = intercepted!!.data.bufferedReader().use { it.readText() }
        assertTrue(servedHtml.contains("<!DOCTYPE html>"))
        assertTrue(servedHtml.contains("Tap Rocket"))
        assertTrue(servedHtml.contains("window.ok=1;"))

        WebGameDownloader.deleteOfflineBundle(context, appId)
        assertNull(WebGameDownloader.getOfflineRecord(context, appId))
    }
}
