package com.example.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "file_transfers")
data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileSize: Long,
    val bytesTransferred: Long,
    val direction: String, // "INCOMING" or "OUTGOING"
    val peerId: String,
    val peerName: String,
    val status: String, // "PENDING", "TRANSFERRING", "COMPLETED", "FAILED"
    val timestamp: Long
)
