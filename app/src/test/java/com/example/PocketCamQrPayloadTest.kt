package com.example

import com.example.pocketcam.core.streaming.PocketCamQrPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PocketCamQrPayloadTest {

    @Test
    fun parsesPocketCamConnectSchemeUri() {
        val result = PocketCamQrPayload.parse(
            "pocketcam://connect?host=192.168.1.129&port=8080&name=manoj-laptop"
        )
        assertTrue(result.isSuccess)
        val endpoint = result.getOrThrow()
        assertEquals("192.168.1.129", endpoint.host)
        assertEquals(8080, endpoint.port)
        assertEquals("manoj-laptop", endpoint.name)
        assertEquals("192.168.1.129:8080", endpoint.hostAndPort)
    }

    @Test
    fun parsesPlainHostPortFallbackAndDefaultPort() {
        val plain = PocketCamQrPayload.parse("10.0.0.5:9090")
        assertTrue(plain.isSuccess)
        assertEquals("10.0.0.5", plain.getOrThrow().host)
        assertEquals(9090, plain.getOrThrow().port)

        val noPort = PocketCamQrPayload.parse("pocketcam://connect?host=192.168.0.42")
        assertTrue(noPort.isSuccess)
        assertEquals(8080, noPort.getOrThrow().port)
    }

    @Test
    fun rejectsMalformedOrUnsupportedQrPayloads() {
        assertTrue(PocketCamQrPayload.parse("").isFailure)
        assertTrue(PocketCamQrPayload.parse("https://example.com").isFailure)
        assertTrue(PocketCamQrPayload.parse("pocketcam://connect?port=8080").isFailure)
        assertTrue(PocketCamQrPayload.parse("pocketcam://connect?host=1.2.3.4&port=99999").isFailure)
        assertTrue(PocketCamQrPayload.parse("pocketcam://unknown?host=1.2.3.4").isFailure)
    }
}
