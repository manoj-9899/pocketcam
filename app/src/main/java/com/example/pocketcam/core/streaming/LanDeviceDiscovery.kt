package com.example.pocketcam.core.streaming

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Discovers PocketCam desktop daemons on the local network using both Android NsdManager (mDNS)
 * and a lightweight UDP broadcast probe fallback on port 8081.
 */
class LanDeviceDiscovery(private val context: Context) : DeviceDiscovery {

    companion object {
        private const val TAG = "LanDeviceDiscovery"
        private const val PROBE_INTERVAL_MS = 2500L
        private const val UDP_READ_TIMEOUT_MS = 600
    }

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var discoveryJob: Job? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredHosts = MutableStateFlow<List<DesktopHostDevice>>(emptyList())
    override val discoveredHosts: StateFlow<List<DesktopHostDevice>> = _discoveredHosts.asStateFlow()

    private val hostsById = LinkedHashMap<String, DesktopHostDevice>()

    override fun startDiscovery() {
        if (_isScanning.value) return
        _isScanning.value = true

        acquireMulticastLock()
        startNsdDiscovery()
        startUdpProbeLoop()
    }

    override fun stopDiscovery() {
        if (!_isScanning.value) return
        _isScanning.value = false

        discoveryJob?.cancel()
        discoveryJob = null

        stopNsdDiscovery()
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("PocketCamDiscovery")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.takeIf { !it.isHeld }?.acquire()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to acquire multicast lock", e)
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "NSD discovery started for $regType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("_pocketcam") == true) {
                    try {
                        manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                Log.w(TAG, "NSD resolve failed ($errorCode) for ${info.serviceName}")
                            }

                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                val hostAddr = resolved.host?.hostAddress ?: return
                                val device = DesktopHostDevice(
                                    id = "nsd:$hostAddr:${resolved.port}",
                                    hostname = resolved.serviceName ?: hostAddr,
                                    ipAddress = hostAddr,
                                    port = resolved.port.takeIf { it > 0 } ?: StreamingProtocol.DEFAULT_PORT,
                                    osInfo = "Linux (mDNS)"
                                )
                                addOrUpdateHost(device)
                            }
                        })
                    } catch (e: Exception) {
                        Log.w(TAG, "Error resolving NSD service", e)
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName ?: return
                synchronized(hostsById) {
                    val removed = hostsById.entries.removeAll { it.value.hostname == name && it.key.startsWith("nsd:") }
                    if (removed) {
                        _discoveredHosts.value = hostsById.values.toList()
                    }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD start failed: $errorCode")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }

        discoveryListener = listener
        try {
            manager.discoverServices(StreamingProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start NSD discovery", e)
        }
    }

    private fun stopNsdDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: Exception) {
        }
    }

    private fun startUdpProbeLoop() {
        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            val requestBytes = StreamingProtocol.DISCOVERY_MAGIC_REQUEST.toByteArray(Charsets.UTF_8)
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply {
                    broadcast = true
                    soTimeout = UDP_READ_TIMEOUT_MS
                }
                val broadcastAddr = InetAddress.getByName("255.255.255.255")

                while (isActive && _isScanning.value) {
                    try {
                        val packet = DatagramPacket(
                            requestBytes,
                            requestBytes.size,
                            broadcastAddr,
                            StreamingProtocol.DISCOVERY_UDP_PORT
                        )
                        socket.send(packet)

                        val recvBuf = ByteArray(1024)
                        val deadline = System.currentTimeMillis() + 1000L
                        while (System.currentTimeMillis() < deadline && isActive) {
                            val respPacket = DatagramPacket(recvBuf, recvBuf.size)
                            try {
                                socket.receive(respPacket)
                                val senderIp = respPacket.address?.hostAddress ?: continue
                                val message = String(respPacket.data, 0, respPacket.length, Charsets.UTF_8)
                                parseDiscoveryResponse(senderIp, message)?.let { addOrUpdateHost(it) }
                            } catch (_: SocketTimeoutException) {
                                break
                            }
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "UDP discovery probe skipped: ${e.message}")
                    }
                    delay(PROBE_INTERVAL_MS)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to open UDP discovery socket", e)
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun addOrUpdateHost(device: DesktopHostDevice) {
        synchronized(hostsById) {
            hostsById[device.id] = device
            _discoveredHosts.value = hostsById.values.toList()
        }
    }

    internal fun parseDiscoveryResponse(senderIp: String, rawMessage: String): DesktopHostDevice? {
        if (!rawMessage.startsWith(StreamingProtocol.DISCOVERY_MAGIC_PREFIX)) return null
        val jsonPart = rawMessage.removePrefix(StreamingProtocol.DISCOVERY_MAGIC_PREFIX).trim()
        return try {
            val obj = JSONObject(jsonPart)
            val hostname = obj.optString("hostname", senderIp).ifBlank { senderIp }
            val port = obj.optInt("port", StreamingProtocol.DEFAULT_PORT)
            val osInfo = obj.optString("osInfo", "Linux Desktop")
            DesktopHostDevice(
                id = "udp:$senderIp:$port",
                hostname = hostname,
                ipAddress = senderIp,
                port = port,
                osInfo = osInfo
            )
        } catch (e: Exception) {
            Log.w(TAG, "Malformed discovery payload: $jsonPart", e)
            null
        }
    }
}
