package com.example

import android.app.Application
import android.media.MediaCodec
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.streaming.CameraFrameSource
import com.example.pocketcam.core.streaming.ConnectionManager
import com.example.pocketcam.core.streaming.ConnectionPipelineStatus
import com.example.pocketcam.core.streaming.EncodedPacket
import com.example.pocketcam.core.streaming.LanDeviceDiscovery
import com.example.pocketcam.core.streaming.StreamingProtocol
import com.example.pocketcam.core.streaming.StreamingTransport
import com.example.pocketcam.core.streaming.TransportProtocol
import com.example.pocketcam.core.streaming.TransportState
import com.example.pocketcam.core.streaming.VideoEncoder
import com.example.pocketcam.core.streaming.VideoEncoderConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StreamingPipelineTest {

    @Test
    fun parseHostPort_handlesValidAndInvalidInputs() {
        assertEquals(
            StreamingProtocol.HostPort("192.168.1.50", 8080),
            StreamingProtocol.parseHostPort("192.168.1.50")
        )
        assertEquals(
            StreamingProtocol.HostPort("192.168.1.50", 9000),
            StreamingProtocol.parseHostPort("192.168.1.50:9000")
        )
        assertEquals(
            StreamingProtocol.HostPort("::1", 8080),
            StreamingProtocol.parseHostPort("[::1]:8080")
        )
        assertNull(StreamingProtocol.parseHostPort(""))
        assertNull(StreamingProtocol.parseHostPort("192.168.1.50:99999"))
        assertNull(StreamingProtocol.parseHostPort("192.168.1.50:abc"))
    }

    @Test
    fun encodeFrameHeader_encodesLengthFlagsAndTimestampBigEndian() {
        val packet = EncodedPacket(
            data = byteArrayOf(0, 0, 0, 1, 0x65),
            isKeyFrame = true,
            timestampUs = 123456789L,
            flags = MediaCodec.BUFFER_FLAG_KEY_FRAME,
            isCodecConfig = false
        )
        val flags = StreamingProtocol.flagsForPacket(packet)
        assertEquals(StreamingProtocol.FLAG_KEYFRAME, flags)

        val header = StreamingProtocol.encodeFrameHeader(packet.data.size, flags, packet.timestampUs)
        assertEquals(13, header.size)

        val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        assertEquals(5, buf.int)
        assertEquals(StreamingProtocol.FLAG_KEYFRAME.toByte(), buf.get())
        assertEquals(123456789L, buf.long)
    }

    @Test
    fun lanDiscovery_parsesValidDiscoveryPayload() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val discovery = LanDeviceDiscovery(app)

        val parsed = discovery.parseDiscoveryResponse(
            "192.168.1.42",
            """POCKETCAM_HOST_V1:{"hostname":"ubuntu-laptop","port":8080,"osInfo":"Linux (x86_64)"}"""
        )
        assertNotNull(parsed)
        assertEquals("ubuntu-laptop", parsed?.hostname)
        assertEquals("192.168.1.42", parsed?.ipAddress)
        assertEquals(8080, parsed?.port)
    }

    @Test
    fun connectionManager_streamsPacketsFromEncoderToTransport() = runBlocking {
        val fakeFrameSource = object : CameraFrameSource {
            override val currentResolution = CameraResolution(1280, 720)
            override val targetFps = 30
            var attached = false

            override fun getPreviewSurface(): Surface? = null
            override fun attachEncoderSurface(surface: Surface) {
                attached = true
            }
            override fun detachEncoderSurface() {
                attached = false
            }
        }

        val sentPackets = mutableListOf<EncodedPacket>()
        val fakeTransport = object : StreamingTransport {
            override val protocol = TransportProtocol.USB_ADB
            private val _state = MutableStateFlow<TransportState>(TransportState.Disconnected)
            override val state: StateFlow<TransportState> = _state

            override suspend fun connect(targetAddress: String): Boolean {
                _state.value = TransportState.Connected(targetAddress, protocol, latencyMs = 1, bytesSent = 0)
                return true
            }

            override suspend fun sendPacket(packet: EncodedPacket): Boolean {
                sentPackets.add(packet)
                _state.value = TransportState.Connected("127.0.0.1:8080", protocol, latencyMs = 1, bytesSent = 100L)
                return true
            }

            override suspend fun disconnect() {
                _state.value = TransportState.Disconnected
            }
        }

        val fakeSurfaceTexture = android.graphics.SurfaceTexture(0)
        val fakeSurface = Surface(fakeSurfaceTexture)
        val fakeEncoder = object : VideoEncoder {
            override var isRunning = false
            override fun configure(config: VideoEncoderConfig): Boolean = true
            override fun getInputSurface(): Surface = fakeSurface
            override fun start(): Flow<EncodedPacket> {
                isRunning = true
                return flowOf(
                    EncodedPacket(byteArrayOf(1, 2, 3), isKeyFrame = false, timestampUs = 0L, flags = 0, isCodecConfig = true),
                    EncodedPacket(byteArrayOf(4, 5, 6), isKeyFrame = true, timestampUs = 33333L, flags = 1, isCodecConfig = false)
                )
            }
            override fun stop() {
                isRunning = false
            }
            override fun release() {
                isRunning = false
            }
        }

        val manager = ConnectionManager(
            frameSource = fakeFrameSource,
            encoderFactory = { fakeEncoder },
            transportFactory = { fakeTransport }
        )

        manager.connectAndStream("127.0.0.1:8080", TransportProtocol.USB_ADB)
        delay(200)

        assertTrue(fakeFrameSource.attached)
        assertEquals(2, sentPackets.size)
        assertTrue(manager.status.value is ConnectionPipelineStatus.Streaming)

        manager.disconnect()
        delay(100)
        assertEquals(ConnectionPipelineStatus.StandaloneReady, manager.status.value)

        fakeSurface.release()
        fakeSurfaceTexture.release()
    }
}
