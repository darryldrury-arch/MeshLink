package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val nodeId: String,
    val displayName: String,
    val publicKeyB64: String,
    val safetyNumber: String,
    val transport: String, // BLUETOOTH, WIFI_DIRECT, BOTH, RELAY
    val avatarB64: String = "",
    val bluetoothAddress: String? = null,
    val wifiDirectAddress: String? = null,
    val hostIpAddress: String? = null,
    val rssi: Int? = null,
    val hopDistance: Int = 1,
    val isConnected: Boolean = false,
    val hasInternetAccess: Boolean = false,
    val isVerified: Boolean = false,
    val lastSeenAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val packetId: String,
    val threadId: String, // "*" for broadcast channel, or remote nodeId for direct DM
    val senderNodeId: String,
    val senderName: String,
    val recipientNodeId: String,
    val body: String,
    val isOutgoing: Boolean,
    val timestamp: Long,
    val hopCount: Int = 0,
    val relayPathCsv: String = "",
    val deliveryStatus: String, // QUEUED, RELAYING, SENT, DELIVERED, FAILED
    val transportUsed: String = "BLUETOOTH",
    val cipherSuite: String = "AES-256-GCM",
    val ivPreview: String = "",
    val ciphertextPreview: String = "",
    val sha256Prefix: String = "",
    val requiresInternetBridge: Boolean = false,
)

@Entity(tableName = "file_transfers")
data class FileTransferEntity(
    @PrimaryKey val transferId: String,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val sha256Digest: String,
    val localPath: String, // Strictly confined inside app filesDir/mesh_files/
    val direction: String, // OUTGOING, INCOMING
    val peerNodeId: String,
    val peerName: String,
    val totalChunks: Int,
    val completedChunks: Int,
    val hopCount: Int = 0,
    val transportUsed: String = "WIFI_DIRECT",
    val status: String, // QUEUED, RELAYING, SENT, DELIVERED, FAILED
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "relay_packets")
data class RelayPacketEntity(
    @PrimaryKey val packetId: String,
    val packetType: String,
    val senderNodeId: String,
    val recipientNodeId: String,
    val rawEnvelopeJson: String,
    val ttlRemaining: Int,
    val hopCount: Int,
    val requiresInternetBridge: Boolean,
    val isOwnPacket: Boolean,
    val isRelayed: Boolean,
    val receivedAt: Long = System.currentTimeMillis(),
    val lastForwardedAt: Long? = null,
    val forwardAttempts: Int = 0,
)
