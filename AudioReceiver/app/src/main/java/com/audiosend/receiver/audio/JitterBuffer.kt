package com.audiosend.receiver.audio

import android.util.Log
import com.audiosend.receiver.core.AudioPacket
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class JitterBuffer(
    private val targetDelayMs: Int = 150,
    private val maxPackets: Int = 100
) {
    private val buffer = PriorityBlockingQueue<AudioPacket>(
        maxPackets
    ) { a, b -> a.sequenceNumber.compareTo(b.sequenceNumber) }

    private val playbackStarted = AtomicBoolean(false)
    private val expectedSequence = AtomicLong(-1)
    private val packetsDropped = AtomicLong(0)

    private val minBufferSize: Int
        get() = targetDelayMs / 20 // 20ms per frame

    val size: Int
        get() = buffer.size

    val isBuffering: Boolean
        get() = !playbackStarted.get() && buffer.size < minBufferSize

    val bufferLevelMs: Int
        get() = buffer.size * 20

    fun addPacket(packet: AudioPacket) {
        if (!packet.isValid) {
            Log.w(TAG, "Invalid packet received")
            return
        }

        // Drop if buffer is full
        if (buffer.size >= maxPackets) {
            buffer.poll() // Remove oldest
            packetsDropped.incrementAndGet()
        }

        buffer.offer(packet)
    }

    fun getNextFrame(): ByteArray? {
        // Wait for initial buffer fill
        if (!playbackStarted.get()) {
            if (buffer.size >= minBufferSize) {
                playbackStarted.set(true)
                Log.d(TAG, "Playback started, buffer level: ${buffer.size} packets")
            } else {
                return null
            }
        }

        val packet = buffer.poll() ?: return null

        // Track sequence for debugging
        val expected = expectedSequence.get()
        if (expected >= 0 && packet.sequenceNumber.toLong() != expected) {
            val diff = packet.sequenceNumber.toLong() - expected
            if (diff > 1) {
                Log.w(TAG, "Packet gap: expected $expected, got ${packet.sequenceNumber}")
            }
        }
        expectedSequence.set(packet.sequenceNumber.toLong() + 1)

        return packet.opusData
    }

    fun clear() {
        buffer.clear()
        playbackStarted.set(false)
        expectedSequence.set(-1)
    }

    fun getStats(): BufferStats {
        return BufferStats(
            size = buffer.size,
            targetSize = minBufferSize,
            bufferLevelMs = bufferLevelMs,
            packetsDropped = packetsDropped.get(),
            isPlaying = playbackStarted.get()
        )
    }

    data class BufferStats(
        val size: Int,
        val targetSize: Int,
        val bufferLevelMs: Int,
        val packetsDropped: Long,
        val isPlaying: Boolean
    )

    companion object {
        private const val TAG = "JitterBuffer"
    }
}
