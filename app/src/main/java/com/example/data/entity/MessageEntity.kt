package com.example.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderId: String,
    val senderName: String,
    val recipientId: String,
    val text: String,
    val ciphertext: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val isEncrypted: Boolean = true
)
