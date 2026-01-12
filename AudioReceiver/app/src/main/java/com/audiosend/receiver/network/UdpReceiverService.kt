package com.audiosend.receiver.network

import android.util.Log
import com.audiosend.receiver.core.AudioFormat
import com.audiosend.receiver.core.AudioPacket
import com.audiosend.receiver.core.ServerInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketException

class UdpReceiverService {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var receiveJob: Job? = null
    private var heartbeatJob: Job? = null
    private var socket: DatagramSocket? = null
    private var serverInfo: ServerInfo? = null

    private val _packets = MutableSharedFlow<AudioPacket>(extraBufferCapacity = 100)
    val packets: SharedFlow<AudioPacket> = _packets

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    private val _stats = MutableStateFlow(ReceiverStats())
    val stats: StateFlow<ReceiverStats> = _stats

    fun connect(server: ServerInfo) {
        if (_isConnected.value) disconnect()

        serverInfo = server

        scope.launch {
            try {
                socket = DatagramSocket().apply {
                    soTimeout = 5000
                }

                // Send subscribe message
                sendSubscribe(server)

                _isConnected.value = true

                // Start receiving packets
                receiveJob = launch { receiveLoop() }

                // Start heartbeat
                heartbeatJob = launch { heartbeatLoop(server) }

                Log.d(TAG, "Connected to ${server.displayName}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect", e)
                _isConnected.value = false
            }
        }
    }

    private suspend fun sendSubscribe(server: ServerInfo) {
        val message = JSONObject().apply {
            put("type", "subscribe")
            put("client_port", socket?.localPort ?: 0)
        }.toString()

        val data = message.toByteArray()
        val packet = DatagramPacket(
            data,
            data.size,
            InetAddress.getByName(server.serverIp),
            server.audioPort
        )
        socket?.send(packet)
        Log.d(TAG, "Sent subscribe to ${server.serverIp}:${server.audioPort}")
    }

    private suspend fun receiveLoop() = coroutineScope {
        val buffer = ByteArray(4096)
        val packet = DatagramPacket(buffer, buffer.size)
        var packetsReceived = 0L
        var bytesReceived = 0L
        var lastSequence: UInt? = null
        var packetsLost = 0L

        while (isActive && _isConnected.value) {
            try {
                socket?.receive(packet)

                val audioPacket = AudioPacket.fromBytes(
                    packet.data.copyOf(packet.length)
                )

                if (audioPacket != null && audioPacket.isValid) {
                    // Track packet loss
                    lastSequence?.let { last ->
                        val expected = last + 1u
                        if (audioPacket.sequenceNumber > expected) {
                            packetsLost += (audioPacket.sequenceNumber - expected).toLong()
                        }
                    }
                    lastSequence = audioPacket.sequenceNumber

                    packetsReceived++
                    bytesReceived += packet.length

                    _packets.emit(audioPacket)

                    // Update stats every 50 packets
                    if (packetsReceived % 50 == 0L) {
                        _stats.value = ReceiverStats(
                            packetsReceived = packetsReceived,
                            bytesReceived = bytesReceived,
                            packetsLost = packetsLost,
                            lossPercentage = if (packetsReceived > 0) {
                                (packetsLost * 100.0 / (packetsReceived + packetsLost)).toFloat()
                            } else 0f
                        )
                    }
                }
            } catch (e: SocketException) {
                if (_isConnected.value) {
                    Log.e(TAG, "Socket error", e)
                }
                break
            } catch (e: Exception) {
                Log.e(TAG, "Receive error", e)
            }
        }
    }

    private suspend fun heartbeatLoop(server: ServerInfo) = coroutineScope {
        while (isActive && _isConnected.value) {
            try {
                val message = JSONObject().apply {
                    put("type", "heartbeat")
                }.toString()

                val data = message.toByteArray()
                val packet = DatagramPacket(
                    data,
                    data.size,
                    InetAddress.getByName(server.serverIp),
                    server.audioPort
                )
                socket?.send(packet)
            } catch (e: Exception) {
                Log.e(TAG, "Heartbeat error", e)
            }
            delay(3000)
        }
    }

    fun disconnect() {
        _isConnected.value = false
        receiveJob?.cancel()
        heartbeatJob?.cancel()

        serverInfo?.let { server ->
            scope.launch {
                try {
                    val message = JSONObject().apply {
                        put("type", "unsubscribe")
                    }.toString()

                    val data = message.toByteArray()
                    val packet = DatagramPacket(
                        data,
                        data.size,
                        InetAddress.getByName(server.serverIp),
                        server.audioPort
                    )
                    socket?.send(packet)
                } catch (e: Exception) {
                    // Ignore errors on disconnect
                }
            }
        }

        socket?.close()
        socket = null
        serverInfo = null
        Log.d(TAG, "Disconnected")
    }

    fun destroy() {
        disconnect()
        scope.cancel()
    }

    data class ReceiverStats(
        val packetsReceived: Long = 0,
        val bytesReceived: Long = 0,
        val packetsLost: Long = 0,
        val lossPercentage: Float = 0f
    )

    companion object {
        private const val TAG = "UdpReceiverService"
    }
}
