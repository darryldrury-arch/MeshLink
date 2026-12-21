package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY isConnected DESC, lastSeenAt DESC")
    fun observeAllPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getPeerById(nodeId: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: PeerEntity)

    @Query("UPDATE peers SET isVerified = :verified WHERE nodeId = :nodeId")
    suspend fun setPeerVerified(nodeId: String, verified: Boolean)

    @Query("UPDATE peers SET isConnected = :connected, lastSeenAt = :timestamp WHERE nodeId = :nodeId")
    suspend fun updateConnectionState(nodeId: String, connected: Boolean, timestamp: Long)

    @Query("UPDATE peers SET isConnected = 0")
    suspend fun markAllDisconnected()

    @Query("DELETE FROM peers WHERE nodeId = :nodeId")
    suspend fun deletePeer(nodeId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY timestamp ASC")
    fun observeMessagesForThread(threadId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    fun observeAllMessages(): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("UPDATE messages SET deliveryStatus = :status, hopCount = :hopCount, relayPathCsv = :relayPathCsv WHERE packetId = :packetId")
    suspend fun updateDeliveryState(
        packetId: String,
        status: String,
        hopCount: Int,
        relayPathCsv: String,
    )

    @Query("UPDATE messages SET deliveryStatus = :status WHERE packetId = :packetId")
    suspend fun updateStatus(packetId: String, status: String)

    @Query("DELETE FROM messages WHERE threadId = :threadId")
    suspend fun clearThread(threadId: String)
}

@Dao
interface FileTransferDao {
    @Query("SELECT * FROM file_transfers ORDER BY timestamp DESC")
    fun observeAllTransfers(): Flow<List<FileTransferEntity>>

    @Query("SELECT * FROM file_transfers WHERE transferId = :transferId LIMIT 1")
    suspend fun getTransferById(transferId: String): FileTransferEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(transfer: FileTransferEntity)

    @Query("UPDATE file_transfers SET completedChunks = :completedChunks, status = :status WHERE transferId = :transferId")
    suspend fun updateProgress(transferId: String, completedChunks: Int, status: String)

    @Query("DELETE FROM file_transfers WHERE transferId = :transferId")
    suspend fun deleteTransfer(transferId: String)
}

@Dao
interface RelayPacketDao {
    @Query("SELECT * FROM relay_packets ORDER BY receivedAt DESC")
    fun observeAllPackets(): Flow<List<RelayPacketEntity>>

    @Query("SELECT * FROM relay_packets WHERE isRelayed = 0 AND ttlRemaining > 0 ORDER BY receivedAt ASC")
    suspend fun getPendingPacketsToRelay(): List<RelayPacketEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM relay_packets WHERE packetId = :packetId)")
    suspend fun hasSeenPacket(packetId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(packet: RelayPacketEntity): Long

    @Query("UPDATE relay_packets SET isRelayed = :isRelayed, lastForwardedAt = :timestamp, forwardAttempts = forwardAttempts + 1 WHERE packetId = :packetId")
    suspend fun markForwarded(packetId: String, isRelayed: Boolean, timestamp: Long)

    @Query("DELETE FROM relay_packets WHERE packetId = :packetId")
    suspend fun deletePacket(packetId: String)

    @Query("DELETE FROM relay_packets WHERE receivedAt < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}
