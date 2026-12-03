package com.example.pocketcam.core.streaming

import android.os.Build
import android.util.Log
import com.example.pocketcam.core.model.CameraResolution
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ConnectionPipelineStatus {
    data object StandaloneReady : ConnectionPipelineStatus
    data class Searching(val message: String) : ConnectionPipelineStatus
    data class Connected(val host: DesktopHostDevice, val protocol: TransportProtocol) : ConnectionPipelineStatus
    data class Streaming(
        val host: DesktopHostDevice,
        val protocol: TransportProtocol,
        val width: Int,
        val height: Int,
        val fps: Int,
        val bytesSent: Long = 0L,
        val latencyMs: Int = 0
    ) : ConnectionPipelineStatus
    data class Error(val message: String) : ConnectionPipelineStatus
    data class MilestoneNotice(val message: String) : ConnectionPipelineStatus
}

/**
 * Coordinates device discovery, hardware H.264 MediaCodec encoding, and TCP/USB streaming transport.
 */
class ConnectionManager(
    private var frameSource: CameraFrameSource? = null,
    private val discovery: DeviceDiscovery? = null,
    private val encoderFactory: () -> VideoEncoder = { HardwareVideoEncoder() },
    private val transportFactory: (TransportProtocol) -> StreamingTransport = { TcpStreamingTransport(it) }
) {

    companion object {
        private const val TAG = "ConnectionManager"
        const val USB_LOOPBACK_TARGET = "127.0.0.1:8080"

        fun bitrateForResolution(resolution: CameraResolution): Int {
            val pixels = resolution.width.toLong() * resolution.height.toLong()
            return when {
                pixels >= 3840L * 2160L -> 10_000_000
                pixels >= 1920L * 1080L -> 4_500_000
                pixels >= 1280L * 720L -> 2_500_000
                else -> 1_500_000
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow<ConnectionPipelineStatus>(
        ConnectionPipelineStatus.StandaloneReady
    )
    val status: StateFlow<ConnectionPipelineStatus> = _status.asStateFlow()

    private val _selectedProtocol = MutableStateFlow(TransportProtocol.WIFI_WEBRTC)
    val selectedProtocol: StateFlow<TransportProtocol> = _selectedProtocol.asStateFlow()

    private val _activeHost = MutableStateFlow<DesktopHostDevice?>(null)
    val activeHost: StateFlow<DesktopHostDevice?> = _activeHost.asStateFlow()

    val isScanning: StateFlow<Boolean>
        get() = discovery?.isScanning ?: MutableStateFlow(false)

    val discoveredHosts: StateFlow<List<DesktopHostDevice>>
        get() = discovery?.discoveredHosts ?: MutableStateFlow(emptyList())

    private var activeTransport: StreamingTransport? = null
    private var activeEncoder: VideoEncoder? = null
    private var streamingJob: Job? = null
    private var connectJob: Job? = null
    private var reconfigJob: Job? = null

    fun attachFrameSource(source: CameraFrameSource) {
        this.frameSource = source
    }

    fun selectProtocol(protocol: TransportProtocol) {
        _selectedProtocol.value = protocol
    }

    fun startDiscovery() {
        discovery?.startDiscovery()
    }

    fun stopDiscovery() {
        discovery?.stopDiscovery()
    }

    fun connectAndStream(targetAddress: String, protocol: TransportProtocol = _selectedProtocol.value) {
        val source = frameSource ?: run {
            _status.value = ConnectionPipelineStatus.Error("Camera frame source is not attached.")
            return
        }

        val parsed = StreamingProtocol.parseHostPort(targetAddress) ?: run {
            _status.value = ConnectionPipelineStatus.Error("Invalid host address '$targetAddress'. Expected IP or IP:port.")
            return
        }

        connectJob?.cancel()
        connectJob = scope.launch {
            stopStreamingInternal(resetStatus = false)
            _selectedProtocol.value = protocol
            val normalizedTarget = "${parsed.host}:${parsed.port}"
            _status.value = ConnectionPipelineStatus.Searching("Connecting to $normalizedTarget...")

            val transport = transportFactory(protocol)
            activeTransport = transport

            val connected = transport.connect(normalizedTarget)
            if (!connected) {
                val errMsg = (transport.state.value as? TransportState.Error)?.message
                    ?: "Failed to connect to $normalizedTarget"
                activeTransport = null
                _activeHost.value = null
                _status.value = ConnectionPipelineStatus.Error(errMsg)
                return@launch
            }

            val host = DesktopHostDevice(
                id = normalizedTarget,
                hostname = parsed.host,
                ipAddress = parsed.host,
                port = parsed.port,
                supportedTransports = listOf(protocol)
            )
            _activeHost.value = host
            _status.value = ConnectionPipelineStatus.Connected(host, protocol)

            startEncoderPipeline(source, transport, host, protocol, source.currentResolution, source.targetFps)
        }
    }

    fun reconfigureStream(resolution: CameraResolution, fps: Int) {
        val source = frameSource ?: return
        val transport = activeTransport ?: return
        val host = _activeHost.value ?: return
        val protocol = _selectedProtocol.value

        val prevReconfig = reconfigJob
        reconfigJob = scope.launch {
            prevReconfig?.cancel()
            prevReconfig?.join()
            streamingJob?.cancel()
            streamingJob?.join()
            activeEncoder?.stop()
            activeEncoder?.release()
            activeEncoder = null
            startEncoderPipeline(source, transport, host, protocol, resolution, fps)
        }
    }

    private suspend fun startEncoderPipeline(
        source: CameraFrameSource,
        transport: StreamingTransport,
        host: DesktopHostDevice,
        protocol: TransportProtocol,
        resolution: CameraResolution,
        fps: Int
    ) {
        val safeFps = fps.coerceIn(15, 60)
        val encoder = encoderFactory()
        val config = VideoEncoderConfig(
            width = resolution.width,
            height = resolution.height,
            bitrateBps = bitrateForResolution(resolution),
            frameRate = safeFps,
            iFrameIntervalSec = 1
        )

        if (!encoder.configure(config)) {
            encoder.release()
            transport.disconnect()
            activeTransport = null
            _activeHost.value = null
            _status.value = ConnectionPipelineStatus.Error(
                "Hardware H.264 encoder failed to initialize for ${resolution.width}x${resolution.height}."
            )
            return
        }

        val inputSurface = encoder.getInputSurface()
        if (inputSurface == null) {
            encoder.release()
            transport.disconnect()
            activeTransport = null
            _activeHost.value = null
            _status.value = ConnectionPipelineStatus.Error("Encoder did not provide an input surface.")
            return
        }

        activeEncoder = encoder

        // Send stream metadata header before video packets
        val deviceName = Build.MODEL ?: "Android"
        val metadataSent = (transport as? TcpStreamingTransport)?.sendMetadata(
            width = resolution.width,
            height = resolution.height,
            fps = safeFps,
            deviceName = deviceName,
            rotation = source.rotationDegrees
        ) ?: true

        if (!metadataSent) {
            encoder.release()
            activeEncoder = null
            transport.disconnect()
            activeTransport = null
            _activeHost.value = null
            _status.value = ConnectionPipelineStatus.Error("Failed to send stream handshake to ${host.ipAddress}:${host.port}.")
            return
        }

        source.attachEncoderSurface(inputSurface)

        _status.value = ConnectionPipelineStatus.Streaming(
            host = host,
            protocol = protocol,
            width = resolution.width,
            height = resolution.height,
            fps = safeFps,
            bytesSent = 0L,
            latencyMs = 0
        )

        streamingJob = scope.launch {
            var lastUiUpdateMs = 0L
            try {
                encoder.start().collect { packet ->
                    val sent = transport.sendPacket(packet)
                    if (!sent) {
                        val reason = (transport.state.value as? TransportState.Error)?.message
                            ?: "Stream connection lost"
                        _status.value = ConnectionPipelineStatus.Error(reason)
                        stopStreamingInternal(resetStatus = false)
                        return@collect
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdateMs >= 250L || packet.isKeyFrame) {
                        lastUiUpdateMs = now
                        val tState = transport.state.value as? TransportState.Connected
                        _status.value = ConnectionPipelineStatus.Streaming(
                            host = host,
                            protocol = protocol,
                            width = resolution.width,
                            height = resolution.height,
                            fps = safeFps,
                            bytesSent = tState?.bytesSent ?: 0L,
                            latencyMs = tState?.latencyMs ?: 0
                        )
                    }
                }
            } catch (_: CancellationException) {
                // Normal cancellation during disconnect or reconfigure
            } catch (e: Exception) {
                Log.e(TAG, "Streaming pipeline error", e)
                _status.value = ConnectionPipelineStatus.Error(e.message ?: "Streaming error")
                stopStreamingInternal(resetStatus = false)
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        scope.launch {
            stopStreamingInternal(resetStatus = true)
        }
    }

    private suspend fun stopStreamingInternal(resetStatus: Boolean) {
        streamingJob?.cancel()
        streamingJob = null

        try {
            frameSource?.detachEncoderSurface()
        } catch (e: Exception) {
            Log.w(TAG, "Error detaching encoder surface", e)
        }

        activeEncoder?.stop()
        activeEncoder?.release()
        activeEncoder = null

        activeTransport?.disconnect()
        activeTransport = null
        _activeHost.value = null

        if (resetStatus) {
            _status.value = ConnectionPipelineStatus.StandaloneReady
        }
    }

    fun release() {
        stopDiscovery()
        disconnect()
    }
}
