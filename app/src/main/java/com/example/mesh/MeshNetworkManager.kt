package com.example.mesh

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.crypto.CryptoSelfTestResult
import com.example.crypto.MeshCryptoEngine
import com.example.crypto.NodeIdentity
import com.example.data.MeshPreferences
import com.example.data.MeshSettings
import com.example.data.local.FileTransferEntity
import com.example.data.local.MeshDatabase
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import com.example.data.local.RelayPacketEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class MeshLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val message: String,
)

data class MeshRadioSnapshot(
    val permissionsGranted: Boolean = false,
    val isMeshRunning: Boolean = false,
    val bluetoothState: RadioState = RadioState.DISABLED,
    val wifiDirectState: RadioState = RadioState.DISABLED,
    val hasInternetAccess: Boolean = false,
    val activeLinksCount: Int = 0,
    val logs: List<MeshLogEntry> = emptyList(),
)

/**
 * Coordinates E2EE cryptography, Room persistence, Bluetooth & Wi-Fi Direct transports,
 * chunked offline file transfers, and multi-hop store-and-forward packet relaying.
 */
class MeshNetworkManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = MeshDatabase.getInstance(context)
    private val peerDao = db.peerDao()
    private val messageDao = db.messageDao()
    private val fileDao = db.fileTransferDao()
    private val relayDao = db.relayPacketDao()

    val crypto = MeshCryptoEngine(context)
    val preferences = MeshPreferences(context)
    private val connectivityMonitor = NetworkConnectivityMonitor(context)

    private val _identity = MutableStateFlow(crypto.getOrCreateIdentity())
    val identity: StateFlow<NodeIdentity> = _identity.asStateFlow()

    private val _radioState = MutableStateFlow(MeshRadioSnapshot())
    val radioState: StateFlow<MeshRadioSnapshot> = _radioState.asStateFlow()

    private val _lastSelfTest = MutableStateFlow<CryptoSelfTestResult?>(null)
    val lastSelfTest: StateFlow<CryptoSelfTestResult?> = _lastSelfTest.asStateFlow()

    // Incoming file assembly buffers keyed by transferId -> chunkIndex -> bytes
    private val incomingFileMeta = ConcurrentHashMap<String, FileMetaPayload>()
    private val incomingFileChunks = ConcurrentHashMap<String, ConcurrentHashMap<Int, ByteArray>>()

    private val meshFilesDir: File = File(context.filesDir, "mesh_files").apply { mkdirs() }

    private val bluetoothTransport = BluetoothMeshTransport(
        context = context,
        scope = scope,
        onPacketReceived = { packet, source -> handleIncomingPacket(packet, TransportKind.BLUETOOTH, source) },
        onPeerDiscovered = { btPeer -> scope.launch { recordDiscoveredBtPeer(btPeer) } },
        onLog = { appendLog(it) },
    )

    private val wifiDirectTransport = WifiDirectMeshTransport(
        context = context,
        scope = scope,
        onPacketReceived = { packet, source -> handleIncomingPacket(packet, TransportKind.WIFI_DIRECT, source) },
        onWifiPeerDiscovered = { wifiPeer -> scope.launch { recordDiscoveredWifiPeer(wifiPeer) } },
        onGroupConnected = { ip -> scope.launch { flushPendingRelays() } },
        onLog = { appendLog(it) },
    )

    val peers: Flow<List<PeerEntity>> = peerDao.observeAllPeers()
    val allMessages: Flow<List<MessageEntity>> = messageDao.observeAllMessages()
    val fileTransfers: Flow<List<FileTransferEntity>> = fileDao.observeAllTransfers()
    val relayPackets: Flow<List<RelayPacketEntity>> = relayDao.observeAllPackets()
    val settings: Flow<MeshSettings> = preferences.settings

    fun observeMessagesForThread(threadId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessagesForThread(threadId)

    @Volatile
    private var cachedCallsign: String = android.os.Build.MODEL?.take(20) ?: "MeshLink Node"

    @Volatile
    private var cachedAvatarB64: String = ""

    init {
        connectivityMonitor.start()
        refreshRadioStatus()
        scope.launch {
            settings.collect { cfg ->
                cachedCallsign = cfg.callsign
                cachedAvatarB64 = cfg.avatarB64
            }
        }
        scope.launch {
            connectivityMonitor.hasInternet.collect { hasNet ->
                _radioState.update { it.copy(hasInternetAccess = hasNet) }
                if (hasNet) appendLog("Device now has validated internet (Bridge ready)")
            }
        }
        scope.launch {
            // Prune seen relay cache older than 7 days to bound storage.
            relayDao.pruneOlderThan(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L)
        }
    }

    fun refreshRadioStatus() {
        val granted = MeshPermissionHelper.hasAllPermissions(context)
        val bt = bluetoothTransport.refreshState()
        val wifi = wifiDirectTransport.refreshState()
        _radioState.update {
            it.copy(
                permissionsGranted = granted,
                bluetoothState = bt,
                wifiDirectState = wifi,
                hasInternetAccess = connectivityMonitor.hasInternet.value,
                activeLinksCount = bluetoothTransport.activeLinkCount() + wifiDirectTransport.activeLinkCount(),
            )
        }
    }

    fun startMesh() {
        refreshRadioStatus()
        if (!MeshPermissionHelper.hasAllPermissions(context)) {
            appendLog("Nearby Devices permissions needed to start radios")
            return
        }
        val helloProvider = { buildHelloPacketSync() }
        bluetoothTransport.start(helloProvider)
        wifiDirectTransport.start(helloProvider)
        _radioState.update {
            it.copy(
                isMeshRunning = true,
                bluetoothState = bluetoothTransport.state.value,
                wifiDirectState = wifiDirectTransport.state.value,
            )
        }
        appendLog("Mesh radios initialized (BT + Wi-Fi Direct)")
        scope.launch { flushPendingRelays() }
    }

    fun pauseMesh() {
        bluetoothTransport.stop()
        wifiDirectTransport.stop()
        scope.launch { peerDao.markAllDisconnected() }
        _radioState.update {
            it.copy(
                isMeshRunning = false,
                activeLinksCount = 0,
                bluetoothState = bluetoothTransport.state.value,
                wifiDirectState = wifiDirectTransport.state.value,
            )
        }
        appendLog("Mesh radios paused")
    }

    fun rescanPeers() {
        if (!MeshPermissionHelper.hasAllPermissions(context)) {
            appendLog("Grant Nearby Devices access before scanning")
            return
        }
        startMesh()
        scope.launch { flushPendingRelays() }
    }

    fun connectWifiDirectPeer(deviceAddress: String) {
        wifiDirectTransport.connectToPeer(deviceAddress)
    }

    private fun buildHelloPacketSync(): MeshPacket {
        val id = _identity.value
        return MeshPacket(
            packetId = UUID.randomUUID().toString(),
            type = PacketType.HELLO.name,
            senderNodeId = id.nodeId,
            senderName = cachedCallsign,
            senderPubKeyB64 = id.publicKeyB64,
            senderAvatarB64 = cachedAvatarB64,
            recipientNodeId = MeshPacket.BROADCAST_TARGET,
            ttl = 1,
            hopCount = 0,
            relayPath = listOf(id.nodeId),
            hasInternetAccess = connectivityMonitor.hasInternet.value,
            timestamp = System.currentTimeMillis(),
        )
    }

    suspend fun sendBroadcastMessage(
        text: String,
        requiresInternetBridge: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext false

        val cfg = settings.first()
        val id = _identity.value
        val packetId = UUID.randomUUID().toString()
        val plainBytes = clean.toByteArray(StandardCharsets.UTF_8)
        val shaHex = crypto.sha256Hex(plainBytes)

        val channelKey = crypto.deriveChannelKey(cfg.channelPassphrase)
        val draftPacket = MeshPacket(
            packetId = packetId,
            type = if (requiresInternetBridge) PacketType.BRIDGE_RELAY.name else PacketType.TEXT_BROADCAST.name,
            senderNodeId = id.nodeId,
            senderName = cfg.callsign,
            senderPubKeyB64 = id.publicKeyB64,
            recipientNodeId = if (requiresInternetBridge) MeshPacket.GATEWAY_TARGET else MeshPacket.BROADCAST_TARGET,
            ttl = cfg.maxRelayHops,
            hopCount = 0,
            relayPath = listOf(id.nodeId),
            requiresInternetBridge = requiresInternetBridge,
            timestamp = System.currentTimeMillis(),
            contentSha256 = shaHex,
        )
        val blob = crypto.encryptAesGcm(plainBytes, channelKey, draftPacket.headerAad())
        val sealed = draftPacket.copy(ivB64 = blob.ivB64, ciphertextB64 = blob.ciphertextB64)
        channelKey.fill(0)

        val encoded = MeshPacketCodec.encodePacket(sealed)
        val sentCount = transmitPacket(sealed, targetNodeId = null)
        val initialStatus = when {
            sentCount > 0 -> DeliveryStatus.SENT
            else -> DeliveryStatus.QUEUED
        }

        messageDao.upsertMessage(
            MessageEntity(
                packetId = packetId,
                threadId = MeshPacket.BROADCAST_TARGET,
                senderNodeId = id.nodeId,
                senderName = cfg.callsign,
                recipientNodeId = sealed.recipientNodeId,
                body = clean,
                isOutgoing = true,
                timestamp = sealed.timestamp,
                hopCount = 0,
                relayPathCsv = id.nodeId,
                deliveryStatus = initialStatus.name,
                transportUsed = if (wifiDirectTransport.activeLinkCount() > 0) {
                    TransportKind.WIFI_DIRECT.name
                } else {
                    TransportKind.BLUETOOTH.name
                },
                cipherSuite = "AES-256-GCM",
                ivPreview = blob.ivB64.take(16),
                ciphertextPreview = blob.ciphertextB64.take(36),
                sha256Prefix = shaHex.take(12).uppercase(Locale.US),
                requiresInternetBridge = requiresInternetBridge,
            ),
        )

        relayDao.insertIfAbsent(
            RelayPacketEntity(
                packetId = packetId,
                packetType = sealed.type,
                senderNodeId = id.nodeId,
                recipientNodeId = sealed.recipientNodeId,
                rawEnvelopeJson = encoded,
                ttlRemaining = sealed.ttl,
                hopCount = 0,
                requiresInternetBridge = requiresInternetBridge,
                isOwnPacket = true,
                isRelayed = sentCount > 0,
                receivedAt = sealed.timestamp,
                lastForwardedAt = if (sentCount > 0) System.currentTimeMillis() else null,
                forwardAttempts = if (sentCount > 0) 1 else 0,
            ),
        )
        appendLog(
            if (sentCount > 0) "Sealed & transmitted ${packetId.take(6)} to $sentCount link(s)"
            else "Sealed & queued ${packetId.take(6)} for store-and-forward relay",
        )
        true
    }

    suspend fun sendDirectMessage(
        peerNodeId: String,
        text: String,
        requiresInternetBridge: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext false
        val peer = peerDao.getPeerById(peerNodeId) ?: return@withContext false

        val cfg = settings.first()
        val id = _identity.value
        val packetId = UUID.randomUUID().toString()
        val plainBytes = clean.toByteArray(StandardCharsets.UTF_8)
        val shaHex = crypto.sha256Hex(plainBytes)

        val draftPacket = MeshPacket(
            packetId = packetId,
            type = PacketType.TEXT_DIRECT.name,
            senderNodeId = id.nodeId,
            senderName = cfg.callsign,
            senderPubKeyB64 = id.publicKeyB64,
            recipientNodeId = peer.nodeId,
            ttl = cfg.maxRelayHops,
            hopCount = 0,
            relayPath = listOf(id.nodeId),
            requiresInternetBridge = requiresInternetBridge,
            timestamp = System.currentTimeMillis(),
            contentSha256 = shaHex,
        )

        // Real ECDH key agreement -> HKDF-SHA256 -> AES-256-GCM when peer public key is known.
        val keyBytes = if (peer.publicKeyB64.isNotBlank()) {
            runCatching { crypto.derivePeerSessionKey(peer.publicKeyB64) }.getOrNull()
        } else {
            null
        } ?: crypto.deriveChannelKey(cfg.channelPassphrase)

        val blob = crypto.encryptAesGcm(plainBytes, keyBytes, draftPacket.headerAad())
        val sealed = draftPacket.copy(ivB64 = blob.ivB64, ciphertextB64 = blob.ciphertextB64)
        keyBytes.fill(0)

        val encoded = MeshPacketCodec.encodePacket(sealed)
        val sentCount = transmitPacket(sealed, targetNodeId = peer.nodeId)
        val status = if (sentCount > 0) DeliveryStatus.SENT else DeliveryStatus.QUEUED

        messageDao.upsertMessage(
            MessageEntity(
                packetId = packetId,
                threadId = peer.nodeId,
                senderNodeId = id.nodeId,
                senderName = cfg.callsign,
                recipientNodeId = peer.nodeId,
                body = clean,
                isOutgoing = true,
                timestamp = sealed.timestamp,
                hopCount = 0,
                relayPathCsv = id.nodeId,
                deliveryStatus = status.name,
                transportUsed = peer.transport,
                cipherSuite = if (peer.publicKeyB64.isNotBlank()) "ECDH + AES-256-GCM" else "AES-256-GCM",
                ivPreview = blob.ivB64.take(16),
                ciphertextPreview = blob.ciphertextB64.take(36),
                sha256Prefix = shaHex.take(12).uppercase(Locale.US),
                requiresInternetBridge = requiresInternetBridge,
            ),
        )
        relayDao.insertIfAbsent(
            RelayPacketEntity(
                packetId = packetId,
                packetType = sealed.type,
                senderNodeId = id.nodeId,
                recipientNodeId = peer.nodeId,
                rawEnvelopeJson = encoded,
                ttlRemaining = sealed.ttl,
                hopCount = 0,
                requiresInternetBridge = requiresInternetBridge,
                isOwnPacket = true,
                isRelayed = sentCount > 0,
                receivedAt = sealed.timestamp,
                lastForwardedAt = if (sentCount > 0) System.currentTimeMillis() else null,
                forwardAttempts = if (sentCount > 0) 1 else 0,
            ),
        )
        appendLog("E2EE direct packet queued for ${peer.displayName}")
        true
    }

    /**
     * Stages a user-selected file (via Android Photo Picker or SAF OpenDocument) into app-private
     * encrypted storage, chunks into 16 KB AES-256-GCM packets, and relays across connected peers.
     */
    suspend fun stageAndSendFile(
        uri: Uri,
        targetNodeId: String = MeshPacket.BROADCAST_TARGET,
    ): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "shared_file_${System.currentTimeMillis()}"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val raw = cursor.getString(idx)
                    if (!raw.isNullOrBlank()) displayName = raw
                }
            }
        }
        val safeName = MeshPacketCodec.sanitizeFileName(displayName)
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val transferId = UUID.randomUUID().toString()
        val destFile = resolveSafeMeshFile("${transferId.take(8)}_$safeName") ?: return@withContext false

        val fileBytes = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArrayOutputStream()
                val tmp = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(tmp)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) error("File exceeds 10 MB offline mesh limit")
                    buffer.write(tmp, 0, read)
                }
                buffer.toByteArray()
            }
        }.getOrElse {
            appendLog("File stage failed: ${it.message}")
            return@withContext false
        } ?: return@withContext false

        destFile.writeBytes(fileBytes)
        val sha256 = crypto.sha256Hex(fileBytes)
        val chunkSize = MeshCryptoEngine.CHUNK_SIZE_BYTES
        val totalChunks = maxOf(1, (fileBytes.size + chunkSize - 1) / chunkSize)
        val cfg = settings.first()
        val id = _identity.value
        val peer = if (targetNodeId != MeshPacket.BROADCAST_TARGET) peerDao.getPeerById(targetNodeId) else null
        val keyBytes = if (peer != null && peer.publicKeyB64.isNotBlank()) {
            runCatching { crypto.derivePeerSessionKey(peer.publicKeyB64) }.getOrNull()
        } else {
            null
        } ?: crypto.deriveChannelKey(cfg.channelPassphrase)

        // Create encrypted FILE_META packet
        val metaPayload = FileMetaPayload(
            transferId = transferId,
            fileName = safeName,
            mimeType = mimeType,
            fileSize = fileBytes.size.toLong(),
            totalChunks = totalChunks,
            fileSha256 = sha256,
        )
        val metaPacketId = UUID.randomUUID().toString()
        val metaDraft = MeshPacket(
            packetId = metaPacketId,
            type = PacketType.FILE_META.name,
            senderNodeId = id.nodeId,
            senderName = cfg.callsign,
            senderPubKeyB64 = id.publicKeyB64,
            recipientNodeId = targetNodeId,
            ttl = cfg.maxRelayHops,
            relayPath = listOf(id.nodeId),
            contentSha256 = sha256,
        )
        val metaBlob = crypto.encryptAesGcm(
            MeshPacketCodec.encodeFileMeta(metaPayload).toByteArray(StandardCharsets.UTF_8),
            keyBytes,
            metaDraft.headerAad(),
        )
        val metaSealed = metaDraft.copy(ivB64 = metaBlob.ivB64, ciphertextB64 = metaBlob.ciphertextB64)

        var chunksTransmitted = 0
        val metaSent = transmitPacket(metaSealed, peer?.nodeId)
        relayDao.insertIfAbsent(
            RelayPacketEntity(
                packetId = metaPacketId,
                packetType = metaSealed.type,
                senderNodeId = id.nodeId,
                recipientNodeId = targetNodeId,
                rawEnvelopeJson = MeshPacketCodec.encodePacket(metaSealed),
                ttlRemaining = metaSealed.ttl,
                hopCount = 0,
                requiresInternetBridge = false,
                isOwnPacket = true,
                isRelayed = metaSent > 0,
                forwardAttempts = if (metaSent > 0) 1 else 0,
            ),
        )

        for (index in 0 until totalChunks) {
            val start = index * chunkSize
            val end = minOf(fileBytes.size, start + chunkSize)
            val slice = fileBytes.copyOfRange(start, end)
            val chunkPayload = FileChunkPayload(
                transferId = transferId,
                chunkIndex = index,
                totalChunks = totalChunks,
                dataB64 = Base64.encodeToString(slice, Base64.NO_WRAP),
            )
            val chunkPacketId = UUID.randomUUID().toString()
            val chunkDraft = MeshPacket(
                packetId = chunkPacketId,
                type = PacketType.FILE_CHUNK.name,
                senderNodeId = id.nodeId,
                senderName = cfg.callsign,
                senderPubKeyB64 = id.publicKeyB64,
                recipientNodeId = targetNodeId,
                ttl = cfg.maxRelayHops,
                relayPath = listOf(id.nodeId),
                contentSha256 = crypto.sha256Hex(slice),
            )
            val chunkBlob = crypto.encryptAesGcm(
                MeshPacketCodec.encodeFileChunk(chunkPayload).toByteArray(StandardCharsets.UTF_8),
                keyBytes,
                chunkDraft.headerAad(),
            )
            val chunkSealed = chunkDraft.copy(
                ivB64 = chunkBlob.ivB64,
                ciphertextB64 = chunkBlob.ciphertextB64,
            )
            val sent = transmitPacket(chunkSealed, peer?.nodeId)
            if (sent > 0) chunksTransmitted++

            relayDao.insertIfAbsent(
                RelayPacketEntity(
                    packetId = chunkPacketId,
                    packetType = chunkSealed.type,
                    senderNodeId = id.nodeId,
                    recipientNodeId = targetNodeId,
                    rawEnvelopeJson = MeshPacketCodec.encodePacket(chunkSealed),
                    ttlRemaining = chunkSealed.ttl,
                    hopCount = 0,
                    requiresInternetBridge = false,
                    isOwnPacket = true,
                    isRelayed = sent > 0,
                    forwardAttempts = if (sent > 0) 1 else 0,
                ),
            )
        }
        keyBytes.fill(0)

        val status = when {
            chunksTransmitted == totalChunks -> DeliveryStatus.SENT
            chunksTransmitted > 0 -> DeliveryStatus.RELAYING
            else -> DeliveryStatus.QUEUED
        }

        fileDao.upsertTransfer(
            FileTransferEntity(
                transferId = transferId,
                fileName = safeName,
                mimeType = mimeType,
                fileSize = fileBytes.size.toLong(),
                sha256Digest = sha256,
                localPath = destFile.absolutePath,
                direction = TransferDirection.OUTGOING.name,
                peerNodeId = targetNodeId,
                peerName = peer?.displayName ?: "Mesh Broadcast",
                totalChunks = totalChunks,
                completedChunks = if (status == DeliveryStatus.SENT) totalChunks else chunksTransmitted,
                transportUsed = if (wifiDirectTransport.activeLinkCount() > 0) {
                    TransportKind.WIFI_DIRECT.name
                } else {
                    TransportKind.BLUETOOTH.name
                },
                status = status.name,
            ),
        )
        appendLog("Encrypted file '$safeName' ($totalChunks chunk(s)) • ${status.label}")
        true
    }

    suspend fun deleteFileTransfer(transfer: FileTransferEntity) = withContext(Dispatchers.IO) {
        val file = resolveSafeExistingFile(transfer.localPath)
        if (file != null && file.exists()) {
            file.delete()
        }
        fileDao.deleteTransfer(transfer.transferId)
        appendLog("Removed encrypted file record '${transfer.fileName}'")
    }

    fun buildSafeFileIntent(transfer: FileTransferEntity, action: String): Intent? {
        val file = resolveSafeExistingFile(transfer.localPath) ?: return null
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return when (action) {
            Intent.ACTION_VIEW -> Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, transfer.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.ACTION_SEND -> Intent(Intent.ACTION_SEND).apply {
                type = transfer.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            else -> null
        }
    }

    suspend fun flushPendingRelays(): Int = withContext(Dispatchers.IO) {
        val pending = relayDao.getPendingPacketsToRelay()
        var forwarded = 0
        for (entity in pending) {
            val packet = MeshPacketCodec.decodePacket(entity.rawEnvelopeJson) ?: continue
            val target = packet.recipientNodeId.takeIf {
                it != MeshPacket.BROADCAST_TARGET && it != MeshPacket.GATEWAY_TARGET
            }
            val count = transmitPacket(packet, target)
            if (count > 0) {
                forwarded++
                relayDao.markForwarded(entity.packetId, true, System.currentTimeMillis())
                if (entity.isOwnPacket &&
                    (packet.type == PacketType.TEXT_BROADCAST.name ||
                        packet.type == PacketType.TEXT_DIRECT.name ||
                        packet.type == PacketType.BRIDGE_RELAY.name)
                ) {
                    messageDao.updateStatus(packet.packetId, DeliveryStatus.SENT.name)
                }
            }
        }
        if (forwarded > 0) appendLog("Flushed $forwarded queued packet(s) to connected peers")
        forwarded
    }

    suspend fun verifyPeer(nodeId: String, verified: Boolean) {
        peerDao.setPeerVerified(nodeId, verified)
        appendLog(if (verified) "Verified safety number for $nodeId" else "Cleared verification for $nodeId")
    }

    suspend fun rotateDeviceIdentity() = withContext(Dispatchers.IO) {
        val next = crypto.rotateIdentity()
        _identity.value = next
        appendLog("Rotated EC P-256 identity -> ${next.nodeId}")
    }

    suspend fun generateInviteQr(qrSizePx: Int = 640): GeneratedInvite = withContext(Dispatchers.Default) {
        val cfg = settings.first()
        val invite = MeshQrCodec.createSignedInvite(
            crypto = crypto,
            callsign = cfg.callsign,
            channelPassphrase = cfg.channelPassphrase,
            qrSizePx = qrSizePx,
        )
        appendLog("Issued 2-min trusted QR invite (${invite.token.invId.take(6)})")
        invite
    }

    suspend fun joinFromQrPayload(rawText: String): InviteVerificationResult = withContext(Dispatchers.IO) {
        val used = preferences.getUsedInviteIds()
        val result = MeshQrCodec.verifyInvite(
            rawInput = rawText,
            crypto = crypto,
            usedInviteIds = used,
        )
        when (result) {
            is InviteVerificationResult.Valid -> {
                val token = result.token
                val safetyNumber = runCatching { crypto.computeSafetyNumber(token.pubKey) }
                    .getOrDefault("----- ----- ----- -----")
                val existing = peerDao.getPeerById(token.nodeId)
                peerDao.upsertPeer(
                    PeerEntity(
                        nodeId = token.nodeId,
                        displayName = token.name,
                        publicKeyB64 = token.pubKey,
                        safetyNumber = safetyNumber,
                        transport = existing?.transport ?: TransportKind.BLUETOOTH.name,
                        bluetoothAddress = existing?.bluetoothAddress,
                        wifiDirectAddress = existing?.wifiDirectAddress,
                        hostIpAddress = existing?.hostIpAddress,
                        rssi = existing?.rssi,
                        hopDistance = existing?.hopDistance ?: 1,
                        isConnected = existing?.isConnected ?: false,
                        hasInternetAccess = existing?.hasInternetAccess ?: false,
                        isVerified = true, // Trusted via signed expiring QR scan
                        lastSeenAt = System.currentTimeMillis(),
                    ),
                )
                preferences.updatePassphrase(token.passphrase)
                preferences.recordUsedInviteId(token.invId)
                appendLog("Trusted join complete: verified ${token.name} (${token.nodeId}) via QR")
                if (_radioState.value.permissionsGranted && _radioState.value.isMeshRunning) {
                    flushPendingRelays()
                }
            }
            is InviteVerificationResult.Expired -> {
                appendLog("Rejected expired QR invite (${result.expiredSecondsAgo}s past 2-min TTL)")
            }
            InviteVerificationResult.InvalidSignature -> {
                appendLog("Rejected QR invite with invalid ECDSA signature")
            }
            InviteVerificationResult.AlreadyUsed -> {
                appendLog("Rejected replayed QR invite token")
            }
            InviteVerificationResult.SelfInvite -> {
                appendLog("Ignored self-issued QR invite")
            }
            is InviteVerificationResult.Malformed -> {
                appendLog("Rejected malformed QR invite: ${result.reason}")
            }
        }
        result
    }

    suspend fun decodeQrFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > 1280 || boundsOpts.outHeight / sampleSize > 1280) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@runCatching null
            try {
                MeshQrCodec.decodeQrFromBitmap(bitmap)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    suspend fun setTrustedOnlyMesh(enabled: Boolean) {
        preferences.setTrustedOnlyMesh(enabled)
        appendLog(
            if (enabled) "Trusted-Only mode ON: blocking untrusted peers"
            else "Trusted-Only mode OFF: accepting all nearby peers",
        )
    }

    suspend fun updateProfilePicture(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val encoded = runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > 512 || boundsOpts.outHeight / sampleSize > 512) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@runCatching null

            try {
                val side = minOf(rawBitmap.width, rawBitmap.height)
                val xOffset = (rawBitmap.width - side) / 2
                val yOffset = (rawBitmap.height - side) / 2
                val cropped = Bitmap.createBitmap(rawBitmap, xOffset, yOffset, side, side)
                val scaled = Bitmap.createScaledBitmap(cropped, 128, 128, true)
                try {
                    var quality = 74
                    var b64 = ""
                    while (quality >= 30) {
                        val out = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        if (b64.length <= MeshPreferences.MAX_AVATAR_B64_CHARS) break
                        quality -= 12
                    }
                    b64.takeIf { it.length <= MeshPreferences.MAX_AVATAR_B64_CHARS }
                } finally {
                    if (scaled !== cropped) scaled.recycle()
                    if (cropped !== rawBitmap) cropped.recycle()
                }
            } finally {
                rawBitmap.recycle()
            }
        }.getOrNull() ?: return@withContext false

        preferences.updateAvatarB64(encoded)
        cachedAvatarB64 = encoded
        broadcastProfileUpdate()
        appendLog("Updated mesh profile picture (${encoded.length / 1024} KB)")
        true
    }

    suspend fun clearProfilePicture() = withContext(Dispatchers.IO) {
        preferences.updateAvatarB64("")
        cachedAvatarB64 = ""
        broadcastProfileUpdate()
        appendLog("Cleared mesh profile picture")
    }

    suspend fun updateDisplayName(name: String) = withContext(Dispatchers.IO) {
        preferences.updateCallsign(name)
        val clean = name.trim().take(24)
        if (clean.isNotEmpty()) {
            cachedCallsign = clean
            broadcastProfileUpdate()
            appendLog("Updated mesh username to '$clean'")
        }
    }

    /**
     * Broadcasts an encrypted PROFILE_UPDATE envelope so all trusted peers update this node's
     * visible display name and avatar across the mesh.
     */
    private suspend fun broadcastProfileUpdate() {
        val cfg = settings.first()
        val id = _identity.value
        val packetId = UUID.randomUUID().toString()
        val payload = ProfilePayload(
            displayName = cfg.callsign,
            avatarB64 = cfg.avatarB64,
        )
        val plainBytes = MeshPacketCodec.encodeProfile(payload).toByteArray(StandardCharsets.UTF_8)
        val channelKey = crypto.deriveChannelKey(cfg.channelPassphrase)
        val draft = MeshPacket(
            packetId = packetId,
            type = PacketType.PROFILE_UPDATE.name,
            senderNodeId = id.nodeId,
            senderName = cfg.callsign,
            senderPubKeyB64 = id.publicKeyB64,
            recipientNodeId = MeshPacket.BROADCAST_TARGET,
            ttl = cfg.maxRelayHops,
            hopCount = 0,
            relayPath = listOf(id.nodeId),
            timestamp = System.currentTimeMillis(),
            contentSha256 = crypto.sha256Hex(plainBytes),
        )
        val blob = crypto.encryptAesGcm(plainBytes, channelKey, draft.headerAad())
        val sealed = draft.copy(ivB64 = blob.ivB64, ciphertextB64 = blob.ciphertextB64)
        channelKey.fill(0)

        val sentCount = transmitPacket(sealed, targetNodeId = null)
        relayDao.insertIfAbsent(
            RelayPacketEntity(
                packetId = packetId,
                packetType = sealed.type,
                senderNodeId = id.nodeId,
                recipientNodeId = sealed.recipientNodeId,
                rawEnvelopeJson = MeshPacketCodec.encodePacket(sealed),
                ttlRemaining = sealed.ttl,
                hopCount = 0,
                requiresInternetBridge = false,
                isOwnPacket = true,
                isRelayed = sentCount > 0,
                receivedAt = sealed.timestamp,
                lastForwardedAt = if (sentCount > 0) System.currentTimeMillis() else null,
                forwardAttempts = if (sentCount > 0) 1 else 0,
            ),
        )
    }

    suspend fun runCryptoSelfTest(): CryptoSelfTestResult {
        val result = crypto.runSelfTest()
        _lastSelfTest.value = result
        appendLog(
            if (result.passed) "Crypto self-test PASSED (${result.elapsedMs} ms)"
            else "Crypto self-test FAILED: ${result.detail}",
        )
        return result
    }

    suspend fun clearThread(threadId: String) {
        messageDao.clearThread(threadId)
    }

    private suspend fun handleIncomingPacket(
        packet: MeshPacket,
        viaTransport: TransportKind,
        sourceAddress: String,
    ) {
        val myId = _identity.value.nodeId
        if (packet.senderNodeId == myId) return // Loop guard
        if (relayDao.hasSeenPacket(packet.packetId)) return

        val cfg = settings.first()
        val isBroadcast = packet.recipientNodeId == MeshPacket.BROADCAST_TARGET
        val isForMe = packet.recipientNodeId == myId
        val isGatewayPacket = packet.recipientNodeId == MeshPacket.GATEWAY_TARGET

        // Always update sender peer entry on HELLO or packet arrival.
        if (packet.senderPubKeyB64.isNotBlank()) {
            val existing = peerDao.getPeerById(packet.senderNodeId)
            val safetyNumber = runCatching { crypto.computeSafetyNumber(packet.senderPubKeyB64) }
                .getOrDefault("----- ----- ----- -----")
            val safeAvatar = packet.senderAvatarB64.takeIf { it.length <= MeshPreferences.MAX_AVATAR_B64_CHARS }
                ?: existing?.avatarB64.orEmpty()
            peerDao.upsertPeer(
                PeerEntity(
                    nodeId = packet.senderNodeId,
                    displayName = packet.senderName.ifBlank { packet.senderNodeId },
                    publicKeyB64 = packet.senderPubKeyB64,
                    safetyNumber = safetyNumber,
                    transport = mergeTransport(existing?.transport, viaTransport, packet.hopCount),
                    avatarB64 = safeAvatar.ifBlank { existing?.avatarB64.orEmpty() },
                    bluetoothAddress = if (viaTransport == TransportKind.BLUETOOTH) sourceAddress else existing?.bluetoothAddress,
                    hostIpAddress = if (viaTransport == TransportKind.WIFI_DIRECT) sourceAddress else existing?.hostIpAddress,
                    rssi = existing?.rssi,
                    hopDistance = maxOf(1, packet.hopCount + 1),
                    isConnected = packet.hopCount == 0,
                    hasInternetAccess = packet.hasInternetAccess || existing?.hasInternetAccess == true,
                    isVerified = existing?.isVerified ?: false,
                    lastSeenAt = System.currentTimeMillis(),
                ),
            )
        }

        val existingSender = peerDao.getPeerById(packet.senderNodeId)
        val senderIsTrusted = existingSender?.isVerified == true

        if (packet.type == PacketType.HELLO.name) {
            if (cfg.trustedOnlyMesh && !senderIsTrusted) {
                appendLog("Held untrusted HELLO from ${packet.senderName} — scan QR to trust")
            } else {
                appendLog("HELLO from ${packet.senderName} via ${viaTransport.label}")
                flushPendingRelays()
            }
            return
        }

        // Enforce Trusted-Only mesh gate: untrusted peers cannot inject or relay traffic.
        if (cfg.trustedOnlyMesh && !senderIsTrusted) {
            appendLog("Blocked packet from untrusted node ${packet.senderNodeId} (QR required)")
            return
        }

        // Persist packet in relay cache for deduplication and forwarding.
        val willRelay = cfg.autoRelayEnabled && packet.ttl > 1 && !isForMe
        relayDao.insertIfAbsent(
            RelayPacketEntity(
                packetId = packet.packetId,
                packetType = packet.type,
                senderNodeId = packet.senderNodeId,
                recipientNodeId = packet.recipientNodeId,
                rawEnvelopeJson = MeshPacketCodec.encodePacket(packet),
                ttlRemaining = packet.ttl - 1,
                hopCount = packet.hopCount + 1,
                requiresInternetBridge = packet.requiresInternetBridge,
                isOwnPacket = false,
                isRelayed = !willRelay,
            ),
        )

        // Decrypt and process payload if addressed to us or broadcast channel.
        if (isBroadcast || isForMe || (isGatewayPacket && connectivityMonitor.hasInternet.value)) {
            val decryptedBytes = decryptPacketPayload(packet, cfg.channelPassphrase)
            if (decryptedBytes != null) {
                when (packet.type) {
                    PacketType.PROFILE_UPDATE.name -> {
                        val profile = MeshPacketCodec.decodeProfile(String(decryptedBytes, StandardCharsets.UTF_8))
                        if (profile != null) {
                            val existingPeer = peerDao.getPeerById(packet.senderNodeId)
                            if (existingPeer != null) {
                                val safeAvatar = profile.avatarB64.takeIf { it.length <= MeshPreferences.MAX_AVATAR_B64_CHARS }.orEmpty()
                                peerDao.upsertPeer(
                                    existingPeer.copy(
                                        displayName = profile.displayName.trim().take(24).ifBlank { existingPeer.displayName },
                                        avatarB64 = safeAvatar,
                                        lastSeenAt = System.currentTimeMillis(),
                                    ),
                                )
                                appendLog("Updated profile for ${profile.displayName}")
                            }
                        }
                    }
                    PacketType.TEXT_BROADCAST.name,
                    PacketType.TEXT_DIRECT.name,
                    PacketType.BRIDGE_RELAY.name,
                    -> {
                        val body = String(decryptedBytes, StandardCharsets.UTF_8)
                        val threadId = if (isForMe) packet.senderNodeId else MeshPacket.BROADCAST_TARGET
                        messageDao.upsertMessage(
                            MessageEntity(
                                packetId = packet.packetId,
                                threadId = threadId,
                                senderNodeId = packet.senderNodeId,
                                senderName = packet.senderName,
                                recipientNodeId = packet.recipientNodeId,
                                body = body,
                                isOutgoing = false,
                                timestamp = packet.timestamp,
                                hopCount = packet.hopCount,
                                relayPathCsv = (packet.relayPath + myId).joinToString(","),
                                deliveryStatus = DeliveryStatus.DELIVERED.name,
                                transportUsed = if (packet.hopCount > 0) TransportKind.RELAY.name else viaTransport.name,
                                cipherSuite = packet.cipherSuite,
                                ivPreview = packet.ivB64.take(16),
                                ciphertextPreview = packet.ciphertextB64.take(36),
                                sha256Prefix = packet.contentSha256.take(12).uppercase(Locale.US),
                                requiresInternetBridge = packet.requiresInternetBridge,
                            ),
                        )
                        appendLog("Decrypted ${packet.type} from ${packet.senderName} (${packet.hopCount} hop)")
                    }
                    PacketType.FILE_META.name -> {
                        val meta = MeshPacketCodec.decodeFileMeta(String(decryptedBytes, StandardCharsets.UTF_8))
                        if (meta != null) {
                            incomingFileMeta[meta.transferId] = meta
                            incomingFileChunks.putIfAbsent(meta.transferId, ConcurrentHashMap())
                            fileDao.upsertTransfer(
                                FileTransferEntity(
                                    transferId = meta.transferId,
                                    fileName = MeshPacketCodec.sanitizeFileName(meta.fileName),
                                    mimeType = meta.mimeType,
                                    fileSize = meta.fileSize,
                                    sha256Digest = meta.fileSha256,
                                    localPath = "",
                                    direction = TransferDirection.INCOMING.name,
                                    peerNodeId = packet.senderNodeId,
                                    peerName = packet.senderName,
                                    totalChunks = meta.totalChunks,
                                    completedChunks = 0,
                                    hopCount = packet.hopCount,
                                    transportUsed = viaTransport.name,
                                    status = DeliveryStatus.RELAYING.name,
                                ),
                            )
                        }
                    }
                    PacketType.FILE_CHUNK.name -> {
                        val chunk = MeshPacketCodec.decodeFileChunk(String(decryptedBytes, StandardCharsets.UTF_8))
                        if (chunk != null) {
                            val map = incomingFileChunks.getOrPut(chunk.transferId) { ConcurrentHashMap() }
                            val raw = runCatching { Base64.decode(chunk.dataB64, Base64.NO_WRAP) }.getOrNull()
                            if (raw != null) {
                                map[chunk.chunkIndex] = raw
                                fileDao.updateProgress(chunk.transferId, map.size, DeliveryStatus.RELAYING.name)
                                tryAssembleIncomingFile(chunk.transferId)
                            }
                        }
                    }
                }
            }
        }

        // Multi-hop relay forwarding of opaque ciphertext.
        if (willRelay) {
            val forwardedPacket = packet.copy(
                ttl = packet.ttl - 1,
                hopCount = packet.hopCount + 1,
                relayPath = (packet.relayPath + myId).takeLast(10),
            )
            val count = transmitPacket(forwardedPacket, targetNodeId = if (isForMe) null else packet.recipientNodeId)
            if (count > 0) {
                relayDao.markForwarded(packet.packetId, true, System.currentTimeMillis())
                appendLog("Relayed packet ${packet.packetId.take(6)} (hop ${forwardedPacket.hopCount})")
            }
        }
    }

    private suspend fun tryAssembleIncomingFile(transferId: String) {
        val meta = incomingFileMeta[transferId] ?: return
        val chunks = incomingFileChunks[transferId] ?: return
        if (chunks.size < meta.totalChunks) return

        val output = ByteArrayOutputStream()
        for (idx in 0 until meta.totalChunks) {
            val part = chunks[idx] ?: return
            output.write(part)
        }
        val fullBytes = output.toByteArray()
        val digest = crypto.sha256Hex(fullBytes)
        if (!digest.equals(meta.fileSha256, ignoreCase = true)) {
            fileDao.updateProgress(transferId, chunks.size, DeliveryStatus.FAILED.name)
            appendLog("File SHA-256 mismatch for ${meta.fileName}")
            return
        }
        val safeName = MeshPacketCodec.sanitizeFileName(meta.fileName)
        val outFile = resolveSafeMeshFile("rx_${transferId.take(8)}_$safeName") ?: return
        outFile.writeBytes(fullBytes)

        val existing = fileDao.getTransferById(transferId)
        if (existing != null) {
            fileDao.upsertTransfer(
                existing.copy(
                    localPath = outFile.absolutePath,
                    completedChunks = meta.totalChunks,
                    status = DeliveryStatus.DELIVERED.name,
                ),
            )
        }
        incomingFileChunks.remove(transferId)
        incomingFileMeta.remove(transferId)
        appendLog("Verified & saved received file '$safeName'")
    }

    private fun decryptPacketPayload(packet: MeshPacket, channelPassphrase: String): ByteArray? {
        val aad = packet.headerAad()
        return if (packet.type == PacketType.TEXT_DIRECT.name) {
            runCatching {
                val key = crypto.derivePeerSessionKey(packet.senderPubKeyB64)
                val plain = crypto.decryptAesGcm(packet.ivB64, packet.ciphertextB64, key, aad)
                key.fill(0)
                plain
            }.getOrNull()
        } else {
            runCatching {
                val key = crypto.deriveChannelKey(channelPassphrase)
                val plain = crypto.decryptAesGcm(packet.ivB64, packet.ciphertextB64, key, aad)
                key.fill(0)
                plain
            }.getOrNull()
        }
    }

    private suspend fun transmitPacket(packet: MeshPacket, targetNodeId: String?): Int {
        var sent = 0
        if (targetNodeId != null &&
            targetNodeId != MeshPacket.BROADCAST_TARGET &&
            targetNodeId != MeshPacket.GATEWAY_TARGET
        ) {
            val targetPeer = peerDao.getPeerById(targetNodeId)
            if (targetPeer?.hostIpAddress != null && wifiDirectTransport.sendPacketToIp(targetPeer.hostIpAddress, packet)) {
                sent++
            }
            if (targetPeer?.bluetoothAddress != null && bluetoothTransport.sendPacketToAddress(targetPeer.bluetoothAddress, packet)) {
                sent++
            }
        }
        if (sent == 0) {
            sent += wifiDirectTransport.broadcastPacket(packet)
            sent += bluetoothTransport.broadcastPacket(packet)
        }
        _radioState.update {
            it.copy(
                activeLinksCount = bluetoothTransport.activeLinkCount() + wifiDirectTransport.activeLinkCount(),
            )
        }
        return sent
    }

    private suspend fun recordDiscoveredBtPeer(btPeer: DiscoveredBtPeer) {
        val idKey = "BT-${btPeer.address.replace(":", "").takeLast(8)}"
        val existing = peerDao.getPeerById(idKey)
        peerDao.upsertPeer(
            PeerEntity(
                nodeId = existing?.nodeId ?: idKey,
                displayName = existing?.displayName ?: btPeer.name,
                publicKeyB64 = existing?.publicKeyB64.orEmpty(),
                safetyNumber = existing?.safetyNumber ?: "Awaiting key exchange",
                transport = mergeTransport(existing?.transport, TransportKind.BLUETOOTH, 0),
                bluetoothAddress = btPeer.address,
                hostIpAddress = existing?.hostIpAddress,
                rssi = btPeer.rssi,
                hopDistance = 1,
                isConnected = true,
                hasInternetAccess = existing?.hasInternetAccess ?: false,
                isVerified = existing?.isVerified ?: false,
                lastSeenAt = btPeer.lastSeenAt,
            ),
        )
    }

    private suspend fun recordDiscoveredWifiPeer(wifiPeer: DiscoveredWifiPeer) {
        val idKey = "WD-${wifiPeer.deviceAddress.replace(":", "").takeLast(8)}"
        val existing = peerDao.getPeerById(idKey)
        peerDao.upsertPeer(
            PeerEntity(
                nodeId = existing?.nodeId ?: idKey,
                displayName = existing?.displayName ?: wifiPeer.deviceName,
                publicKeyB64 = existing?.publicKeyB64.orEmpty(),
                safetyNumber = existing?.safetyNumber ?: "Awaiting key exchange",
                transport = mergeTransport(existing?.transport, TransportKind.WIFI_DIRECT, 0),
                bluetoothAddress = existing?.bluetoothAddress,
                wifiDirectAddress = wifiPeer.deviceAddress,
                hostIpAddress = existing?.hostIpAddress,
                rssi = existing?.rssi,
                hopDistance = 1,
                isConnected = wifiPeer.status == android.net.wifi.p2p.WifiP2pDevice.CONNECTED,
                hasInternetAccess = existing?.hasInternetAccess ?: false,
                isVerified = existing?.isVerified ?: false,
                lastSeenAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun mergeTransport(existing: String?, incoming: TransportKind, hopCount: Int): String {
        if (hopCount > 0) return TransportKind.RELAY.name
        if (existing == null) return incoming.name
        if (existing == TransportKind.BOTH.name) return existing
        if (existing != incoming.name && existing != TransportKind.RELAY.name) {
            return TransportKind.BOTH.name
        }
        return incoming.name
    }

    private fun resolveSafeMeshFile(fileName: String): File? {
        val baseCanonical = meshFilesDir.canonicalPath + File.separator
        val candidate = File(meshFilesDir, MeshPacketCodec.sanitizeFileName(fileName))
        return if (candidate.canonicalPath.startsWith(baseCanonical)) candidate else null
    }

    private fun resolveSafeExistingFile(path: String): File? {
        if (path.isBlank()) return null
        val baseCanonical = meshFilesDir.canonicalPath + File.separator
        val candidate = File(path)
        return if (candidate.canonicalPath.startsWith(baseCanonical)) candidate else null
    }

    private fun appendLog(message: String) {
        _radioState.update { state ->
            val next = (listOf(MeshLogEntry(message = message)) + state.logs).take(30)
            state.copy(logs = next)
        }
    }

    fun shutdown() {
        bluetoothTransport.stop()
        wifiDirectTransport.stop()
        connectivityMonitor.stop()
    }

    companion object {
        private const val MAX_FILE_BYTES = 10L * 1024L * 1024L
    }
}
