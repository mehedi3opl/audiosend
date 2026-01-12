package com.audiosend.receiver.core

object AudioFormat {
    const val SAMPLE_RATE = 48000
    const val CHANNELS = 2
    const val BITS_PER_SAMPLE = 16
    const val BYTES_PER_SAMPLE = BITS_PER_SAMPLE / 8

    const val FRAME_DURATION_MS = 20
    const val FRAME_SIZE = SAMPLE_RATE * FRAME_DURATION_MS / 1000 // 960 samples per channel
    const val FRAME_SAMPLES_TOTAL = FRAME_SIZE * CHANNELS // 1920 samples total
    const val FRAME_BYTES = FRAME_SAMPLES_TOTAL * BYTES_PER_SAMPLE // 3840 bytes

    const val AUDIO_PORT = 5004
    const val DISCOVERY_PORT = 5005

    const val PACKET_MAGIC = 0x41554449u // "AUDI"
}
