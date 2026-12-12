package com.example.util

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

data class LaptopTransferEvent(
    val id: String,
    val title: String,
    val kind: String,
    val appId: String,
    val isLive: Boolean,
    val receivedAtMillis: Long = System.currentTimeMillis(),
)

data class LaptopBridgeState(
    val isRunning: Boolean = false,
    val port: Int = DEFAULT_BRIDGE_PORT,
    val primaryUrl: String = "",
    val qrUrl: String = "",
    val alternateUrls: List<String> = emptyList(),
    val pinCode: String = "",
    val serviceName: String = "MikeVault-Drop",
    val errorMessage: String? = null,
    val recentTransfers: List<LaptopTransferEvent> = emptyList(),
) {
    companion object {
        const val DEFAULT_BRIDGE_PORT = 8765
    }
}

data class LaptopUploadPayload(
    val mode: String,
    val title: String,
    val description: String,
    val category: String,
    val publishNow: Boolean,
    val sourceUrl: String,
    val sourceCode: String,
    val fileName: String,
    val fileBytes: ByteArray?,
    val iconBytes: ByteArray?,
    val iconFileName: String,
)

data class LaptopUploadResult(
    val appId: String,
    val name: String,
    val kind: String,
    val isLive: Boolean,
    val summary: String,
)

internal data class MultipartPart(
    val name: String,
    val fileName: String?,
    val contentType: String?,
    val data: ByteArray,
)

