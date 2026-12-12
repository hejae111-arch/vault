package com.example.util

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class LaptopBridgeServerTest {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    @Test
    fun multipartParser_preservesTextAndRawBinaryZipBytes() {
        val boundary = "----MikeVaultBoundary123"
        val rawBinary = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0xFF.toByte(), 0x89.toByte(), 0x1A)
        val prefix = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"pin\"\r\n\r\n" +
                "4291\r\n" +
                "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"title\"\r\n\r\n" +
                "Star Racer\r\n" +
                "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"star-racer.zip\"\r\n" +
                "Content-Type: application/zip\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        val suffix = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        val fullBody = prefix + rawBinary + suffix

        assertEquals(boundary, HttpMultipartParser.extractBoundary("multipart/form-data; boundary=$boundary"))
        val parts = HttpMultipartParser.parseMultipartBody(fullBody, boundary)
        assertEquals(3, parts.size)
        assertEquals("4291", parts[0].data.toString(Charsets.UTF_8))
        assertEquals("Star Racer", parts[1].data.toString(Charsets.UTF_8))
        assertEquals("star-racer.zip", parts[2].fileName)
        assertArrayEquals(rawBinary, parts[2].data)
    }

    @Test
    fun laptopBridgeServer_handlesPortalPinAuthMultipartAndJsonUploads() {
        var receivedPayloads = mutableListOf<LaptopUploadPayload>()
        val server = LaptopBridgeServer(context = null) { payload ->
            receivedPayloads.add(payload)
            Result.success(
                LaptopUploadResult(
                    appId = "zip_test_1",
                    name = payload.title.ifBlank { payload.fileName.ifBlank { "Preview Game" } },
                    kind = if (payload.fileBytes != null) "AI Studio ZIP" else "AI Studio / Web Link",
                    isLive = payload.publishNow,
                    summary = "Received cleanly",
                )
            )
        }

        val started = server.start(preferredPort = 0, bindAnyOnLoopback = true).getOrThrow()
        try {
            assertTrue(started.isRunning)
            assertTrue(started.pinCode.length == 4)
            val baseUrl = "http://127.0.0.1:${started.port}"

            // 1. Web portal HTML serves cleanly
            client.newCall(Request.Builder().url("$baseUrl/").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val html = resp.body?.string().orEmpty()
                assertTrue(html.contains("(Phone) — Laptop Sender"))
                assertTrue(html.contains("Phone Connected"))
                assertTrue(html.contains("/api/upload"))
            }

            // 2. Wrong PIN is rejected with 401 and does not invoke callback
            val badJson = """{"pin":"0000","mode":"link","sourceUrl":"https://ais-pre-demo.run.app"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            client.newCall(Request.Builder().url("$baseUrl/api/upload").post(badJson).build()).execute().use { resp ->
                assertEquals(401, resp.code)
                assertEquals(0, receivedPayloads.size)
            }

            // 3. Valid PIN multipart ZIP upload succeeds & preserves bytes
            val fakeZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x11, 0x22, 0xFE.toByte())
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("pin", started.pinCode)
                .addFormDataPart("mode", "file")
                .addFormDataPart("title", "Galaxy Drift")
                .addFormDataPart("publishNow", "false")
                .addFormDataPart(
                    "file",
                    "galaxy-drift.zip",
                    fakeZip.toRequestBody("application/zip".toMediaType()),
                )
                .build()
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/upload")
                    .addHeader("X-Vault-Pin", started.pinCode)
                    .post(multipart)
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val body = resp.body?.string().orEmpty()
                assertTrue(body.contains("\"ok\":true"))
                assertTrue(body.contains("Galaxy Drift"))
            }

            assertEquals(1, receivedPayloads.size)
            assertEquals("Galaxy Drift", receivedPayloads[0].title)
            assertEquals("galaxy-drift.zip", receivedPayloads[0].fileName)
            assertFalse(receivedPayloads[0].publishNow)
            assertArrayEquals(fakeZip, receivedPayloads[0].fileBytes)

            // 4. Valid PIN JSON link upload succeeds
            val goodJson = """{"pin":"${started.pinCode}","mode":"link","title":"AI Studio Draft","sourceUrl":"https://aistudio.google.com/apps/drive/abc","publishNow":true}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            client.newCall(Request.Builder().url("$baseUrl/api/upload").post(goodJson).build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val body = resp.body?.string().orEmpty()
                assertTrue(body.contains("\"isLive\":true"))
            }

            assertEquals(2, receivedPayloads.size)
            assertEquals("https://aistudio.google.com/apps/drive/abc", receivedPayloads[1].sourceUrl)
            assertEquals(2, server.state.value.recentTransfers.size)
        } finally {
            server.stop()
            assertFalse(server.state.value.isRunning)
        }
    }

    @Test
    fun buildNetworkHint_detectsMissingWifiAndEmulatorNat() {
        val noWifiHint = LaptopBridgeServer.buildNetworkHint(emptyList())
        assertTrue(noWifiHint != null && noWifiHint.contains("Wi-Fi or Hotspot"))

        val emulatorHint = LaptopBridgeServer.buildNetworkHint(listOf("http://10.0.2.15:8765"))
        assertTrue(emulatorHint != null && emulatorHint.contains("Emulator network"))

        val realWifiHint = LaptopBridgeServer.buildNetworkHint(listOf("http://192.168.1.42:8765"))
        assertTrue(realWifiHint == null)
    }
}
