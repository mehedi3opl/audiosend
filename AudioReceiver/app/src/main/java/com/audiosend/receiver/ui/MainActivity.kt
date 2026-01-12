package com.audiosend.receiver.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.audiosend.receiver.core.ConnectionState
import com.audiosend.receiver.core.ServerInfo
import com.audiosend.receiver.databinding.ActivityMainBinding
import com.audiosend.receiver.service.AudioStreamingService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var streamingService: AudioStreamingService? = null
    private var serviceBound = false

    private val serverAdapter = ServerListAdapter { server ->
        streamingService?.connect(server)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as AudioStreamingService.LocalBinder
            streamingService = localBinder.getService()
            serviceBound = true
            observeService()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            streamingService = null
            serviceBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkPermissions()
        setupUI()
        bindService()
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    PERMISSION_REQUEST_CODE
                )
            }
        }
    }

    private fun setupUI() {
        binding.serverList.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = serverAdapter
        }

        binding.btnDiscover.setOnClickListener {
            streamingService?.startDiscovery()
        }

        binding.btnDisconnect.setOnClickListener {
            streamingService?.disconnect()
        }

        binding.volumeSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    streamingService?.setVolume(progress / 100f)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun bindService() {
        val intent = Intent(this, AudioStreamingService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    private fun observeService() {
        val service = streamingService ?: return

        lifecycleScope.launch {
            service.discoveredServers.collectLatest { servers ->
                serverAdapter.submitList(servers)
                binding.emptyView.visibility = if (servers.isEmpty()) View.VISIBLE else View.GONE
            }
        }

        lifecycleScope.launch {
            service.isDiscovering.collectLatest { isDiscovering ->
                binding.progressBar.visibility = if (isDiscovering) View.VISIBLE else View.GONE
                binding.btnDiscover.isEnabled = !isDiscovering
            }
        }

        lifecycleScope.launch {
            service.connectionState.collectLatest { state ->
                updateConnectionState(state)
            }
        }

        lifecycleScope.launch {
            service.receiverStats.collectLatest { stats ->
                if (service.connectionState.value is ConnectionState.Playing) {
                    val bufferStats = service.bufferStats
                    binding.statsText.text = buildString {
                        append("Packets: ${stats.packetsReceived}")
                        append(" | Loss: ${String.format("%.1f", stats.lossPercentage)}%")
                        append(" | Buffer: ${bufferStats.bufferLevelMs}ms")
                    }
                }
            }
        }
    }

    private fun updateConnectionState(state: ConnectionState) {
        when (state) {
            is ConnectionState.Disconnected -> {
                binding.statusText.text = "Disconnected"
                binding.btnDisconnect.isEnabled = false
                binding.connectedLayout.visibility = View.GONE
                binding.discoveryLayout.visibility = View.VISIBLE
            }

            is ConnectionState.Discovering -> {
                binding.statusText.text = "Discovering servers..."
            }

            is ConnectionState.Connecting -> {
                binding.statusText.text = "Connecting to ${state.server.serverName}..."
                binding.discoveryLayout.visibility = View.GONE
            }

            is ConnectionState.Connected -> {
                binding.statusText.text = "Connected to ${state.server.serverName}"
                binding.btnDisconnect.isEnabled = true
                binding.connectedLayout.visibility = View.VISIBLE
            }

            is ConnectionState.Playing -> {
                binding.statusText.text = "Playing from ${state.server.serverName}"
                binding.btnDisconnect.isEnabled = true
                binding.connectedLayout.visibility = View.VISIBLE
            }

            is ConnectionState.Error -> {
                binding.statusText.text = "Error: ${state.message}"
                Toast.makeText(this, state.message, Toast.LENGTH_SHORT).show()
                binding.discoveryLayout.visibility = View.VISIBLE
                binding.connectedLayout.visibility = View.GONE
            }
        }
    }

    override fun onDestroy() {
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
        super.onDestroy()
    }

    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
    }
}
