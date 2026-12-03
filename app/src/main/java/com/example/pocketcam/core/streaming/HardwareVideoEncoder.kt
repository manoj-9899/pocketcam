package com.example.pocketcam.core.streaming

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated H.264/AVC MediaCodec encoder accepting direct Camera2 Surface input.
 */
class HardwareVideoEncoder : VideoEncoder {

    companion object {
        private const val TAG = "HardwareVideoEncoder"
        private const val DEQUEUE_TIMEOUT_US = 5_000L
    }

    private var mediaCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private val running = AtomicBoolean(false)

    @Volatile
    private var cachedCodecConfig: ByteArray? = null

    override val isRunning: Boolean
        get() = running.get()

    override fun configure(config: VideoEncoderConfig): Boolean {
        release()
        return try {
            val codec = MediaCodec.createEncoderByType(config.mimeType)
            val baseFormat = MediaFormat.createVideoFormat(config.mimeType, config.width, config.height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, config.iFrameIntervalSec)
            }

            val lowLatencyFormat = MediaFormat.createVideoFormat(config.mimeType, config.width, config.height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, config.iFrameIntervalSec)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInteger(MediaFormat.KEY_LATENCY, 0)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                    setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                }
            }

            try {
                codec.configure(lowLatencyFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                Log.w(TAG, "Low-latency MediaFormat keys rejected, retrying baseline format", e)
                codec.reset()
                codec.configure(baseFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }

            val surface = codec.createInputSurface()
            mediaCodec = codec
            inputSurface = surface
            cachedCodecConfig = null
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to configure MediaCodec for ${config.width}x${config.height}", e)
            release()
            false
        }
    }

    override fun getInputSurface(): Surface? = inputSurface

    override fun start(): Flow<EncodedPacket> = flow {
        val codec = mediaCodec ?: return@flow
        if (!running.compareAndSet(false, true)) return@flow

        try {
            codec.start()
            val bufferInfo = MediaCodec.BufferInfo()

            while (running.get() && currentCoroutineContext().isActive) {
                val outputIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                } catch (e: IllegalStateException) {
                    break
                } catch (e: MediaCodec.CodecException) {
                    Log.e(TAG, "MediaCodec error during dequeue", e)
                    break
                }

                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        val csd0 = format.getByteBuffer("csd-0")
                        val csd1 = format.getByteBuffer("csd-1")
                        if (csd0 != null) {
                            val sps = ByteArray(csd0.remaining()).also { csd0.duplicate().get(it) }
                            val pps = if (csd1 != null) {
                                ByteArray(csd1.remaining()).also { csd1.duplicate().get(it) }
                            } else {
                                ByteArray(0)
                            }
                            val combined = sps + pps
                            if (combined.isNotEmpty()) {
                                cachedCodecConfig = combined
                                emit(
                                    EncodedPacket(
                                        data = combined,
                                        isKeyFrame = false,
                                        timestampUs = 0L,
                                        flags = MediaCodec.BUFFER_FLAG_CODEC_CONFIG,
                                        isCodecConfig = true
                                    )
                                )
                            }
                        }
                    }
                    outputIndex >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && bufferInfo.size > 0) {
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val bytes = ByteArray(bufferInfo.size)
                            outputBuffer.get(bytes)

                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                            if (isConfig) {
                                cachedCodecConfig = bytes
                            }

                            emit(
                                EncodedPacket(
                                    data = bytes,
                                    isKeyFrame = isKeyFrame,
                                    timestampUs = bufferInfo.presentationTimeUs,
                                    flags = bufferInfo.flags,
                                    isCodecConfig = isConfig
                                )
                            )
                        }
                        try {
                            codec.releaseOutputBuffer(outputIndex, false)
                        } catch (e: IllegalStateException) {
                            break
                        }
                    }
                }
            }
        } finally {
            running.set(false)
        }
    }.flowOn(Dispatchers.Default)

    fun requestKeyFrame() {
        val codec = mediaCodec ?: return
        if (!running.get()) return
        try {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            codec.setParameters(params)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request sync frame", e)
        }
    }

    override fun stop() {
        running.set(false)
        try {
            mediaCodec?.stop()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "MediaCodec stop ignored in current state", e)
        }
    }

    override fun release() {
        running.set(false)
        try {
            mediaCodec?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaCodec?.release()
        } catch (_: Exception) {
        }
        try {
            inputSurface?.release()
        } catch (_: Exception) {
        }
        mediaCodec = null
        inputSurface = null
        cachedCodecConfig = null
    }
}
