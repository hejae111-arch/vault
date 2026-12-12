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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class AiStudioZipImporterTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun looksLikeReactOrTsxCode_andExtractTitle_detectTsxWithoutFlaggingHtml() {
        val tsx = """
            import React, { useState } from 'react';
            export default function StarlightDash() {
              const [score, setScore] = useState(0);
              return <div><h1>Starlight Dash</h1><button onClick={() => setScore(score + 1)}>{score}</button></div>;
            }
        """.trimIndent()
        assertTrue(AiStudioZipImporter.looksLikeReactOrTsxCode(tsx))
        assertEquals("Starlight Dash", AiStudioZipImporter.extractTitleFromTsxCode(tsx))

        val componentNameOnly = """
            import React from 'react';
            export default function NeonBlasterArena() {
              return <canvas />;
            }
        """.trimIndent()
        assertTrue(AiStudioZipImporter.looksLikeReactOrTsxCode(componentNameOnly))
        assertEquals("Neon Blaster Arena", AiStudioZipImporter.extractTitleFromTsxCode(componentNameOnly))

        val html = "<!doctype html><html><head><title>Plain HTML</title></head><body><canvas></canvas></body></html>"
        assertFalse(AiStudioZipImporter.looksLikeReactOrTsxCode(html))
        assertFalse(AiStudioZipImporter.looksLikeReactOrTsxCode("   "))
    }

    @Test
    fun extractZipSafely_dropsZipSlipNodeModulesAndBlockedExecutables() {
        val zipBytes = buildZipBytes(
            mapOf(
                "../evil.txt" to "nope".toByteArray(),
                "my-game/../../escape.js" to "nope".toByteArray(),
                "my-game/node_modules/react/index.js" to "module.exports = {};".toByteArray(),
                "my-game/payload.dex" to byteArrayOf(0x64, 0x65, 0x78),
                "my-game/__MACOSX/._index.html" to "junk".toByteArray(),
                "my-game/index.html" to "<!doctype html><html><body>OK</body></html>".toByteArray(),
                "my-game/game.js" to "console.log('ready');".toByteArray(),
            ),
        )
        val tempDir = File(context.cacheDir, "zip_safety_test_${System.currentTimeMillis()}")
        try {
            val result = AiStudioZipImporter.extractZipSafely(ByteArrayInputStream(zipBytes), tempDir)
            assertTrue("Expected safe extraction to succeed", result.isSuccess)
            val files = result.getOrThrow()
            assertEquals(listOf("my-game/game.js", "my-game/index.html"), files.sorted())
            assertFalse(File(tempDir.parentFile, "evil.txt").exists())
            assertFalse(File(tempDir, "my-game/payload.dex").exists())
            assertFalse(File(tempDir, "my-game/node_modules/react/index.js").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun saveZipFileAsLocalBundle_prebuiltDist_servesOfflineAssetsAndBinaryEncodingNull() = runBlocking {
        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val zipFile = File(context.cacheDir, "prebuilt_dist_${System.currentTimeMillis()}.zip")
        val appId = "test_prebuilt_${System.currentTimeMillis()}"
        try {
            zipFile.writeBytes(
                buildZipBytes(
                    mapOf(
                        "space-hopper/package.json" to """{"name":"space-hopper"}""".toByteArray(),
                        "space-hopper/dist/index.html" to """<!doctype html><html><head><title>Space Hopper</title><script src="/assets/game.js"></script></head><body><img src="/assets/ship.png" /></body></html>""".toByteArray(),
                        "space-hopper/dist/assets/game.js" to "window.GAME_READY = true;".toByteArray(),
                        "space-hopper/dist/assets/ship.png" to fakePng,
                    ),
                ),
            )
            val saved = AiStudioZipImporter.saveZipFileAsLocalBundle(
                context = context,
                zipFile = zipFile,
                appId = appId,
                appName = "Space Hopper",
            )
            assertTrue("Expected prebuilt ZIP save to succeed: ${saved.exceptionOrNull()}", saved.isSuccess)
            val (record, requiresTsxRuntime) = saved.getOrThrow()
            assertFalse(requiresTsxRuntime)

            val origin = record.webUrl.substringBeforeLast('/')
            val jsResp = WebGameDownloader.resolveInterceptedResource(context, appId, "$origin/assets/game.js")
            assertNotNull("Expected root-absolute /assets/game.js to resolve", jsResp)
            assertEquals("UTF-8", jsResp?.encoding)
            assertTrue(jsResp!!.data.readBytes().decodeToString().contains("GAME_READY"))

            val pngResp = WebGameDownloader.resolveInterceptedResource(context, appId, "$origin/assets/ship.png")
            assertNotNull("Expected binary PNG asset to resolve", pngResp)
            assertNull("Binary responses must pass null encoding", pngResp?.encoding)
            assertEquals("image/png", pngResp?.mimeType)
        } finally {
            zipFile.delete()
            WebGameDownloader.deleteOfflineBundle(context, appId)
        }
    }

    @Test
    fun saveZipFileAsLocalBundle_rawAiStudioReactTsx_injectsRuntimeBootstrap() = runBlocking {
        val zipFile = File(context.cacheDir, "raw_tsx_${System.currentTimeMillis()}.zip")
        val appId = "test_tsx_${System.currentTimeMillis()}"
        try {
            zipFile.writeBytes(
                buildZipBytes(
                    mapOf(
                        "neon-bricks/metadata.json" to """{"name":"Neon Bricks","description":"Glow brick breaker"}""".toByteArray(),
                        "neon-bricks/package.json" to """{"name":"neon-bricks","dependencies":{"react":"^19.0.0","react-dom":"^19.0.0"}}""".toByteArray(),
                        "neon-bricks/index.html" to """<!doctype html><html><head><title>Neon Bricks</title></head><body><div id="root"></div><script type="module" src="/index.tsx"></script></body></html>""".toByteArray(),
                        "neon-bricks/index.tsx" to """import React from 'react'; import { createRoot } from 'react-dom/client'; import App from './App'; createRoot(document.getElementById('root')!).render(<App />);""".toByteArray(),
                        "neon-bricks/App.tsx" to """import React from 'react'; export default function App() { return <h1>Neon Bricks</h1>; }""".toByteArray(),
                    ),
                ),
            )
            val saved = AiStudioZipImporter.saveZipFileAsLocalBundle(
                context = context,
                zipFile = zipFile,
                appId = appId,
                appName = "Neon Bricks",
            )
            assertTrue("Expected raw TSX ZIP save to succeed: ${saved.exceptionOrNull()}", saved.isSuccess)
            val (record, requiresTsxRuntime) = saved.getOrThrow()
            assertTrue(requiresTsxRuntime)

            val indexResp = WebGameDownloader.resolveInterceptedResource(context, appId, record.webUrl)
            assertNotNull(indexResp)
            val html = indexResp!!.data.readBytes().decodeToString()
            assertTrue("Expected injected importmap", html.contains("importmap"))
            assertTrue("Expected injected sucrase transpiler loader", html.contains("sucrase"))
            assertTrue("Expected process.env shim", html.contains("process.env") || html.contains("window.process"))
        } finally {
            zipFile.delete()
            WebGameDownloader.deleteOfflineBundle(context, appId)
        }
    }

    @Test
    fun savePastedReactOrTsxGame_createsInterceptableBundleFiles() = runBlocking {
        val appId = "test_pasted_tsx_${System.currentTimeMillis()}"
        try {
            val code = """
                import React from 'react';
                export default function PixelPong() {
                  return <div><h1>Pixel Pong</h1></div>;
                }
            """.trimIndent()
            val saved = AiStudioZipImporter.savePastedReactOrTsxGame(
                context = context,
                appId = appId,
                appName = "Pixel Pong",
                tsxCode = code,
            )
            assertTrue("Expected pasted TSX save to succeed: ${saved.exceptionOrNull()}", saved.isSuccess)
            val record = saved.getOrThrow()
            val origin = record.webUrl.substringBeforeLast('/')
            assertNotNull(WebGameDownloader.resolveInterceptedResource(context, appId, record.webUrl))
            assertNotNull(WebGameDownloader.resolveInterceptedResource(context, appId, "$origin/index.tsx"))
            val appResp = WebGameDownloader.resolveInterceptedResource(context, appId, "$origin/App.tsx")
            assertNotNull(appResp)
            assertTrue(appResp!!.data.readBytes().decodeToString().contains("Pixel Pong"))
        } finally {
            WebGameDownloader.deleteOfflineBundle(context, appId)
        }
    }
}