internal object HttpMultipartParser {
    private val CRLF = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())
    private val LF = byteArrayOf('\n'.code.toByte())

    fun extractBoundary(contentType: String?): String? {
        if (contentType.isNullOrBlank()) return null
        val match = Regex("""boundary\s*=\s*"?([^";\s]+)"?""", RegexOption.IGNORE_CASE)
            .find(contentType)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        return match?.takeIf { it.isNotEmpty() }
    }

    fun parseMultipartBody(body: ByteArray, boundary: String): List<MultipartPart> {
        val marker = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val parts = mutableListOf<MultipartPart>()
        var idx = indexOfBytes(body, marker, 0)
        if (idx < 0) return emptyList()

        while (idx >= 0) {
            var partStart = idx + marker.size
            // Closing boundary ends with "--"
            if (partStart + 1 < body.size && body[partStart] == '-'.code.toByte() && body[partStart + 1] == '-'.code.toByte()) {
                break
            }
            // Skip immediate CRLF or LF after boundary marker
            partStart = skipLineBreak(body, partStart)
            val nextBoundary = indexOfBytes(body, marker, partStart)
            if (nextBoundary < 0) break

            var partEnd = nextBoundary
            // Strip trailing line break right before next "--boundary"
            if (partEnd >= 2 && body[partEnd - 2] == '\r'.code.toByte() && body[partEnd - 1] == '\n'.code.toByte()) {
                partEnd -= 2
            } else if (partEnd >= 1 && body[partEnd - 1] == '\n'.code.toByte()) {
                partEnd -= 1
            }

            if (partEnd > partStart) {
                parseSinglePart(body, partStart, partEnd)?.let { parts.add(it) }
            }
            idx = nextBoundary
        }
        return parts
    }

    private fun parseSinglePart(body: ByteArray, start: Int, end: Int): MultipartPart? {
        val dblCrlf = indexOfBytes(body, byteArrayOf(13, 10, 13, 10), start, end)
        val (headerEnd, bodyStart) = if (dblCrlf >= 0) {
            dblCrlf to (dblCrlf + 4)
        } else {
            val dblLf = indexOfBytes(body, byteArrayOf(10, 10), start, end)
            if (dblLf >= 0) dblLf to (dblLf + 2) else return null
        }

        val headerStr = String(body, start, headerEnd - start, Charsets.UTF_8)
        var fieldName = ""
        var fileName: String? = null
        var contentType: String? = null

        headerStr.split('\n').forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("Content-Disposition:", ignoreCase = true)) {
                fieldName = Regex("""name="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty()
                fileName = Regex("""filename="([^"]*)"""").find(line)?.groupValues?.getOrNull(1)?.ifBlank { null }
            } else if (line.startsWith("Content-Type:", ignoreCase = true)) {
                contentType = line.substringAfter(':').trim().ifBlank { null }
            }
        }

        if (fieldName.isBlank()) return null
        val payloadBytes = if (bodyStart <= end) body.copyOfRange(bodyStart, end) else ByteArray(0)
        return MultipartPart(
            name = fieldName,
            fileName = fileName?.substringAfterLast('/')?.substringAfterLast('\\'),
            contentType = contentType,
            data = payloadBytes,
        )
    }

    private fun skipLineBreak(buf: ByteArray, offset: Int): Int {
        return when {
            offset + 1 < buf.size && buf[offset] == CRLF[0] && buf[offset + 1] == CRLF[1] -> offset + 2
            offset < buf.size && buf[offset] == LF[0] -> offset + 1
            else -> offset
        }
    }

    internal fun indexOfBytes(haystack: ByteArray, needle: ByteArray, fromIndex: Int, toIndex: Int = haystack.size): Int {
        if (needle.isEmpty() || toIndex - fromIndex < needle.size) return -1
        val limit = toIndex - needle.size
        val first = needle[0]
        var i = fromIndex
        while (i <= limit) {
            if (haystack[i] != first) {
                while (++i <= limit && haystack[i] != first) {
                    // scan
                }
            }
            if (i <= limit) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) {
                    j++
                }
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }
}

class LaptopBridgeServer(
    private val context: Context? = null,
    private val onReceiveUpload: suspend (LaptopUploadPayload) -> Result<LaptopUploadResult>,
) {
    companion object {
        const val MAX_BODY_BYTES = 52L * 1024L * 1024L
        private const val MAX_HEADER_BYTES = 32 * 1024
        private val random = SecureRandom()

        private val EXCLUDED_IFACE_PREFIXES = listOf(
            "rmnet", "ccmni", "pdp", "v4-rmnet", "tun", "tap", "ppp", "wg", "dummy", "sit", "ip6tnl",
        )

        fun discoverLanUrls(port: Int): List<String> {
            val ranked = mutableListOf<Pair<Int, String>>()
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.lowercase(Locale.US)
                    if (EXCLUDED_IFACE_PREFIXES.any { name.startsWith(it) }) continue
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("wifi") -> 0
                        name.startsWith("ap") || name.startsWith("swlan") -> 1
                        name.startsWith("eth") || name.startsWith("en") -> 2
                        name.startsWith("rndis") || name.startsWith("usb") -> 3
                        else -> 5
                    }
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isAnyLocalAddress) {
                            val host = addr.hostAddress ?: continue
                            if (host.startsWith("169.254.")) continue
                            val siteBoost = if (addr.isSiteLocalAddress) priority else priority + 10
                            ranked.add(siteBoost to "http://$host:$port")
                        }
                    }
                }
            }
            return ranked.sortedBy { it.first }.map { it.second }.distinct()
        }

        internal fun buildNetworkHint(lanUrls: List<String>): String? {
            return when {
                lanUrls.isEmpty() ->
                    "No Wi-Fi or Hotspot IP detected on this phone. Connect Phone & Laptop to the same Wi-Fi (or turn on this phone's Wi-Fi Hotspot), then tap Refresh IP — or use Scan Laptop QR below."
                lanUrls.all { it.contains("://10.0.2.") } ->
                    "Emulator network detected (10.0.2.x isn't directly reachable from a separate laptop). On a physical phone over Wi-Fi/Hotspot this address connects directly; or use Scan Laptop QR below."
                else -> null
            }
        }

        internal fun verifyPinConstantTime(expected: String, supplied: String): Boolean {
            if (expected.isBlank() || supplied.isBlank()) return false
            val a = expected.trim().toByteArray(Charsets.UTF_8)
            val b = supplied.trim().toByteArray(Charsets.UTF_8)
            return a.size == b.size && MessageDigest.isEqual(a, b)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    private val _state = MutableStateFlow(LaptopBridgeState())
    val state: StateFlow<LaptopBridgeState> = _state.asStateFlow()

    @Synchronized
    fun start(preferredPort: Int = LaptopBridgeState.DEFAULT_BRIDGE_PORT, bindAnyOnLoopback: Boolean = true): Result<LaptopBridgeState> {
        if (_state.value.isRunning && serverSocket != null && !serverSocket!!.isClosed) {
            refreshNetworkAddresses()
            return Result.success(_state.value)
        }
        return try {
            val socket = runCatching { ServerSocket(preferredPort) }
                .getOrElse { ServerSocket(0) }
            serverSocket = socket
            val actualPort = socket.localPort
            val pin = "%04d".format(Locale.US, 1000 + random.nextInt(9000))
            val lanUrls = discoverLanUrls(actualPort)
            val primary = lanUrls.firstOrNull()
                ?: if (bindAnyOnLoopback) "http://127.0.0.1:$actualPort" else ""
            val qr = if (primary.isNotBlank()) "$primary/?pin=$pin" else ""

            val startedState = LaptopBridgeState(
                isRunning = true,
                port = actualPort,
                primaryUrl = primary,
                qrUrl = qr,
                alternateUrls = lanUrls,
                pinCode = pin,
                serviceName = "MikeVault-Drop",
                errorMessage = buildNetworkHint(lanUrls),
                recentTransfers = _state.value.recentTransfers,
            )
            _state.value = startedState
            registerNsd(actualPort)

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClient(client) }
                }
            }
            Result.success(startedState)
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Failed to start laptop receiver."
            _state.update { it.copy(isRunning = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    fun refreshNetworkAddresses() {
        val current = _state.value
        if (!current.isRunning) return
        val lanUrls = discoverLanUrls(current.port)
        val primary = lanUrls.firstOrNull() ?: current.primaryUrl
        val qr = if (primary.isNotBlank() && current.pinCode.isNotBlank()) "$primary/?pin=${current.pinCode}" else ""
        _state.update {
            it.copy(
                primaryUrl = primary,
                qrUrl = qr,
                alternateUrls = lanUrls,
                errorMessage = buildNetworkHint(lanUrls),
            )
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        unregisterNsd()
        _state.update {
            it.copy(
                isRunning = false,
                primaryUrl = "",
                qrUrl = "",
                alternateUrls = emptyList(),
                errorMessage = null,
            )
        }
    }

    private fun registerNsd(port: Int) {
        val ctx = context ?: return
        runCatching {
            val mgr = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val info = NsdServiceInfo().apply {
                serviceName = "MikeVault-Drop"
                serviceType = "_http._tcp."
                this.port = port
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    _state.update { it.copy(serviceName = serviceInfo.serviceName ?: "MikeVault-Drop") }
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsdManager = mgr
            nsdListener = listener
            @Suppress("DEPRECATION")
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsd() {
        val mgr = nsdManager
        val listener = nsdListener
        if (mgr != null && listener != null) {
            runCatching { mgr.unregisterService(listener) }
        }
        nsdManager = null
        nsdListener = null
    }

    private suspend fun handleClient(client: Socket) {
        client.soTimeout = 30_000
        try {
            client.use { sock ->
                val input = BufferedInputStream(sock.getInputStream(), 16 * 1024)
                val out = sock.getOutputStream()

                val headerText = readHttpHeaderBlock(input) ?: return
                val headerLines = headerText.split("\r\n", "\n")
                val requestLine = headerLines.firstOrNull().orEmpty().trim()
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeJsonResponse(out, 400, "Bad Request", """{"ok":false,"error":"Malformed HTTP request"}""")
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')

                val headers = mutableMapOf<String, String>()
                for (i in 1 until headerLines.size) {
                    val line = headerLines[i]
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase(Locale.US)
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                when {
                    method == "OPTIONS" -> {
                        writeEmptyCorsResponse(out)
                    }

                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        val htmlBytes = LaptopPortalHtml.buildHtmlPage("Mike Vault").toByteArray(Charsets.UTF_8)
                        writeBinaryResponse(out, 200, "OK", "text/html; charset=utf-8", htmlBytes)
                    }

                    method == "GET" && path == "/api/ping" -> {
                        val json = JSONObject().apply {
                            put("ok", true)
                            put("service", _state.value.serviceName)
                            put("requiresPin", true)
                        }
                        writeJsonResponse(out, 200, "OK", json.toString())
                    }

                    method == "POST" && path == "/api/upload" -> {
                        val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                        if (contentLength < 0L) {
                            writeJsonResponse(out, 411, "Length Required", """{"ok":false,"error":"Missing Content-Length header."}""")
                            return
                        }
                        if (contentLength > MAX_BODY_BYTES) {
                            writeJsonResponse(out, 413, "Payload Too Large", """{"ok":false,"error":"Upload exceeds 50 MB limit."}""")
                            return
                        }
                        val bodyBytes = readExactBytes(input, contentLength.toInt()) ?: run {
                            writeJsonResponse(out, 400, "Bad Request", """{"ok":false,"error":"Connection closed before upload finished."}""")
                            return
                        }
                        handleUploadRequest(headers, rawTarget, bodyBytes, out)
                    }

                    else -> {
                        writeJsonResponse(out, 404, "Not Found", """{"ok":false,"error":"Endpoint not found"}""")
                    }
                }
            }
        } catch (_: Exception) {
            // Client disconnected or timed out; ignore cleanly
        }
    }

    private suspend fun handleUploadRequest(
        headers: Map<String, String>,
        rawTarget: String,
        bodyBytes: ByteArray,
        out: OutputStream,
    ) {
        val contentType = headers["content-type"].orEmpty()
        val headerPin = headers["x-vault-pin"].orEmpty()
        var suppliedPin = headerPin

        val payload: LaptopUploadPayload = when {
            contentType.contains("multipart/form-data", ignoreCase = true) -> {
                val boundary = HttpMultipartParser.extractBoundary(contentType) ?: run {
                    writeJsonResponse(out, 400, "Bad Request", """{"ok":false,"error":"Missing multipart boundary."}""")
                    return
                }
                val multiparts = HttpMultipartParser.parseMultipartBody(bodyBytes, boundary)
                fun textField(name: String): String =
                    multiparts.firstOrNull { it.name == name }?.data?.toString(Charsets.UTF_8)?.trim().orEmpty()
                val filePart = multiparts.firstOrNull { it.name == "file" }
                val iconPart = multiparts.firstOrNull { it.name == "iconFile" }
                if (suppliedPin.isBlank()) suppliedPin = textField("pin")
                LaptopUploadPayload(
                    mode = textField("mode").ifBlank { "file" },
                    title = textField("title"),
                    description = textField("description"),
                    category = textField("category"),
                    publishNow = textField("publishNow").equals("true", ignoreCase = true),
                    sourceUrl = textField("sourceUrl"),
                    sourceCode = multiparts.firstOrNull { it.name == "sourceCode" }?.data?.toString(Charsets.UTF_8).orEmpty(),
                    fileName = filePart?.fileName.orEmpty(),
                    fileBytes = filePart?.data?.takeIf { it.isNotEmpty() },
                    iconBytes = iconPart?.data?.takeIf { it.isNotEmpty() },
                    iconFileName = iconPart?.fileName.orEmpty(),
                )
            }

            contentType.contains("application/json", ignoreCase = true) -> {
                val json = runCatching { JSONObject(bodyBytes.toString(Charsets.UTF_8)) }.getOrNull() ?: run {
                    writeJsonResponse(out, 400, "Bad Request", """{"ok":false,"error":"Invalid JSON payload."}""")
                    return
                }
                if (suppliedPin.isBlank()) suppliedPin = json.optString("pin", "")
                LaptopUploadPayload(
                    mode = json.optString("mode", "link"),
                    title = json.optString("title", ""),
                    description = json.optString("description", ""),
                    category = json.optString("category", ""),
                    publishNow = json.optBoolean("publishNow", false),
                    sourceUrl = json.optString("sourceUrl", ""),
                    sourceCode = json.optString("sourceCode", ""),
                    fileName = json.optString("fileName", ""),
                    fileBytes = null,
                    iconBytes = null,
                    iconFileName = "",
                )
            }

            else -> {
                val params = parseUrlEncoded(bodyBytes.toString(Charsets.UTF_8))
                if (suppliedPin.isBlank()) suppliedPin = params["pin"].orEmpty()
                LaptopUploadPayload(
                    mode = params["mode"].orEmpty().ifBlank { "link" },
                    title = params["title"].orEmpty(),
                    description = params["description"].orEmpty(),
                    category = params["category"].orEmpty(),
                    publishNow = params["publishNow"].equals("true", ignoreCase = true),
                    sourceUrl = params["sourceUrl"].orEmpty(),
                    sourceCode = params["sourceCode"].orEmpty(),
                    fileName = params["fileName"].orEmpty(),
                    fileBytes = null,
                    iconBytes = null,
                    iconFileName = "",
                )
            }
        }

        val queryPin = rawTarget.substringAfter('?', "")
            .split('&')
            .firstOrNull { it.startsWith("pin=") }
            ?.substringAfter("pin=")
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            .orEmpty()
        val effectivePin = suppliedPin.ifBlank { queryPin }

        if (!verifyPinConstantTime(_state.value.pinCode, effectivePin)) {
            writeJsonResponse(
                out,
                401,
                "Unauthorized",
                """{"ok":false,"error":"Invalid 4-digit pairing PIN. Check the PIN displayed in Mike Vault."}""",
            )
            return
        }

        val result = onReceiveUpload(payload)
        result.fold(
            onSuccess = { uploaded ->
                val event = LaptopTransferEvent(
                    id = UUID.randomUUID().toString(),
                    title = uploaded.name,
                    kind = uploaded.kind,
                    appId = uploaded.appId,
                    isLive = uploaded.isLive,
                )
                _state.update { state ->
                    state.copy(recentTransfers = (listOf(event) + state.recentTransfers).take(8))
                }
                val resp = JSONObject().apply {
                    put("ok", true)
                    put("appId", uploaded.appId)
                    put("name", uploaded.name)
                    put("kind", uploaded.kind)
                    put("isLive", uploaded.isLive)
                    put("summary", uploaded.summary)
                }
                writeJsonResponse(out, 200, "OK", resp.toString())
            },
            onFailure = { err ->
                val resp = JSONObject().apply {
                    put("ok", false)
                    put("error", err.localizedMessage ?: "Failed to import uploaded project.")
                }
                writeJsonResponse(out, 400, "Bad Request", resp.toString())
            },
        )
    }

    private fun parseUrlEncoded(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull() ?: return@mapNotNull null
            val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull().orEmpty()
            k to v
        }.toMap()
    }

    private fun readHttpHeaderBlock(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev1 = -1
        var prev2 = -1
        var prev3 = -1
        while (baos.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return baos.toByteArray().toString(Charsets.UTF_8).trimEnd('\r', '\n')
            }
            if (prev1 == '\n'.code && b == '\n'.code) {
                return baos.toByteArray().toString(Charsets.UTF_8).trimEnd('\r', '\n')
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray? {
        if (count == 0) return ByteArray(0)
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read == -1) return null
            offset += read
        }
        return out
    }

    private fun writeJsonResponse(out: OutputStream, status: Int, reason: String, json: String) {
        writeBinaryResponse(out, status, reason, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun writeBinaryResponse(out: OutputStream, status: Int, reason: String, contentType: String, body: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun writeEmptyCorsResponse(out: OutputStream) {
        val header = buildString {
            append("HTTP/1.1 204 No Content\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, X-Vault-Pin\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.flush()
    }
}
