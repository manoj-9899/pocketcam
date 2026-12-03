package com.example.pocketcam.core.streaming

import kotlinx.coroutines.flow.StateFlow

data class DesktopHostDevice(
    val id: String,
    val hostname: String,
    val ipAddress: String,
    val port: Int = 8080,
    val osInfo: String = "Ubuntu Linux",
    val supportedTransports: List<TransportProtocol> = listOf(TransportProtocol.WIFI_WEBRTC, TransportProtocol.USB_ADB)
)

/**
 * Abstraction for local discovery of Linux companion desktop daemons (mDNS / Zeroconf / USB probe).
 */
interface DeviceDiscovery {
    val isScanning: StateFlow<Boolean>
    val discoveredHosts: StateFlow<List<DesktopHostDevice>>

    fun startDiscovery()
    fun stopDiscovery()
}
