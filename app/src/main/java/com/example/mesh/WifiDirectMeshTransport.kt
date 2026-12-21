package com.example.mesh

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class DiscoveredWifiPeer(
    val deviceAddress: String,
    val deviceName: String,
    val status: Int,
)

/**
 * Wi-Fi Direct (P2P) high-throughput mesh transport using WifiP2pManager + TCP length-prefixed sockets.
 * Preferred for encrypted multi-chunk file transfers and fast relay bursts.
 */
class WifiDirectMeshTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPacketReceived: suspend (MeshPacket, String) -> Unit,
    private val onWifiPeerDiscovered: (DiscoveredWifiPeer) -> Unit,
    private val onGroupConnected: (String) -> Unit,
    private val onLog: (String) -> Unit,
) {
    private val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    private val _state = MutableStateFlow(RadioState.DISABLED)
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredWifiPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredWifiPeer>> = _discoveredPeers.asStateFlow()

    private var receiverRegistered = false
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val peerEndpoints = ConcurrentHashMap<String, String>() // remoteIp -> remoteIp
    private var helloPacketProvider: (() -> MeshPacket)? = null

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val p2pState = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED,
                    )
                    if (p2pState == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        _state.value = RadioState.ACTIVE
                        onLog("Wi-Fi Direct radio enabled")
                    } else {
                        _state.value = RadioState.DISABLED
                        onLog("Wi-Fi Direct radio disabled")
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (!MeshPermissionHelper.hasWifiDirectPermission(ctx)) return
                    val ch = channel ?: return
                    manager?.requestPeers(ch) { peerList ->
                        val peers = peerList.deviceList.map { device ->
                            DiscoveredWifiPeer(
                                deviceAddress = device.deviceAddress ?: "",
                                deviceName = device.deviceName.orEmpty().ifBlank { "Wi-Fi Direct Peer" },
                                status = device.status,
                            )
                        }.filter { it.deviceAddress.isNotEmpty() }
                        _discoveredPeers.value = peers
                        peers.forEach(onWifiPeerDiscovered)
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    manager?.requestConnectionInfo(ch) { info ->
                        if (info.groupFormed) {
                            startTcpServer()
                            val groupOwnerIp = info.groupOwnerAddress?.hostAddress
                            if (!info.isGroupOwner && !groupOwnerIp.isNullOrBlank()) {
                                peerEndpoints[groupOwnerIp] = groupOwnerIp
                                onLog("Wi-Fi Direct group joined (host $groupOwnerIp)")
                                onGroupConnected(groupOwnerIp)
                                helloPacketProvider?.let { provider ->
                                    scope.launch(Dispatchers.IO) {
                                        sendPacketToIp(groupOwnerIp, provider())
                                    }
                                }
                            } else if (info.isGroupOwner) {
                                onLog("Wi-Fi Direct group owner ready on port $TCP_PORT")
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshState(): RadioState {
        val next = when {
            manager == null -> RadioState.UNAVAILABLE
            !MeshPermissionHelper.hasWifiDirectPermission(context) -> RadioState.NO_PERMISSION
            serverJob?.isActive == true -> RadioState.SCANNING
            else -> RadioState.DISABLED
        }
        _state.value = next
        return next
    }

    @SuppressLint("MissingPermission")
    fun start(helloProvider: () -> MeshPacket) {
        helloPacketProvider = helloProvider
        val mgr = manager
        if (mgr == null) {
            _state.value = RadioState.UNAVAILABLE
            onLog("Wi-Fi Direct hardware unavailable on this device")
            return
        }
        if (!MeshPermissionHelper.hasWifiDirectPermission(context)) {
            _state.value = RadioState.NO_PERMISSION
            return
        }

        if (channel == null) {
            channel = mgr.initialize(context, Looper.getMainLooper(), null)
        }
        registerReceiverIfNeeded()
        startTcpServer()

        val ch = channel ?: return
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = RadioState.SCANNING
                onLog("Wi-Fi Direct peer discovery active")
            }

            override fun onFailure(reason: Int) {
                val desc = when (reason) {
                    WifiP2pManager.P2P_UNSUPPORTED -> "unsupported"
                    WifiP2pManager.BUSY -> "busy"
                    else -> "error $reason"
                }
                _state.value = if (reason == WifiP2pManager.P2P_UNSUPPORTED) {
                    RadioState.UNAVAILABLE
                } else {
                    RadioState.ACTIVE
                }
                onLog("Wi-Fi Direct discovery status: $desc")
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!MeshPermissionHelper.hasWifiDirectPermission(context)) return
        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
        }
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                onLog("Wi-Fi Direct invite sent to $deviceAddress")
            }

            override fun onFailure(reason: Int) {
                onLog("Wi-Fi Direct connect failed (code $reason)")
            }
        })
    }

    private fun startTcpServer() {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TCP_PORT))
                }
                serverSocket = ss
                while (isActive) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    val ip = client.inetAddress?.hostAddress ?: continue
                    peerEndpoints[ip] = ip
                    launch { handleClientSocket(client, ip) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onLog("Wi-Fi Direct TCP listener stopped: ${e.message ?: "error"}")
                }
            }
        }
    }

    private suspend fun handleClientSocket(socket: Socket, remoteIp: String) {
        socket.use { sock ->
            try {
                sock.soTimeout = 15_000
                val input = DataInputStream(sock.getInputStream())
                val len = input.readInt()
                if (len <= 0 || len > MeshPacket.MAX_PACKET_BYTES) return
                val buf = ByteArray(len)
                input.readFully(buf)
                val packet = MeshPacketCodec.decodePacket(String(buf, StandardCharsets.UTF_8))
                if (packet != null) {
                    onPacketReceived(packet, remoteIp)
                }
            } catch (_: Exception) {
                // Socket timeout or peer closed connection.
            }
        }
    }

    suspend fun sendPacketToIp(ip: String, packet: MeshPacket): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, TCP_PORT), 4_000)
                val bytes = MeshPacketCodec.encodePacket(packet).toByteArray(StandardCharsets.UTF_8)
                if (bytes.size > MeshPacket.MAX_PACKET_BYTES) return false
                val out = DataOutputStream(socket.getOutputStream())
                out.writeInt(bytes.size)
                out.write(bytes)
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun broadcastPacket(packet: MeshPacket): Int {
        var count = 0
        for (ip in peerEndpoints.keys) {
            if (sendPacketToIp(ip, packet)) count++
        }
        return count
    }

    fun activeLinkCount(): Int = peerEndpoints.size

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(p2pReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(p2pReceiver, filter)
        }
        receiverRegistered = true
    }

    fun stop() {
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(p2pReceiver) }
            receiverRegistered = false
        }
        channel?.let { ch ->
            runCatching { manager?.stopPeerDiscovery(ch, null) }
        }
        peerEndpoints.clear()
        refreshState()
    }

    companion object {
        const val TCP_PORT = 8988

        fun p2pStatusLabel(status: Int): String = when (status) {
            WifiP2pDevice.CONNECTED -> "Connected"
            WifiP2pDevice.INVITED -> "Invited"
            WifiP2pDevice.FAILED -> "Failed"
            WifiP2pDevice.AVAILABLE -> "Available"
            else -> "Unavailable"
        }
    }
}
