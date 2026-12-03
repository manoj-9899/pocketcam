package com.example.pocketcam.core.streaming

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ConnectionPipelineStatus {
    data object StandaloneReady : ConnectionPipelineStatus
    data class Searching(val message: String) : ConnectionPipelineStatus
    data class Connected(val host: DesktopHostDevice, val protocol: TransportProtocol) : ConnectionPipelineStatus
    data class MilestoneNotice(val message: String) : ConnectionPipelineStatus
}

/**
 * High-level coordinator managing discovery, active transport, and video streaming pipeline.
 * In Milestone 1, this operates in truthful Standalone mode, explicitly distinguishing
 * implemented camera engine functionality from the upcoming Milestone 2 companion network layer.
 */
class ConnectionManager {

    private val _status = MutableStateFlow<ConnectionPipelineStatus>(
        ConnectionPipelineStatus.StandaloneReady
    )
    val status: StateFlow<ConnectionPipelineStatus> = _status.asStateFlow()

    private val _selectedProtocol = MutableStateFlow(TransportProtocol.WIFI_WEBRTC)
    val selectedProtocol: StateFlow<TransportProtocol> = _selectedProtocol.asStateFlow()

    private val _activeHost = MutableStateFlow<DesktopHostDevice?>(null)
    val activeHost: StateFlow<DesktopHostDevice?> = _activeHost.asStateFlow()

    fun selectProtocol(protocol: TransportProtocol) {
        _selectedProtocol.value = protocol
    }

    /**
     * Diagnostic explanation of Milestone 1 vs Milestone 2 status.
     */
    fun getMilestoneStatusInfo(): String {
        return "Camera capture engine is fully active. Companion desktop streaming (WebRTC/USB V4L2 daemon) is scheduled for Milestone 2."
    }
}
