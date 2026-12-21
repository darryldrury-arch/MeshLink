package com.example.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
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
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class RadioState(val label: String) {
    ACTIVE("Active"),
    SCANNING("Scanning"),
    DISABLED("Off"),
    UNAVAILABLE("No Hardware"),
    NO_PERMISSION("Needs Access"),
    ERROR("Error"),
}

data class DiscoveredBtPeer(
    val address: String,
    val name: String,
    val rssi: Int,
    val lastSeenAt: Long,
)

/**
 * Dual-mode Bluetooth transport:
 * 1) BLE advertising & scanning for low-power offline MeshLink node discovery.
 * 2) Classic Bluetooth RFCOMM server/client sockets for encrypted length-prefixed MeshPacket exchange.
 */
class BluetoothMeshTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPacketReceived: suspend (MeshPacket, String) -> Unit,
    private val onPeerDiscovered: (DiscoveredBtPeer) -> Unit,
    private val onLog: (String) -> Unit,
) {
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager?.adapter

    private val _state = MutableStateFlow(RadioState.DISABLED)
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private var serverSocket: BluetoothServerSocket? = null
    private var serverJob: Job? = null
    private var isAdvertising = false
    private var isScanning = false
    private val activeSockets = ConcurrentHashMap<String, BluetoothSocket>()
    private val lastConnectAttempt = ConcurrentHashMap<String, Long>()

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = if (MeshPermissionHelper.hasBluetoothConnect(context)) {
                runCatching { device.name }.getOrNull()
            } else {
                null
            } ?: result.scanRecord?.deviceName ?: "MeshLink Peer"
            onPeerDiscovered(
                DiscoveredBtPeer(
                    address = address,
                    name = name,
                    rssi = result.rssi,
                    lastSeenAt = System.currentTimeMillis(),
                ),
            )
            // Avoid spamming RFCOMM connects to the same address.
            val now = System.currentTimeMillis()
            val prev = lastConnectAttempt[address] ?: 0L
            if (!activeSockets.containsKey(address) && now - prev > 15_000L) {
                lastConnectAttempt[address] = now
                connectAndHandshake(device)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            onLog("BLE scan failed (code $errorCode)")
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            isAdvertising = true
            onLog("BLE beacon advertising active")
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            onLog("BLE advertise failed (code $errorCode)")
        }
    }

    fun refreshState(): RadioState {
        val bt = adapter
        val next = when {
            bt == null -> RadioState.UNAVAILABLE
            !MeshPermissionHelper.hasBluetoothScan(context) ||
                !MeshPermissionHelper.hasBluetoothConnect(context) -> RadioState.NO_PERMISSION
            !bt.isEnabled -> RadioState.DISABLED
            isScanning || isAdvertising -> RadioState.SCANNING
            serverJob?.isActive == true -> RadioState.ACTIVE
            else -> RadioState.DISABLED
        }
        _state.value = next
        return next
    }

    @SuppressLint("MissingPermission")
    fun start(helloProvider: () -> MeshPacket) {
        val bt = adapter
        if (bt == null) {
            _state.value = RadioState.UNAVAILABLE
            onLog("Bluetooth hardware unavailable on this device")
            return
        }
        if (!MeshPermissionHelper.hasBluetoothScan(context) ||
            !MeshPermissionHelper.hasBluetoothConnect(context)
        ) {
            _state.value = RadioState.NO_PERMISSION
            return
        }
        if (!bt.isEnabled) {
            _state.value = RadioState.DISABLED
            onLog("Bluetooth adapter is turned off")
            return
        }

        startRfcommServer(bt, helloProvider)
        startBleAdvertising(bt)
        startBleScanning(bt)
        _state.value = RadioState.SCANNING
    }

    @SuppressLint("MissingPermission")
    private fun startRfcommServer(bt: BluetoothAdapter, helloProvider: () -> MeshPacket) {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = bt.listenUsingRfcommWithServiceRecord(SERVICE_NAME, MESH_SERVICE_UUID)
                serverSocket = socket
                onLog("BT RFCOMM listener ready")
                while (isActive) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    val addr = client.remoteDevice?.address ?: "bt-${System.currentTimeMillis()}"
                    activeSockets[addr] = client
                    launch { handleSocket(client, addr, helloProvider()) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onLog("BT server stopped: ${e.message ?: "error"}")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleAdvertising(bt: BluetoothAdapter) {
        if (isAdvertising || !MeshPermissionHelper.hasBluetoothAdvertise(context)) return
        val advertiser = bt.bluetoothLeAdvertiser ?: run {
            onLog("BLE peripheral advertising unsupported on this adapter")
            return
        }
        runCatching {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                .setConnectable(true)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
                .build()
            advertiser.startAdvertising(settings, data, advertiseCallback)
        }.onFailure {
            onLog("BLE advertise start error: ${it.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanning(bt: BluetoothAdapter) {
        if (isScanning) return
        val scanner = bt.bluetoothLeScanner ?: run {
            onLog("BLE scanner unavailable on this adapter")
            return
        }
        runCatching {
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                .build()
            scanner.startScan(listOf(filter), settings, scanCallback)
            isScanning = true
            onLog("BLE discovery scan started")
        }.onFailure {
            onLog("BLE scan error: ${it.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectAndHandshake(device: BluetoothDevice) {
        if (!MeshPermissionHelper.hasBluetoothConnect(context)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val socket = device.createRfcommSocketToServiceRecord(MESH_SERVICE_UUID)
                socket.connect()
                val addr = device.address
                activeSockets[addr] = socket
                onLog("BT link connected to $addr")
                handleSocket(socket, addr, null)
            }
        }
    }

    private suspend fun handleSocket(socket: BluetoothSocket, address: String, initialHello: MeshPacket?) {
        try {
            val input = DataInputStream(socket.inputStream)
            val output = DataOutputStream(socket.outputStream)
            initialHello?.let { writeFramedPacket(output, it) }

            while (socket.isConnected) {
                val len = input.readInt()
                if (len <= 0 || len > MeshPacket.MAX_PACKET_BYTES) break
                val buf = ByteArray(len)
                input.readFully(buf)
                val json = String(buf, StandardCharsets.UTF_8)
                val packet = MeshPacketCodec.decodePacket(json) ?: continue
                onPacketReceived(packet, address)
            }
        } catch (_: Exception) {
            // Peer disconnected cleanly or moved out of range.
        } finally {
            activeSockets.remove(address)
            runCatching { socket.close() }
        }
    }

    suspend fun sendPacketToAddress(address: String, packet: MeshPacket): Boolean {
        val socket = activeSockets[address] ?: return false
        return runCatching {
            val out = DataOutputStream(socket.outputStream)
            writeFramedPacket(out, packet)
            true
        }.getOrDefault(false)
    }

    suspend fun broadcastPacket(packet: MeshPacket): Int {
        var sent = 0
        for ((addr, socket) in activeSockets) {
            val ok = runCatching {
                if (socket.isConnected) {
                    writeFramedPacket(DataOutputStream(socket.outputStream), packet)
                    true
                } else {
                    activeSockets.remove(addr)
                    false
                }
            }.getOrDefault(false)
            if (ok) sent++
        }
        return sent
    }

    fun activeLinkCount(): Int = activeSockets.size

    private fun writeFramedPacket(output: DataOutputStream, packet: MeshPacket) {
        val bytes = MeshPacketCodec.encodePacket(packet).toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > MeshPacket.MAX_PACKET_BYTES) return
        synchronized(output) {
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null

        val bt = adapter
        if (bt != null && MeshPermissionHelper.hasBluetoothScan(context)) {
            if (isScanning) {
                runCatching { bt.bluetoothLeScanner?.stopScan(scanCallback) }
                isScanning = false
            }
        }
        if (bt != null && MeshPermissionHelper.hasBluetoothAdvertise(context)) {
            if (isAdvertising) {
                runCatching { bt.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback) }
                isAdvertising = false
            }
        }
        activeSockets.values.forEach { runCatching { it.close() } }
        activeSockets.clear()
        refreshState()
    }

    companion object {
        const val SERVICE_NAME = "MeshLinkP2P"
        val MESH_SERVICE_UUID: UUID = UUID.fromString("8b4f0001-6a29-4f88-9e12-43d1a9001001")
    }
}
