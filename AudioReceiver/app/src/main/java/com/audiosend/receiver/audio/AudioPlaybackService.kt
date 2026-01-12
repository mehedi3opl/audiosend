package com.audiosend.receiver.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.audiosend.receiver.core.AudioFormat as AppAudioFormat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AudioPlaybackService(
    private val jitterBuffer: JitterBuffer,
    private val opusDecoder: OpusDecoderService
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var audioTrack: AudioTrack? = null
    private var playbackJob: Job? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume

    fun initialize(): Boolean {
        return try {
            val minBufferSize = AudioTrack.getMinBufferSize(
                AppAudioFormat.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            val bufferSize = maxOf(minBufferSize, AppAudioFormat.FRAME_BYTES * 4)

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(AppAudioFormat.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()

            Log.d(TAG, "AudioTrack initialized, buffer size: $bufferSize bytes")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize AudioTrack", e)
            false
        }
    }

    fun start() {
        if (_isPlaying.value) return

        if (audioTrack == null && !initialize()) {
            Log.e(TAG, "Cannot start - AudioTrack not initialized")
            return
        }

        _isPlaying.value = true
        audioTrack?.play()

        playbackJob = scope.launch {
            playbackLoop()
        }

        Log.d(TAG, "Playback started")
    }

    private suspend fun playbackLoop() = coroutineScope {
        val silence = ShortArray(AppAudioFormat.FRAME_SAMPLES_TOTAL)
        var consecutiveSilence = 0

        while (isActive && _isPlaying.value) {
            val opusFrame = jitterBuffer.getNextFrame()

            val pcmSamples = if (opusFrame != null) {
                consecutiveSilence = 0
                opusDecoder.decode(opusFrame)
            } else {
                consecutiveSilence++
                if (consecutiveSilence > 10) {
                    // Too much silence, might have lost connection
                    delay(10)
                }
                // Use PLC or silence
                if (jitterBuffer.isBuffering) {
                    silence // Still buffering
                } else {
                    opusDecoder.decodePLC()
                }
            }

            audioTrack?.write(pcmSamples, 0, pcmSamples.size)
        }
    }

    fun stop() {
        _isPlaying.value = false
        playbackJob?.cancel()

        audioTrack?.apply {
            pause()
            flush()
        }

        jitterBuffer.clear()
        opusDecoder.reset()

        Log.d(TAG, "Playback stopped")
    }

    fun setVolume(vol: Float) {
        val clampedVol = vol.coerceIn(0f, 1f)
        _volume.value = clampedVol
        audioTrack?.setVolume(clampedVol)
    }

    fun release() {
        stop()
        audioTrack?.release()
        audioTrack = null
        scope.cancel()
    }

    companion object {
        private const val TAG = "AudioPlaybackService"
    }
}
