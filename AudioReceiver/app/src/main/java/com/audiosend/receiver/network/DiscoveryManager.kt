package com.audiosend.receiver.network

import android.util.Log
import com.audiosend.receiver.core.AudioFormat
import com.audiosend.receiver.core.ServerInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

class DiscoveryManager {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var discoveryJob: Job? = null
    private var socket: DatagramSocket? = null

    private val _discoveredServers = MutableStateFlow<List<ServerInfo>>(emptyList())
    val discoveredServers: StateFlow<List<ServerInfo>> = _discoveredServers

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering

    fun startDiscovery() {
        if (_isDiscovering.value) return

        discoveryJob = scope.launch {
            _isDiscovering.value = true
            _discoveredServers.value = emptyList()

            try {
                socket = DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 2000
                }

                repeat(3) { // Send 3 discovery requests
                    sendDiscoveryRequest()
                    delay(1000)
                    receiveResponses()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Discovery error", e)
            } finally {
                socket?.close()
                socket = null
                _isDiscovering.value = false
            }
        }
    }

    private fun sendDiscoveryRequest() {
        try {
            val request = JSONObject().apply {
                put("type", "discovery_request")
                put("client", "AudioReceiver-Android")
            }.toString()

            val data = request.toByteArray()
            val broadcastAddress = InetAddress.getByName("255.255.255.255")
            val packet = DatagramPacket(
                data,
                data.size,
                broadcastAddress,
                AudioFormat.DISCOVERY_PORT
            )

            socket?.send(packet)
            Log.d(TAG, "Sent discovery request")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send discovery request", e)
        }
    }

    private fun receiveResponses() {
        val buffer = ByteArray(1024)
        val packet = DatagramPacket(buffer, buffer.size)

        try {
            while (true) {
                socket?.receive(packet)
                val response = String(packet.data, 0, packet.length)
                parseDiscoveryResponse(response)
            }
        } catch (e: SocketTimeoutException) {
            // Expected after timeout
        } catch (e: Exception) {
            Log.e(TAG, "Error receiving response", e)
        }
    }

    private fun parseDiscoveryResponse(response: String) {
        try {
            val json = JSONObject(response)
            if (json.optString("type") != "discovery_response") return

            val serverInfo = ServerInfo(
                serverName = json.getString("server_name"),
                serverIp = json.getString("server_ip"),
                audioPort = json.getInt("audio_port"),
                sampleRate = json.optInt("sample_rate", AudioFormat.SAMPLE_RATE),
                channels = json.optInt("channels", AudioFormat.CHANNELS),
                opusBitrate = json.optInt("opus_bitrate", 128000)
            )

            val currentList = _discoveredServers.value.toMutableList()
            if (currentList.none { it.serverIp == serverInfo.serverIp }) {
                currentList.add(serverInfo)
                _discoveredServers.value = currentList
                Log.d(TAG, "Discovered server: ${serverInfo.displayName}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse discovery response", e)
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        socket?.close()
        _isDiscovering.value = false
    }

    fun destroy() {
        stopDiscovery()
        scope.cancel()
    }

    companion object {
        private const val TAG = "DiscoveryManager"
    }
}
