package com.audiosend.receiver.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.audiosend.receiver.R
import com.audiosend.receiver.audio.AudioPlaybackService
import com.audiosend.receiver.audio.JitterBuffer
import com.audiosend.receiver.audio.OpusDecoderService
import com.audiosend.receiver.core.AudioPacket
import com.audiosend.receiver.core.ConnectionState
import com.audiosend.receiver.core.ServerInfo
import com.audiosend.receiver.network.DiscoveryManager
import com.audiosend.receiver.network.UdpReceiverService
import com.audiosend.receiver.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class AudioStreamingService : Service() {
    private val binder = LocalBinder()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private lateinit var discoveryManager: DiscoveryManager
    private lateinit var udpReceiver: UdpReceiverService
    private lateinit var jitterBuffer: JitterBuffer
    private lateinit var opusDecoder: OpusDecoderService
    private lateinit var audioPlayback: AudioPlaybackService

    private var wakeLock: PowerManager.WakeLock? = null
    private var packetCollectorJob: Job? = null

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState

    val discoveredServers: StateFlow<List<ServerInfo>>
        get() = discoveryManager.discoveredServers

    val isDiscovering: StateFlow<Boolean>
        get() = discoveryManager.isDiscovering

    val receiverStats: StateFlow<UdpReceiverService.ReceiverStats>
        get() = udpReceiver.stats

    val bufferStats: JitterBuffer.BufferStats
        get() = jitterBuffer.getStats()

    inner class LocalBinder : Binder() {
        fun getService(): AudioStreamingService = this@AudioStreamingService
    }

    override fun onCreate() {
        super.onCreate()

        discoveryManager = DiscoveryManager()
        udpReceiver = UdpReceiverService()
        jitterBuffer = JitterBuffer(targetDelayMs = 150)
        opusDecoder = OpusDecoderService()
        audioPlayback = AudioPlaybackService(jitterBuffer, opusDecoder)

        createNotificationChannel()
        acquireWakeLock()

        Log.d(TAG, "Service created")
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                disconnect()
                stopSelf()
            }
        }
        return START_STICKY
    }

    fun startDiscovery() {
        _connectionState.value = ConnectionState.Discovering
        discoveryManager.startDiscovery()
    }

    fun stopDiscovery() {
        discoveryManager.stopDiscovery()
        if (_connectionState.value is ConnectionState.Discovering) {
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    fun connect(server: ServerInfo) {
        scope.launch {
            try {
                _connectionState.value = ConnectionState.Connecting(server)

                // Start foreground service
                startForeground(server)

                // Connect UDP receiver
                udpReceiver.connect(server)

                // Wait for connection
                delay(500)

                if (udpReceiver.isConnected.value) {
                    _connectionState.value = ConnectionState.Connected(server)

                    // Start collecting packets into jitter buffer
                    startPacketCollection()

                    // Initialize and start audio playback
                    if (audioPlayback.initialize()) {
                        audioPlayback.start()
                        _connectionState.value = ConnectionState.Playing(server)
                    }
                } else {
                    _connectionState.value = ConnectionState.Error("Failed to connect")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Connection error", e)
                _connectionState.value = ConnectionState.Error(e.message ?: "Unknown error")
            }
        }
    }

    private fun startPacketCollection() {
        packetCollectorJob?.cancel()
        packetCollectorJob = scope.launch {
            udpReceiver.packets.collect { packet ->
                jitterBuffer.addPacket(packet)
            }
        }
    }

    fun disconnect() {
        packetCollectorJob?.cancel()
        audioPlayback.stop()
        udpReceiver.disconnect()
        jitterBuffer.clear()
        _connectionState.value = ConnectionState.Disconnected
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    fun setVolume(volume: Float) {
        audioPlayback.setVolume(volume)
    }

    private fun startForeground(server: ServerInfo) {
        val notification = createNotification(server)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotification(server: ServerInfo): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AudioStreamingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Audio Streaming")
            .setContentText("Connected to ${server.serverName}")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Audio Streaming",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Audio streaming service notification"
            setShowBadge(false)
        }

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AudioReceiver::StreamingWakeLock"
        ).apply {
            acquire(10 * 60 * 1000L) // 10 minutes max
        }
    }

    override fun onDestroy() {
        disconnect()
        wakeLock?.release()
        discoveryManager.destroy()
        udpReceiver.destroy()
        audioPlayback.release()
        scope.cancel()
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
    }

    companion object {
        private const val TAG = "AudioStreamingService"
        private const val CHANNEL_ID = "audio_streaming_channel"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.audiosend.receiver.STOP"
    }
}
