package com.example.pocketcam.core.streaming

import kotlinx.coroutines.flow.StateFlow

enum class TransportProtocol(val label: String, val description: String) {
    WIFI_WEBRTC("Wi-Fi (WebRTC)", "Low-latency wireless streaming across the local LAN"),
    USB_ADB("USB (ADB Tunnel)", "Direct zero-lag wired connection via adb port forwarding"),
    USB_TETHER("USB (RNDIS Tether)", "Direct wired Ethernet over USB connection")
}

sealed interface TransportState {
    data object Disconnected : TransportState
    data class Connecting(val target: String) : TransportState
    data class Connected(
        val target: String,
        val protocol: TransportProtocol,
        val latencyMs: Int = 0,
        val bytesSent: Long = 0L
    ) : TransportState
    data class Error(val message: String) : TransportState
}

/**
 * Abstraction for network and hardware transport layers (WebRTC, TCP/ADB, USB Tether).
 */
interface StreamingTransport {
    val protocol: TransportProtocol
    val state: StateFlow<TransportState>

    suspend fun connect(targetAddress: String): Boolean
    suspend fun sendPacket(packet: EncodedPacket): Boolean
    suspend fun disconnect()
}
