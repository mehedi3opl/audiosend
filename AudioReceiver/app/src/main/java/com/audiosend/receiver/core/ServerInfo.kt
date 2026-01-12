package com.audiosend.receiver.core

data class ServerInfo(
    val serverName: String,
    val serverIp: String,
    val audioPort: Int,
    val sampleRate: Int = AudioFormat.SAMPLE_RATE,
    val channels: Int = AudioFormat.CHANNELS,
    val opusBitrate: Int = 128000
) {
    val displayName: String
        get() = "$serverName ($serverIp)"
}

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data object Discovering : ConnectionState()
    data class Connecting(val server: ServerInfo) : ConnectionState()
    data class Connected(val server: ServerInfo) : ConnectionState()
    data class Playing(val server: ServerInfo) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}
