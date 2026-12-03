package com.example.pocketcam.core.streaming

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Low-latency TCP transport supporting both Wi-Fi LAN and USB ADB reverse tunnels (`127.0.0.1:8080`).
 */
class TcpStreamingTransport(
    override val protocol: TransportProtocol
) : StreamingTransport {

    companion object {
        private const val TAG = "TcpStreamingTransport"
        private const val CONNECT_TIMEOUT_MS = 5000
        private const val WRITE_BUFFER_BYTES = 8 * 1024
        private const val SOCKET_SEND_BUFFER_BYTES = 32 * 1024
    }

    private val _state = MutableStateFlow<TransportState>(TransportState.Disconnected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val writeMutex = Mutex()
    private var socket: Socket? = null
    private var outputStream: DataOutputStream? = null
    private var currentTarget: String = ""
    private var totalBytesSent: Long = 0L

    override suspend fun connect(targetAddress: String): Boolean = withContext(Dispatchers.IO) {
        val parsed = StreamingProtocol.parseHostPort(targetAddress)
        if (parsed == null) {
            _state.value = TransportState.Error("Invalid host address: '$targetAddress'")
            return@withContext false
        }

        disconnectInternal()
        currentTarget = "${parsed.host}:${parsed.port}"
        totalBytesSent = 0L
        _state.value = TransportState.Connecting(currentTarget)

        try {
            val sock = Socket().apply {
                tcpNoDelay = true
                keepAlive = true
                sendBufferSize = SOCKET_SEND_BUFFER_BYTES
                connect(InetSocketAddress(parsed.host, parsed.port), CONNECT_TIMEOUT_MS)
            }
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), WRITE_BUFFER_BYTES))
            socket = sock
            outputStream = out
            _state.value = TransportState.Connected(
                target = currentTarget,
                protocol = protocol,
                latencyMs = 0,
                bytesSent = 0L
            )
            true
        } catch (e: IOException) {
            Log.e(TAG, "Failed to connect to $currentTarget", e)
            disconnectInternal()
            _state.value = TransportState.Error(
                e.message ?: "Could not connect to $currentTarget"
            )
            false
        }
    }

    suspend fun sendMetadata(
        width: Int,
        height: Int,
        fps: Int,
        deviceName: String,
        rotation: Int = 0
    ): Boolean {
        val payload = StreamingProtocol
            .buildMetadataJson(width, height, fps, deviceName, rotation)
            .toByteArray(Charsets.UTF_8)
        return sendRawFrame(payload, StreamingProtocol.FLAG_METADATA, 0L)
    }

    override suspend fun sendPacket(packet: EncodedPacket): Boolean {
        val flags = StreamingProtocol.flagsForPacket(packet)
        return sendRawFrame(packet.data, flags, packet.timestampUs)
    }

    private suspend fun sendRawFrame(
        payload: ByteArray,
        flags: Int,
        timestampUs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val out = outputStream ?: return@withContext false
            val startNs = System.nanoTime()
            try {
                StreamingProtocol.writeFrame(out, payload, flags, timestampUs)
                // Flush immediately on keyframes, codec config, and metadata, or small frames to minimize latency
                out.flush()
                totalBytesSent += (13 + payload.size)
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(0)
                if (_state.value is TransportState.Connected) {
                    _state.value = TransportState.Connected(
                        target = currentTarget,
                        protocol = protocol,
                        latencyMs = elapsedMs,
                        bytesSent = totalBytesSent
                    )
                }
                true
            } catch (e: IOException) {
                Log.e(TAG, "Stream write error to $currentTarget", e)
                disconnectInternal()
                _state.value = TransportState.Error(e.message ?: "Connection lost")
                false
            }
        }
    }

    override suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                disconnectInternal()
                _state.value = TransportState.Disconnected
            }
        }
    }

    private fun disconnectInternal() {
        try {
            outputStream?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        outputStream = null
        socket = null
    }
}
