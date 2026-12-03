package com.example.pocketcam.feature.connection

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketcam.core.streaming.ConnectionManager
import com.example.pocketcam.core.streaming.ConnectionPipelineStatus
import com.example.pocketcam.core.streaming.DesktopHostDevice
import com.example.pocketcam.core.streaming.LanDeviceDiscovery
import com.example.pocketcam.core.streaming.PocketCamStreamService
import com.example.pocketcam.core.streaming.TransportProtocol
import com.example.pocketcam.feature.camera.CameraViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ConnectionViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val discovery = LanDeviceDiscovery(appContext)
    val connectionManager = ConnectionManager(discovery = discovery)

    val status: StateFlow<ConnectionPipelineStatus> = connectionManager.status
    val selectedProtocol: StateFlow<TransportProtocol> = connectionManager.selectedProtocol
    val discoveredHosts: StateFlow<List<DesktopHostDevice>> = connectionManager.discoveredHosts
    val isScanning: StateFlow<Boolean> = connectionManager.isScanning
    val activeHost: StateFlow<DesktopHostDevice?> = connectionManager.activeHost

    init {
        viewModelScope.launch {
            connectionManager.status.collect { current ->
                when (current) {
                    is ConnectionPipelineStatus.Streaming -> {
                        PocketCamStreamService.start(
                            appContext,
                            "${current.host.hostname}:${current.host.port}"
                        )
                    }
                    is ConnectionPipelineStatus.StandaloneReady,
                    is ConnectionPipelineStatus.Error -> {
                        PocketCamStreamService.stop(appContext)
                    }
                    else -> Unit
                }
            }
        }
    }

    fun bindCameraViewModel(cameraViewModel: CameraViewModel) {
        connectionManager.attachFrameSource(cameraViewModel.frameSource)
        cameraViewModel.setStreamConfigChangeListener { resolution, fps ->
            connectionManager.reconfigureStream(resolution, fps)
        }
    }

    fun selectProtocol(protocol: TransportProtocol) {
        connectionManager.selectProtocol(protocol)
    }

    fun startDiscovery() {
        connectionManager.startDiscovery()
    }

    fun stopDiscovery() {
        connectionManager.stopDiscovery()
    }

    fun connectWifi(targetAddress: String) {
        connectionManager.connectAndStream(targetAddress, TransportProtocol.WIFI_WEBRTC)
    }

    fun connectHost(host: DesktopHostDevice) {
        val target = "${host.ipAddress}:${host.port}"
        connectionManager.connectAndStream(target, TransportProtocol.WIFI_WEBRTC)
    }

    fun connectUsb() {
        connectionManager.connectAndStream(
            ConnectionManager.USB_LOOPBACK_TARGET,
            TransportProtocol.USB_ADB
        )
    }

    fun disconnect() {
        connectionManager.disconnect()
    }

    override fun onCleared() {
        super.onCleared()
        PocketCamStreamService.stop(appContext)
        connectionManager.release()
    }
}
