package com.audiosend.receiver.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class AudioPacket(
    val magic: UInt,
    val sequenceNumber: UInt,
    val timestamp: Long,
    val opusData: ByteArray
) {
    val isValid: Boolean
        get() = magic == AudioFormat.PACKET_MAGIC

    companion object {
        const val HEADER_SIZE = 18 // 4 + 4 + 8 + 2 bytes

        fun fromBytes(data: ByteArray): AudioPacket? {
            if (data.size < HEADER_SIZE) return null

            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)

            val magic = buffer.int.toUInt()
            val sequenceNumber = buffer.int.toUInt()
            val timestamp = buffer.long
            val payloadLength = buffer.short.toInt() and 0xFFFF

            if (data.size < HEADER_SIZE + payloadLength) return null

            val opusData = ByteArray(payloadLength)
            buffer.get(opusData)

            return AudioPacket(magic, sequenceNumber, timestamp, opusData)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AudioPacket
        return sequenceNumber == other.sequenceNumber
    }

    override fun hashCode(): Int = sequenceNumber.hashCode()
}
