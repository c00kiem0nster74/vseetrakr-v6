package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale

data class UploadedWatchlistPayload(
    val sourceHint: String, // auto | imdb | letterboxd | custom
    val fileName: String,
    val content: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

data class ExportedWatchlistPayload(
    val watchlistId: String,
    val watchlistName: String,
    val fileName: String,
    val contentType: String,
    val content: String,
    val format: String
)

data class LocalImportServerState(
    val isRunning: Boolean = false,
    val port: Int = LocalImportHttpServer.DEFAULT_PORT,
    val url: String = "",
    val pin: String = "",
    val errorMessage: String? = null
) {
    fun buildExportUrl(): String = if (isRunning && url.isNotBlank() && pin.isNotBlank()) {
        "$url/export?pin=$pin"
    } else {
        ""
    }

    fun buildAvatarUploadUrl(profileId: String): String = if (isRunning && url.isNotBlank() && pin.isNotBlank()) {
        val safeId = java.net.URLEncoder.encode(profileId.ifBlank { "primary" }, "UTF-8")
        "$url/avatar?pin=$pin&profileId=$safeId"
    } else {
        ""
    }
}

/**
 * Lightweight, zero-dependency local HTTP upload server using `java.net.ServerSocket` + Coroutines.
 *
 * Designed for Android TV boxes (vSeeBox V6 Plus) where `ACTION_OPEN_DOCUMENT` is unavailable:
 * - Auto-starts on Import screen open with a fresh per-session 4-digit PIN
 * - Enforces PIN validation and a 10 MB body limit
 * - Parses uploads strictly in-memory (no filesystem writes from untrusted filenames)
 * - HTML-escapes all reflected text
 * - Auto-stops cleanly when leaving the Import screen
 */
class LocalImportHttpServer(
    private val requestedPort: Int = DEFAULT_PORT,
    private val pinGenerator: () -> String = { generateFourDigitPin() },
    private val onPayloadReceived: (UploadedWatchlistPayload) -> Unit,
    private val onAvatarUploaded: ((profileId: String, bytes: ByteArray, fileName: String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "LocalImportHttpServer"
        const val DEFAULT_PORT = 8080
        const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024 // 10 MB cap
        private const val SOCKET_TIMEOUT_MS = 15_000

        fun generateFourDigitPin(): String {
            val code = SecureRandom().nextInt(9000) + 1000
            return code.toString()
        }

        fun escapeHtml(input: String): String = buildString(input.length) {
            input.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }

        fun resolveLocalIpv4Address(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching "127.0.0.1"
                val candidates = mutableListOf<String>()
                while (interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress.orEmpty()
                            if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                                return@runCatching host
                            }
                            if (host.isNotBlank()) candidates.add(host)
                        }
                    }
                }
                candidates.firstOrNull() ?: "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var activePin: String = ""

    @Volatile
    private var activeExportPayload: ExportedWatchlistPayload? = null

    @Volatile
    private var exportProvider: ((formatKey: String) -> ExportedWatchlistPayload?)? = null

    @Volatile
    private var activeAvatarProfileId: String = "primary"

    fun setAvatarUploadTarget(profileId: String?) {
        activeAvatarProfileId = profileId?.trim()?.takeIf { it.isNotEmpty() } ?: "primary"
    }

    fun setExportPayload(payload: ExportedWatchlistPayload?) {
        activeExportPayload = payload
    }

    fun getExportPayload(): ExportedWatchlistPayload? = activeExportPayload

    /**
     * Registers a dynamic multi-format export callback (e.g., backed by `DataImportExportManager`)
     * so `GET /export?pin=XXXX&format=trakt_json|trakt_csv|imdb_csv|letterboxd_csv|vseebox_json|custom_json|custom_csv`
     * generates and serves the requested format on demand over LAN.
     */
    fun setDynamicExportProvider(provider: ((formatKey: String) -> ExportedWatchlistPayload?)?) {
        exportProvider = provider
    }

    fun getActivePin(): String = activePin

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null

    fun currentPin(): String = activePin

    fun boundPort(): Int = serverSocket?.localPort ?: requestedPort

    fun start(): LocalImportServerState {
        stop()
        val pin = pinGenerator()
        activePin = pin
        return try {
            val socket = ServerSocket(requestedPort).apply {
                reuseAddress = true
            }
            serverSocket = socket
            val actualPort = socket.localPort
            val hostIp = resolveLocalIpv4Address()
            val url = "http://$hostIp:$actualPort"

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    launch {
                        handleClient(client)
                    }
                }
            }
            LocalImportServerState(
                isRunning = true,
                port = actualPort,
                url = url,
                pin = pin,
                errorMessage = null
            )
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to bind local upload server on port $requestedPort: ${e.message}")
            LocalImportServerState(
                isRunning = false,
                port = requestedPort,
                url = "",
                pin = pin,
                errorMessage = "Port $requestedPort unavailable: ${e.message ?: "could not start server"}"
            )
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activePin = ""
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(client.getInputStream())
                val output = client.getOutputStream()

                val requestLine = readLineCrLf(input) ?: return
                val parts = requestLine.trim().split(" ")
                if (parts.size < 2) {
                    writeResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Bad Request")
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val fullPath = parts[1]
                val pathOnly = fullPath.substringBefore("?")
                val queryParams = parseQueryParams(fullPath.substringAfter("?", ""))

                val headers = linkedMapOf<String, String>()
                while (true) {
                    val line = readLineCrLf(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val k = line.substring(0, colon).trim().lowercase(Locale.US)
                        val v = line.substring(colon + 1).trim()
                        headers[k] = v
                    }
                }

                when {
                    method == "GET" && (pathOnly == "/" || pathOnly == "/index.html") -> {
                        writeResponse(output, 200, "OK", "text/html; charset=utf-8", renderUploadPageHtml())
                    }
                    method == "GET" && pathOnly == "/avatar" -> {
                        val targetProfileId = queryParams["profileid"]?.trim()?.takeIf { it.isNotEmpty() }
                            ?: activeAvatarProfileId
                        val prefillPin = queryParams["pin"]?.trim().orEmpty()
                        writeResponse(
                            output,
                            200,
                            "OK",
                            "text/html; charset=utf-8",
                            renderAvatarUploadPageHtml(targetProfileId, prefillPin)
                        )
                    }
                    method == "GET" && pathOnly == "/export" -> {
                        handleExport(output, queryParams)
                    }
                    method == "POST" && pathOnly == "/upload" -> {
                        handleUpload(input, output, headers, queryParams)
                    }
                    method == "POST" && pathOnly == "/avatar-upload" -> {
                        handleAvatarUpload(input, output, headers, queryParams)
                    }
                    else -> {
                        writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not Found")
                    }
                }
            }.onFailure { err ->
                Log.d(TAG, "Client socket error: ${err.message}")
            }
        }
    }

    private fun handleExport(
        output: OutputStream,
        queryParams: Map<String, String>
    ) {
        val submittedPin = queryParams["pin"]?.trim().orEmpty()
        if (activePin.isBlank() || submittedPin != activePin) {
            writeResponse(
                output = output,
                statusCode = 403,
                statusText = "Forbidden",
                contentType = "text/plain; charset=utf-8",
                body = "Invalid or missing 4-digit TV PIN."
            )
            return
        }
        val requestedFormat = queryParams["format"]?.trim()?.lowercase(Locale.US).orEmpty()
        val export = if (requestedFormat.isNotBlank()) {
            runCatching { exportProvider?.invoke(requestedFormat) }.getOrNull() ?: activeExportPayload
        } else {
            activeExportPayload ?: runCatching { exportProvider?.invoke("custom_json") }.getOrNull()
        }
        if (export == null) {
            writeResponse(
                output = output,
                statusCode = 404,
                statusText = "Not Found",
                contentType = "text/plain; charset=utf-8",
                body = "No watchlist export is currently staged on the TV."
            )
            return
        }
        val safeFileName = sanitizeDisplayFileName(export.fileName)
        writeResponse(
            output = output,
            statusCode = 200,
            statusText = "OK",
            contentType = export.contentType,
            body = export.content,
            extraHeaders = mapOf("Content-Disposition" to "attachment; filename=\"$safeFileName\"")
        )
    }

    private fun handleUpload(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        queryParams: Map<String, String>
    ) {
        val contentLength = headers["content-length"]?.toIntOrNull() ?: -1
        if (contentLength > MAX_UPLOAD_BYTES) {
            writeResponse(
                output,
                413,
                "Payload Too Large",
                "text/html; charset=utf-8",
                renderResultHtml("Upload Too Large", "Maximum allowed file size is 10 MB.", success = false)
            )
            return
        }
        if (contentLength <= 0) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("Empty Upload", "Please select a CSV or JSON file to upload.", success = false)
            )
            return
        }

        val bodyBytes = readExactBytes(input, contentLength)
        if (bodyBytes == null) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("Incomplete Upload", "Connection closed before upload finished.", success = false)
            )
            return
        }

        val contentType = headers["content-type"].orEmpty()
        val headerPin = headers["x-upload-pin"]?.trim().orEmpty()
        val queryPin = queryParams["pin"]?.trim().orEmpty()
        val querySource = queryParams["source"]?.trim().orEmpty()

        var submittedPin = headerPin.ifBlank { queryPin }
        var sourceHint = querySource.ifBlank { "auto" }
        var fileName = "watchlist.csv"
        var fileContent = ""

        if (contentType.contains("multipart/form-data", ignoreCase = true)) {
            val boundary = extractBoundary(contentType)
            if (boundary.isNullOrBlank()) {
                writeResponse(
                    output,
                    400,
                    "Bad Request",
                    "text/html; charset=utf-8",
                    renderResultHtml("Invalid Multipart Upload", "Missing form boundary.", success = false)
                )
                return
            }
            val parsedParts = parseMultipartFormData(bodyBytes, boundary)
            parsedParts.forEach { part ->
                when (part.name) {
                    "pin" -> if (submittedPin.isBlank()) submittedPin = part.content.trim()
                    "source" -> if (part.content.isNotBlank()) sourceHint = part.content.trim()
                    "rawText" -> if (fileContent.isBlank() && part.content.isNotBlank()) {
                        fileContent = part.content
                        if (fileName == "watchlist.csv") fileName = "pasted_watchlist.txt"
                    }
                    "file" -> if (part.content.isNotBlank()) {
                        fileContent = part.content
                        if (!part.fileName.isNullOrBlank()) {
                            fileName = sanitizeDisplayFileName(part.fileName)
                        }
                    }
                }
            }
        } else {
            fileContent = String(bodyBytes, StandardCharsets.UTF_8)
            val queryFile = queryParams["filename"]
            if (!queryFile.isNullOrBlank()) {
                fileName = sanitizeDisplayFileName(queryFile)
            }
        }

        if (activePin.isBlank() || submittedPin != activePin) {
            writeResponse(
                output,
                403,
                "Forbidden",
                "text/html; charset=utf-8",
                renderResultHtml(
                    "Invalid PIN",
                    "The 4-digit PIN did not match the PIN shown on your TV screen.",
                    success = false
                )
            )
            return
        }

        if (fileContent.isBlank()) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("No File Content", "Please pick a CSV/JSON file or paste content.", success = false)
            )
            return
        }

        onPayloadReceived(
            UploadedWatchlistPayload(
                sourceHint = sourceHint.lowercase(Locale.US),
                fileName = fileName,
                content = fileContent
            )
        )

        val safeName = escapeHtml(fileName)
        writeResponse(
            output,
            200,
            "OK",
            "text/html; charset=utf-8",
            renderResultHtml(
                "Sent to vSeeTrakr TV",
                "Uploaded $safeName (${fileContent.length} chars). Look at your TV to preview and confirm the import.",
                success = true
            )
        )
    }

    private data class MultipartField(
        val name: String,
        val fileName: String?,
        val content: String,
        val rawBytes: ByteArray = ByteArray(0)
    )

    private fun handleAvatarUpload(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        queryParams: Map<String, String>
    ) {
        val contentLength = headers["content-length"]?.toIntOrNull() ?: -1
        if (contentLength <= 0 || contentLength > MAX_UPLOAD_BYTES) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("Invalid Avatar Upload", "Choose an image under 10 MB.", success = false)
            )
            return
        }
        val bodyBytes = readExactBytes(input, contentLength)
        if (bodyBytes == null) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("Incomplete Upload", "Connection closed early.", success = false)
            )
            return
        }

        val contentType = headers["content-type"].orEmpty()
        var submittedPin = headers["x-upload-pin"]?.trim().orEmpty().ifBlank { queryParams["pin"]?.trim().orEmpty() }
        var profileId = queryParams["profileid"]?.trim().orEmpty().ifBlank { activeAvatarProfileId }
        var fileName = "avatar.png"
        var imageBytes = ByteArray(0)

        if (contentType.contains("multipart/form-data", ignoreCase = true)) {
            val boundary = extractBoundary(contentType)
            if (boundary.isNullOrBlank()) {
                writeResponse(
                    output,
                    400,
                    "Bad Request",
                    "text/html; charset=utf-8",
                    renderResultHtml("Invalid Multipart", "Missing multipart boundary.", success = false)
                )
                return
            }
            parseMultipartBinary(bodyBytes, boundary).forEach { part ->
                when (part.name) {
                    "pin" -> if (submittedPin.isBlank()) submittedPin = String(part.rawBytes, StandardCharsets.UTF_8).trim()
                    "profileId" -> {
                        val v = String(part.rawBytes, StandardCharsets.UTF_8).trim()
                        if (v.isNotEmpty()) profileId = v
                    }
                    "avatar", "file" -> {
                        if (part.rawBytes.isNotEmpty()) {
                            imageBytes = part.rawBytes
                            if (!part.fileName.isNullOrBlank()) {
                                fileName = sanitizeDisplayFileName(part.fileName)
                            }
                        }
                    }
                }
            }
        } else {
            imageBytes = bodyBytes
            val queryFile = queryParams["filename"]
            if (!queryFile.isNullOrBlank()) fileName = sanitizeDisplayFileName(queryFile)
        }

        if (activePin.isBlank() || submittedPin != activePin) {
            writeResponse(
                output,
                403,
                "Forbidden",
                "text/html; charset=utf-8",
                renderResultHtml("Invalid PIN", "The 4-digit PIN did not match your TV screen.", success = false)
            )
            return
        }
        if (imageBytes.isEmpty()) {
            writeResponse(
                output,
                400,
                "Bad Request",
                "text/html; charset=utf-8",
                renderResultHtml("No Image Selected", "Please select a PNG, JPEG, or WebP image.", success = false)
            )
            return
        }

        onAvatarUploaded?.invoke(profileId, imageBytes, fileName)
        writeResponse(
            output,
            200,
            "OK",
            "text/html; charset=utf-8",
            renderResultHtml(
                "Avatar Updated",
                "Uploaded ${escapeHtml(fileName)} (${imageBytes.size / 1024} KB). Your TV profile avatar has been updated.",
                success = true
            )
        )
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int): Int {
        if (needle.isEmpty() || start < 0) return -1
        val limit = haystack.size - needle.size
        var i = start
        while (i <= limit) {
            var matched = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
            i++
        }
        return -1
    }

    private fun parseMultipartBinary(body: ByteArray, boundary: String): List<MultipartField> {
        val delimiter = "--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val crlf2 = "\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1)
        val lf2 = "\n\n".toByteArray(StandardCharsets.ISO_8859_1)
        val result = mutableListOf<MultipartField>()
        var cursor = indexOfBytes(body, delimiter, 0)
        while (cursor >= 0) {
            var partStart = cursor + delimiter.size
            if (partStart + 1 < body.size && body[partStart] == '-'.code.toByte() && body[partStart + 1] == '-'.code.toByte()) {
                break
            }
            if (partStart < body.size && body[partStart] == '\r'.code.toByte()) partStart++
            if (partStart < body.size && body[partStart] == '\n'.code.toByte()) partStart++
            val nextBoundary = indexOfBytes(body, delimiter, partStart)
            if (nextBoundary < 0) break
            var partEnd = nextBoundary
            if (partEnd >= 2 && body[partEnd - 2] == '\r'.code.toByte() && body[partEnd - 1] == '\n'.code.toByte()) {
                partEnd -= 2
            } else if (partEnd >= 1 && body[partEnd - 1] == '\n'.code.toByte()) {
                partEnd -= 1
            }
            var headerEnd = indexOfBytes(body, crlf2, partStart)
            var sepLen = 4
            if (headerEnd < 0 || headerEnd >= partEnd) {
                headerEnd = indexOfBytes(body, lf2, partStart)
                sepLen = 2
            }
            if (headerEnd in partStart until partEnd) {
                val headerBlock = String(body, partStart, headerEnd - partStart, StandardCharsets.UTF_8)
                val dataStart = headerEnd + sepLen
                val dataBytes = if (dataStart <= partEnd) body.copyOfRange(dataStart, partEnd) else ByteArray(0)
                val nameMatch = Regex("name=\"([^\"]+)\"").find(headerBlock)
                val fileMatch = Regex("filename=\"([^\"]*)\"").find(headerBlock)
                val fieldName = nameMatch?.groupValues?.getOrNull(1).orEmpty()
                if (fieldName.isNotBlank()) {
                    result.add(
                        MultipartField(
                            name = fieldName,
                            fileName = fileMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() },
                            content = "",
                            rawBytes = dataBytes
                        )
                    )
                }
            }
            cursor = nextBoundary
        }
        return result
    }

    private fun renderAvatarUploadPageHtml(profileId: String, prefillPin: String): String {
        val safeProfile = escapeHtml(profileId)
        val safePin = escapeHtml(prefillPin)
        return """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>vSeeTrakr Profile Avatar Upload</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0B1220; color: #F1F5F9; margin: 0; padding: 20px; }
            .card { max-width: 520px; margin: 0 auto; background: #141E33; border: 1px solid #263554; border-radius: 16px; padding: 24px; }
            h1 { margin: 0 0 8px; font-size: 22px; color: #38BDF8; }
            p { margin: 0 0 18px; color: #94A3B8; font-size: 14px; line-height: 1.5; }
            label { display: block; font-size: 13px; font-weight: 600; margin: 14px 0 6px; color: #CBD5E1; }
            input { width: 100%; box-sizing: border-box; padding: 12px; border-radius: 10px; border: 1px solid #334155; background: #0F172A; color: #F8FAFC; font-size: 15px; }
            button { margin-top: 20px; width: 100%; padding: 14px; border: none; border-radius: 10px; background: #00E676; color: #052E16; font-weight: 700; font-size: 16px; cursor: pointer; }
          </style>
        </head>
        <body>
          <div class="card">
            <h1>Upload Profile Avatar</h1>
            <p>Select a photo from your phone to use as your vSeeTrakr TV profile avatar.</p>
            <form method="POST" action="/avatar-upload" enctype="multipart/form-data">
              <input type="hidden" name="profileId" value="$safeProfile" />
              <label for="pin">4-Digit TV PIN</label>
              <input id="pin" name="pin" type="text" inputmode="numeric" maxlength="4" pattern="[0-9]{4}" required value="$safePin" placeholder="Enter PIN shown on TV" />
              <label for="avatar">Choose Image (PNG, JPG, WebP)</label>
              <input id="avatar" name="avatar" type="file" accept="image/*" required />
              <button type="submit">Send Avatar to TV</button>
            </form>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun extractBoundary(contentType: String): String? {
        val parts = contentType.split(";")
        for (p in parts) {
            val trimmed = p.trim()
            if (trimmed.startsWith("boundary=", ignoreCase = true)) {
                return trimmed.substringAfter("=").trim().trim('"')
            }
        }
        return null
    }

    private fun parseMultipartFormData(body: ByteArray, boundary: String): List<MultipartField> {
        val raw = String(body, StandardCharsets.UTF_8)
        val delimiter = "--$boundary"
        val sections = raw.split(delimiter)
        val result = mutableListOf<MultipartField>()
        for (section in sections) {
            val trimmed = section.trimStart('\r', '\n')
            if (trimmed.isEmpty() || trimmed.startsWith("--")) continue
            val headerEndIdx = trimmed.indexOf("\r\n\r\n")
            val sepLen = if (headerEndIdx >= 0) 4 else 2
            val actualEnd = if (headerEndIdx >= 0) headerEndIdx else trimmed.indexOf("\n\n")
            if (actualEnd < 0) continue
            val headerBlock = trimmed.substring(0, actualEnd)
            val contentBlock = trimmed.substring(actualEnd + sepLen)
                .removeSuffix("\r\n")
                .removeSuffix("\n")
            val nameMatch = Regex("name=\"([^\"]+)\"").find(headerBlock)
            val fileMatch = Regex("filename=\"([^\"]*)\"").find(headerBlock)
            val fieldName = nameMatch?.groupValues?.getOrNull(1).orEmpty()
            if (fieldName.isNotBlank()) {
                result.add(
                    MultipartField(
                        name = fieldName,
                        fileName = fileMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() },
                        content = contentBlock
                    )
                )
            }
        }
        return result
    }

    private fun sanitizeDisplayFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        return base.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").take(80).ifBlank { "upload.csv" }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
            val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
            if (k.isBlank()) null else k.lowercase(Locale.US) to v
        }.toMap()
    }

    private fun readLineCrLf(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        var anyRead = false
        while (true) {
            val b = input.read()
            if (b == -1) break
            anyRead = true
            if (b == '\n'.code) break
            if (prev == '\r'.code) baos.write(prev)
            if (b != '\r'.code) baos.write(b)
            prev = b
            if (baos.size() > 16_384) break
        }
        if (!anyRead && baos.size() == 0) return null
        return baos.toString("UTF-8")
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray? {
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read <= 0) return null
            offset += read
        }
        return buffer
    }

    private fun writeResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val extraBlock = if (extraHeaders.isEmpty()) {
            ""
        } else {
            extraHeaders.entries.joinToString("") { (k, v) -> "$k: $v\r\n" }
        }
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append(extraBlock)
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    private fun renderUploadPageHtml(): String {
        val exportCard = when {
            activeExportPayload != null -> {
                val export = activeExportPayload!!
                val safeName = escapeHtml(export.watchlistName)
                val safeFile = escapeHtml(export.fileName)
                """
                <div class="card" style="margin-bottom: 16px; border-color: #22C55E;">
                  <h1 style="color: #4ADE80;">Download Exported Watchlist</h1>
                  <p><strong>$safeName</strong> ($safeFile) is ready. Enter your 4-digit TV PIN to download.</p>
                  <form method="GET" action="/export">
                    <label for="exportPin">4-Digit TV PIN</label>
                    <input id="exportPin" name="pin" type="text" inputmode="numeric" maxlength="4" pattern="[0-9]{4}" required placeholder="Enter PIN shown on TV" />
                    <label for="exportFormat">Export Format</label>
                    <select id="exportFormat" name="format">
                      <option value="">Default ($safeFile)</option>
                      <option value="trakt_json">Trakt JSON</option>
                      <option value="trakt_csv">Trakt CSV</option>
                      <option value="imdb_csv">IMDb CSV</option>
                      <option value="letterboxd_csv">Letterboxd CSV</option>
                      <option value="vseebox_json">Watch on vSeeBox JSON</option>
                      <option value="custom_json">Custom JSON</option>
                      <option value="custom_csv">Custom CSV</option>
                    </select>
                    <button type="submit" style="background:#16A34A;color:#FFFFFF;">Download Export</button>
                  </form>
                </div>
                """.trimIndent()
            }
            exportProvider != null -> {
                """
                <div class="card" style="margin-bottom: 16px; border-color: #22C55E;">
                  <h1 style="color: #4ADE80;">Export Watchlists from TV</h1>
                  <p>Enter your 4-digit TV PIN and select any supported export format.</p>
                  <form method="GET" action="/export">
                    <label for="exportPin">4-Digit TV PIN</label>
                    <input id="exportPin" name="pin" type="text" inputmode="numeric" maxlength="4" pattern="[0-9]{4}" required placeholder="Enter PIN shown on TV" />
                    <label for="exportFormat">Export Format</label>
                    <select id="exportFormat" name="format">
                      <option value="trakt_json">Trakt JSON</option>
                      <option value="trakt_csv">Trakt CSV</option>
                      <option value="imdb_csv">IMDb CSV</option>
                      <option value="letterboxd_csv">Letterboxd CSV</option>
                      <option value="vseebox_json">Watch on vSeeBox JSON</option>
                      <option value="custom_json">Custom JSON</option>
                      <option value="custom_csv">Custom CSV</option>
                    </select>
                    <button type="submit" style="background:#16A34A;color:#FFFFFF;">Download Export</button>
                  </form>
                </div>
                """.trimIndent()
            }
            else -> ""
        }
        return """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>vSeeTrakr TV Watchlist Transfer</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0B1220; color: #F1F5F9; margin: 0; padding: 20px; }
            .card { max-width: 520px; margin: 0 auto; background: #141E33; border: 1px solid #263554; border-radius: 16px; padding: 24px; }
            h1 { margin: 0 0 8px; font-size: 22px; color: #38BDF8; }
            p { margin: 0 0 18px; color: #94A3B8; font-size: 14px; line-height: 1.5; }
            label { display: block; font-size: 13px; font-weight: 600; margin: 14px 0 6px; color: #CBD5E1; }
            input, select, textarea { width: 100%; box-sizing: border-box; padding: 12px; border-radius: 10px; border: 1px solid #334155; background: #0F172A; color: #F8FAFC; font-size: 15px; }
            button { margin-top: 20px; width: 100%; padding: 14px; border: none; border-radius: 10px; background: #0EA5E9; color: #082F49; font-weight: 700; font-size: 16px; cursor: pointer; }
            button:active { opacity: 0.9; }
          </style>
        </head>
        <body>
          $exportCard
          <div class="card">
            <h1>vSeeTrakr TV Importer</h1>
            <p>Upload Trakt JSON/CSV, IMDb CSV, Letterboxd CSV, Watch on vSeeBox JSON, or Custom JSON/CSV directly to your Android TV box.</p>
            <form method="POST" action="/upload" enctype="multipart/form-data">
              <label for="pin">4-Digit TV PIN</label>
              <input id="pin" name="pin" type="text" inputmode="numeric" maxlength="4" pattern="[0-9]{4}" required placeholder="Enter PIN shown on TV" />

              <label for="source">Import Format</label>
              <select id="source" name="source">
                <option value="auto">Auto-Detect (Trakt / IMDb / Letterboxd / vSeeBox / Custom)</option>
                <option value="trakt">Trakt JSON or CSV</option>
                <option value="imdb">IMDb CSV Export</option>
                <option value="letterboxd">Letterboxd CSV Export</option>
                <option value="vseebox">Watch on vSeeBox JSON</option>
                <option value="custom">Custom JSON or CSV</option>
              </select>

              <label for="file">Choose CSV or JSON File (max 10 MB)</label>
              <input id="file" name="file" type="file" accept=".csv,.json,text/csv,application/json,text/plain" />

              <label for="rawText">Or Paste JSON / CSV Directly</label>
              <textarea id="rawText" name="rawText" rows="5" placeholder="Optional: paste CSV or JSON rows here"></textarea>

              <button type="submit">Send to TV</button>
            </form>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun renderResultHtml(title: String, message: String, success: Boolean): String {
        val accent = if (success) "#34D399" else "#FB7185"
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>${escapeHtml(title)}</title>
              <style>
                body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0B1220; color: #F1F5F9; margin: 0; padding: 24px; }
                .card { max-width: 480px; margin: 24px auto; background: #141E33; border: 1px solid $accent; border-radius: 16px; padding: 24px; }
                h1 { color: $accent; margin: 0 0 10px; font-size: 20px; }
                p { color: #CBD5E1; font-size: 15px; line-height: 1.5; }
                a { display: inline-block; margin-top: 16px; color: #38BDF8; text-decoration: none; font-weight: 600; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>${escapeHtml(title)}</h1>
                <p>${escapeHtml(message)}</p>
                <a href="/">Upload another file</a>
              </div>
            </body>
            </html>
        """.trimIndent()
    }
}
