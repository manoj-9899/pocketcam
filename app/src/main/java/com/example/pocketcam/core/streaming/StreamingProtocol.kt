package com.example.pocketcam.core.streaming

import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wire protocol framing helpers shared between Android and the Linux companion daemon.
 *
 * Frame layout (13-byte header + payload):
 * - 4 bytes: unsigned big-endian payload length
 * - 1 byte : flags (bit 0 = keyframe, bit 1 = codec config SPS/PPS, bit 4 = JSON metadata)
 * - 8 bytes: signed big-endian presentation timestamp in microseconds
 * - N bytes: payload bytes
 */
object StreamingProtocol {
    const val DEFAULT_PORT = 8080
    const val DISCOVERY_UDP_PORT = 8081
    const val SERVICE_TYPE = "_pocketcam._tcp."
    const val DISCOVERY_MAGIC_REQUEST = "POCKETCAM_DISCOVER_V1"
    const val DISCOVERY_MAGIC_PREFIX = "POCKETCAM_HOST_V1:"

    const val FLAG_NONE: Int = 0x00
    const val FLAG_KEYFRAME: Int = 0x01
    const val FLAG_CODEC_CONFIG: Int = 0x02
    const val FLAG_METADATA: Int = 0x10

    const val MAX_FRAME_SIZE_BYTES = 16 * 1024 * 1024

    data class HostPort(val host: String, val port: Int)

    fun parseHostPort(rawAddress: String, defaultPort: Int = DEFAULT_PORT): HostPort? {
        val trimmed = rawAddress.trim()
        if (trimmed.isEmpty()) return null

        // Handle bracketed IPv6 [::1]:8080
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            val host = trimmed.substring(1, closeIdx)
            val rest = trimmed.substring(closeIdx + 1)
            val port = if (rest.startsWith(":")) {
                rest.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else if (rest.isEmpty()) {
                defaultPort
            } else {
                return null
            }
            return HostPort(host, port)
        }

        val colonCount = trimmed.count { it == ':' }
        return when (colonCount) {
            0 -> HostPort(trimmed, defaultPort)
            1 -> {
                val idx = trimmed.indexOf(':')
                val host = trimmed.substring(0, idx).trim()
                val port = trimmed.substring(idx + 1).trim().toIntOrNull()
                if (host.isEmpty() || port == null || port !in 1..65535) null else HostPort(host, port)
            }
            else -> HostPort(trimmed, defaultPort) // Unbracketed IPv6 literal
        }
    }

    fun flagsForPacket(packet: EncodedPacket): Int {
        var flags = FLAG_NONE
        if (packet.isKeyFrame) flags = flags or FLAG_KEYFRAME
        if (packet.isCodecConfig) flags = flags or FLAG_CODEC_CONFIG
        return flags
    }

    fun buildMetadataJson(
        width: Int,
        height: Int,
        fps: Int,
        deviceName: String,
        rotation: Int = 0
    ): String {
        val safeName = deviceName
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
        return """{"type":"hello","width":$width,"height":$height,"fps":$fps,"rotation":$rotation,"device":"$safeName"}"""
    }

    fun encodeFrameHeader(payloadLength: Int, flags: Int, timestampUs: Long): ByteArray {
        require(payloadLength in 0..MAX_FRAME_SIZE_BYTES) {
            "Invalid payload length: $payloadLength"
        }
        return ByteBuffer.allocate(13)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(payloadLength)
            .put(flags.toByte())
            .putLong(timestampUs)
            .array()
    }

    fun writeFrame(out: DataOutputStream, payload: ByteArray, flags: Int, timestampUs: Long) {
        out.writeInt(payload.size)
        out.writeByte(flags)
        out.writeLong(timestampUs)
        out.write(payload)
    }
}
