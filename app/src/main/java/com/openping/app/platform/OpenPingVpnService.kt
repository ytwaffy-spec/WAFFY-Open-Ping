package com.openping.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.openping.app.MainActivity
import com.openping.app.core.protocol.PacketCodec
import com.openping.app.core.protocol.SequenceWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * Non-root VpnService for OpenPing gaming optimization.
 * - Uses per-app split tunneling (addAllowedApplication) when a target game package is set.
 * - Protects its own UDP relay sockets with protect() to avoid routing loops.
 * - Applies DSCP IPTOS_LOWDELAY hint where supported.
 * - Never modifies game payloads or exposes relay PSKs.
 */
class OpenPingVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null
    private var vpnInterface: ParcelFileDescriptor? = null
    private var relaySocket: DatagramSocket? = null
    private val sequenceWindow = SequenceWindow()
    private val seqCounter = AtomicInteger(1)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val host = intent.getStringExtra(EXTRA_RELAY_HOST) ?: return START_NOT_STICKY
                val port = intent.getIntExtra(EXTRA_RELAY_PORT, 19201)
                val name = intent.getStringExtra(EXTRA_RELAY_NAME) ?: "$host:$port"
                val gamePkg = intent.getStringExtra(EXTRA_GAME_PACKAGE)
                startForeground(NOTIFICATION_ID, buildNotification("Connecting to $name..."))
                startTunnel(host, port, name, gamePkg)
            }
        }
        return START_STICKY
    }

    private fun startTunnel(host: String, port: Int, name: String, gamePackage: String?) {
        stopTunnel()
        sequenceWindow.reset()

        try {
            val builder = Builder()
                .setSession("OpenPing")
                .addAddress("10.200.0.2", 32)
                .setMtu(1380)
                .addDnsServer("1.1.1.1")

            if (!gamePackage.isNullOrBlank()) {
                try {
                    builder.addAllowedApplication(gamePackage)
                } catch (_: Exception) {
                    // Fallback if package not installed; keep tunnel clean.
                }
            }

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                _state.value = VpnTunnelState(connected = false, statusText = "VPN permission unavailable")
                return
            }

            val socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 1000
            try {
                socket.trafficClass = 0x10 // IPTOS_LOWDELAY hint
            } catch (_: Exception) {
            }
            relaySocket = socket

            _state.value = VpnTunnelState(
                connected = true,
                relayName = name,
                relayEndpoint = "$host:$port",
                statusText = "Connected to $name"
            )
            updateNotification("Active · $name")

            tunnelJob = serviceScope.launch {
                val address = try {
                    InetAddress.getByName(host)
                } catch (_: Exception) {
                    _state.value = _state.value.copy(statusText = "Relay DNS failed")
                    return@launch
                }
                val recvBuf = ByteArray(256)
                while (isActive && relaySocket != null) {
                    val seq = seqCounter.getAndIncrement().toLong() and 0xFFFFFFFFL
                    val t0 = System.nanoTime()
                    val probe = PacketCodec.encode(
                        msgType = PacketCodec.MSG_PROBE_REQ,
                        sessionId = 1,
                        seqNum = seq,
                        timestampNs = t0
                    )
                    try {
                        socket.send(DatagramPacket(probe, probe.size, address, port))
                        val pkt = DatagramPacket(recvBuf, recvBuf.size)
                        socket.receive(pkt)
                        val rttMs = (System.nanoTime() - t0) / 1_000_000.0
                        val header = PacketCodec.decodeHeader(pkt.data, pkt.length)
                        if (header != null && header.msgType == PacketCodec.MSG_PROBE_RES) {
                            _state.value = _state.value.copy(
                                lastTunnelRttMs = rttMs,
                                statusText = "Active · ${"%.0f".format(rttMs)} ms"
                            )
                            updateNotification("Active · $name (${"%.0f".format(rttMs)} ms)")
                        }
                    } catch (_: Exception) {
                        _state.value = _state.value.copy(statusText = "Tunnel heartbeat timeout")
                    }
                    delay(2000L)
                }
            }
        } catch (e: Exception) {
            _state.value = VpnTunnelState(connected = false, statusText = "VPN error: ${e.message}")
            stopTunnel()
        }
    }

    private fun stopTunnel() {
        tunnelJob?.cancel()
        tunnelJob = null
        try { relaySocket?.close() } catch (_: Exception) {}
        relaySocket = null
        try { vpnInterface?.close() } catch (_: Exception) {}
        vpnInterface = null
        _state.value = VpnTunnelState(connected = false, statusText = "Disconnected")
    }

    private fun buildNotification(text: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "OpenPing Gaming Tunnel",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("OpenPing · LESS LAG. MORE PLAY.")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        stopTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    data class VpnTunnelState(
        val connected: Boolean = false,
        val relayName: String? = null,
        val relayEndpoint: String? = null,
        val lastTunnelRttMs: Double? = null,
        val statusText: String = "Disconnected"
    )

    companion object {
        const val ACTION_START = "com.openping.app.VPN_START"
        const val ACTION_STOP = "com.openping.app.VPN_STOP"
        const val EXTRA_RELAY_HOST = "relay_host"
        const val EXTRA_RELAY_PORT = "relay_port"
        const val EXTRA_RELAY_NAME = "relay_name"
        const val EXTRA_GAME_PACKAGE = "game_package"
        private const val CHANNEL_ID = "openping_vpn"
        private const val NOTIFICATION_ID = 19201

        private val _state = MutableStateFlow(VpnTunnelState())
        val state: StateFlow<VpnTunnelState> = _state.asStateFlow()
    }
}
