package com.example.pocketcam.core.streaming

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class QrConnectionEndpoint(
    val host: String,
    val port: Int = StreamingProtocol.DEFAULT_PORT,
    val name: String = ""
) {
    val hostAndPort: String get() = "$host:$port"
}

object PocketCamQrPayload {

    fun parse(rawPayload: String): Result<QrConnectionEndpoint> {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty QR payload"))
        }

        if (trimmed.startsWith("pocketcam://", ignoreCase = true)) {
            return parseSchemeUri(trimmed)
        }

        // Also accept plain host:port QR payloads if valid
        val parsed = StreamingProtocol.parseHostPort(trimmed)
            ?: return Result.failure(
                IllegalArgumentException("Unrecognized QR code. Scan the QR shown in PocketCam Studio.")
            )
        return Result.success(
            QrConnectionEndpoint(
                host = parsed.host,
                port = parsed.port
            )
        )
    }

    private fun parseSchemeUri(rawUri: String): Result<QrConnectionEndpoint> {
        val uri = try {
            URI(rawUri)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Malformed PocketCam QR URI: ${e.message}"))
        }

        val action = (uri.host ?: "").lowercase()
        if (action.isNotEmpty() && action != "connect") {
            return Result.failure(IllegalArgumentException("Unsupported PocketCam QR action: $action"))
        }

        val params = parseQueryParams(uri.rawQuery.orEmpty())
        val host = params["host"]?.trim().orEmpty()
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("PocketCam QR is missing laptop IP host."))
        }

        val portText = params["port"]?.trim()
        val port = if (portText.isNullOrEmpty()) {
            StreamingProtocol.DEFAULT_PORT
        } else {
            portText.toIntOrNull()?.takeIf { it in 1..65535 }
                ?: return Result.failure(IllegalArgumentException("Invalid port in QR: $portText"))
        }

        val name = params["name"]?.trim().orEmpty()
        return Result.success(QrConnectionEndpoint(host = host, port = port, name = name))
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val keyRaw = if (idx >= 0) pair.substring(0, idx) else pair
            val valRaw = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = URLDecoder.decode(keyRaw, StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(valRaw, StandardCharsets.UTF_8.name())
            result[key] = value
        }
        return result
    }
}
