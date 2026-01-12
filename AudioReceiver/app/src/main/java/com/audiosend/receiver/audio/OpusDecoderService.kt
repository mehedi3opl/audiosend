package com.audiosend.receiver.audio

import android.util.Log
import com.audiosend.receiver.core.AudioFormat

/**
 * Opus decoder service.
 *
 * Currently outputs silence as a placeholder.
 * For actual audio playback, integrate an Opus decoder library.
 *
 * Options for adding Opus support:
 * 1. Build libopus with JNI from https://github.com/aspect-apps/media-opus-android
 * 2. Use FFmpeg with Opus support
 * 3. Port Concentus (Java Opus) to Android
 */
class OpusDecoderService {

    init {
        Log.w(TAG, "Opus decoder not implemented - audio will be silent")
        Log.w(TAG, "Add an Opus library for actual audio playback")
    }

    fun decode(opusData: ByteArray): ShortArray {
        // Placeholder: return silence
        // Real implementation would decode opusData to PCM samples
        return ShortArray(AudioFormat.FRAME_SAMPLES_TOTAL)
    }

    fun decodePLC(): ShortArray {
        // Packet Loss Concealment - return silence
        return ShortArray(AudioFormat.FRAME_SAMPLES_TOTAL)
    }

    fun reset() {
        // Reset decoder state (no-op for stub)
    }

    companion object {
        private const val TAG = "OpusDecoderService"
    }
}
