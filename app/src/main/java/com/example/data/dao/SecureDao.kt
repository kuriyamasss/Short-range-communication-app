package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.entity.MessageEntity
import com.example.data.entity.TransferEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SecureDao {
    // Message Queries
    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    fun getAllMessagesFlow(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE (senderId = :peerId) OR (recipientId = :peerId) ORDER BY timestamp ASC")
    fun getMessagesWithPeerFlow(peerId: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    // File Transfer Queries
    @Query("SELECT * FROM file_transfers ORDER BY timestamp DESC")
    fun getAllTransfersFlow(): Flow<List<TransferEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfer(transfer: TransferEntity): Long

    @Update
    suspend fun updateTransfer(transfer: TransferEntity)

    @Query("SELECT * FROM file_transfers WHERE id = :transferId LIMIT 1")
    suspend fun getTransferById(transferId: Long): TransferEntity?
}
