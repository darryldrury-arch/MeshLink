package com.example.mesh

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.nio.charset.StandardCharsets

enum class PacketType {
    HELLO,
    PROFILE_UPDATE,
    TEXT_DIRECT,
    TEXT_BROADCAST,
    FILE_META,
    FILE_CHUNK,
    FILE_ACK,
    DELIVERY_ACK,
    BRIDGE_RELAY,
}

enum class TransportKind(val label: String) {
    BLUETOOTH("Bluetooth"),
    WIFI_DIRECT("Wi-Fi Direct"),
    BOTH("BT + Wi-Fi Direct"),
    RELAY("Multi-Hop Relay"),
}

enum class DeliveryStatus(val label: String) {
    QUEUED("Queued"),
    RELAYING("Relaying"),
    SENT("Sent"),
    DELIVERED("Delivered"),
    FAILED("Failed"),
}

enum class TransferDirection {
    OUTGOING,
    INCOMING,
}

/**
 * Wire-format mesh packet envelope transmitted over Bluetooth RFCOMM and Wi-Fi Direct TCP sockets.
 * Intermediate relay nodes inspect only routing metadata and never gain access to encrypted payloads.
 */
@JsonClass(generateAdapter = true)
data class MeshPacket(
    val packetId: String,
    val type: String,
    val senderNodeId: String,
    val senderName: String,
    val senderPubKeyB64: String,
    val senderAvatarB64: String = "",
    val recipientNodeId: String, // "*" for broadcast, "GATEWAY" for internet bridge, or target nodeId
    val ttl: Int = MAX_TTL,
    val hopCount: Int = 0,
    val relayPath: List<String> = emptyList(),
    val requiresInternetBridge: Boolean = false,
    val hasInternetAccess: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val ivB64: String = "",
    val ciphertextB64: String = "",
    val contentSha256: String = "",
    val cipherSuite: String = "AES-256-GCM",
) {
    /**
     * Associated Authenticated Data (AAD) bound to AES-GCM tag to block header tampering in transit.
     */
    fun headerAad(): ByteArray {
        val canonical = "$packetId|$type|$senderNodeId|$recipientNodeId|$requiresInternetBridge"
        return canonical.toByteArray(StandardCharsets.UTF_8)
    }

    companion object {
        const val BROADCAST_TARGET = "*"
        const val GATEWAY_TARGET = "GATEWAY"
        const val MAX_TTL = 5
        const val MAX_PACKET_BYTES = 256 * 1024 // 256 KB hard wire guard
    }
}

@JsonClass(generateAdapter = true)
data class FileMetaPayload(
    val transferId: String,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val totalChunks: Int,
    val fileSha256: String,
)

@JsonClass(generateAdapter = true)
data class FileChunkPayload(
    val transferId: String,
    val chunkIndex: Int,
    val totalChunks: Int,
    val dataB64: String,
)

@JsonClass(generateAdapter = true)
data class AckPayload(
    val ackPacketId: String,
    val receiverNodeId: String,
    val relayedViaBridge: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class ProfilePayload(
    val displayName: String,
    val avatarB64: String = "",
)

object MeshPacketCodec {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val packetAdapter = moshi.adapter(MeshPacket::class.java)
    private val fileMetaAdapter = moshi.adapter(FileMetaPayload::class.java)
    private val fileChunkAdapter = moshi.adapter(FileChunkPayload::class.java)
    private val ackAdapter = moshi.adapter(AckPayload::class.java)
    private val profileAdapter = moshi.adapter(ProfilePayload::class.java)

    fun encodePacket(packet: MeshPacket): String = packetAdapter.toJson(packet)

    fun decodePacket(json: String): MeshPacket? {
        if (json.length > MeshPacket.MAX_PACKET_BYTES) return null
        return runCatching { packetAdapter.fromJson(json) }.getOrNull()
    }

    fun encodeFileMeta(meta: FileMetaPayload): String = fileMetaAdapter.toJson(meta)
    fun decodeFileMeta(json: String): FileMetaPayload? =
        runCatching { fileMetaAdapter.fromJson(json) }.getOrNull()

    fun encodeFileChunk(chunk: FileChunkPayload): String = fileChunkAdapter.toJson(chunk)
    fun decodeFileChunk(json: String): FileChunkPayload? =
        runCatching { fileChunkAdapter.fromJson(json) }.getOrNull()

    fun encodeAck(ack: AckPayload): String = ackAdapter.toJson(ack)
    fun decodeAck(json: String): AckPayload? =
        runCatching { ackAdapter.fromJson(json) }.getOrNull()

    fun encodeProfile(profile: ProfilePayload): String = profileAdapter.toJson(profile)
    fun decodeProfile(json: String): ProfilePayload? =
        runCatching { profileAdapter.fromJson(json) }.getOrNull()

    /**
     * Prevents directory traversal or invalid filesystem characters in incoming peer filenames.
     */
    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
            .replace("..", "_")
            .trim()
        return base.ifEmpty { "mesh_file_${System.currentTimeMillis()}" }.take(96)
    }
}
