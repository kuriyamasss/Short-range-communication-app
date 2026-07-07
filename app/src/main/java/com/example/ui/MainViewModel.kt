package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.SecureDatabase
import com.example.data.entity.MessageEntity
import com.example.data.entity.TransferEntity
import com.example.network.P2PEngine
import com.example.network.P2PPeer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = SecureDatabase.getDatabase(application)
    private val dao = database.secureDao()

    val p2pEngine = P2PEngine(application)

    // Flows from DB
    val messageList: StateFlow<List<MessageEntity>> = dao.getAllMessagesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transferList: StateFlow<List<TransferEntity>> = dao.getAllTransfersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active connection state flows
    val discoveredPeers = p2pEngine.discoveredPeers
    val connectedPeer = p2pEngine.connectedPeer
    val isSearching = p2pEngine.isSearching
    val cryptoLogs = p2pEngine.cryptoLogs

    // E2EE visualizer state
    private val _lastPlaintext = MutableStateFlow("")
    val lastPlaintext: StateFlow<String> = _lastPlaintext.asStateFlow()

    private val _lastCiphertext = MutableStateFlow("")
    val lastCiphertext: StateFlow<String> = _lastCiphertext.asStateFlow()

    private val _lastIv = MutableStateFlow("")
    val lastIv: StateFlow<String> = _lastIv.asStateFlow()

    init {
        // Wire up engine callbacks to DB persistence
        p2pEngine.onMessageReceived = { text, ciphertext, isOutgoing ->
            saveMessageToDb(text, ciphertext, isOutgoing)
        }

        p2pEngine.onFileTransferProgress = { fileName, bytesTransferred, fileSize, status, direction ->
            saveOrUpdateFileTransfer(fileName, bytesTransferred, fileSize, status, direction)
        }
    }

    fun startDiscovery() {
        p2pEngine.startDiscovery()
    }

    fun stopDiscovery() {
        p2pEngine.stopDiscovery()
    }

    fun connectPeer(peer: P2PPeer) {
        p2pEngine.connectToPeer(peer)
    }

    fun disconnect() {
        p2pEngine.disconnectCurrent()
    }

    fun sendChatMessage(text: String) {
        if (text.isBlank()) return
        p2pEngine.sendMessage(text)
    }

    fun sendFileTransfer(fileName: String, fileSize: Long) {
        p2pEngine.sendFile(fileName, fileSize)
    }

    fun changeLocalName(newName: String) {
        if (newName.isNotBlank()) {
            p2pEngine.localName = newName
            p2pEngine.logCrypto("Local device name updated to: $newName")
        }
    }

    private fun saveMessageToDb(text: String, ciphertext: String, isOutgoing: Boolean) {
        viewModelScope.launch {
            val peer = connectedPeer.value ?: return@launch
            val message = MessageEntity(
                senderId = if (isOutgoing) p2pEngine.localId else peer.id,
                senderName = if (isOutgoing) p2pEngine.localName else peer.name,
                recipientId = if (isOutgoing) peer.id else p2pEngine.localId,
                text = text,
                ciphertext = ciphertext,
                timestamp = System.currentTimeMillis(),
                isOutgoing = isOutgoing
            )
            dao.insertMessage(message)

            // Update E2EE visualizer state
            _lastPlaintext.value = text
            _lastCiphertext.value = ciphertext
            _lastIv.value = "12-Byte Secure IV"
        }
    }

    private fun saveOrUpdateFileTransfer(
        fileName: String,
        bytesTransferred: Long,
        fileSize: Long,
        status: String,
        direction: String
    ) {
        viewModelScope.launch {
            val peer = connectedPeer.value ?: return@launch
            // Query for any existing transfer with same name and peer
            val allTransfers = transferList.value
            val existing = allTransfers.firstOrNull {
                it.fileName == fileName && it.peerId == peer.id && it.direction == direction && it.status == "TRANSFERRING"
            }

            if (existing != null) {
                val updated = existing.copy(
                    bytesTransferred = bytesTransferred,
                    status = status,
                    timestamp = System.currentTimeMillis()
                )
                dao.updateTransfer(updated)
            } else {
                val newTransfer = TransferEntity(
                    fileName = fileName,
                    fileSize = fileSize,
                    bytesTransferred = bytesTransferred,
                    direction = direction,
                    peerId = peer.id,
                    peerName = peer.name,
                    status = status,
                    timestamp = System.currentTimeMillis()
                )
                dao.insertTransfer(newTransfer)
            }
        }
    }
}
