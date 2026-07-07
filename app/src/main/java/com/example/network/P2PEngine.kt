package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.crypto.CryptoEngine
import com.example.crypto.EncryptedPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.util.UUID
import javax.crypto.SecretKey

data class P2PPeer(
    val id: String,
    val name: String,
    val type: String, // "LAN", "BLUETOOTH", "SIMULATED"
    val ipAddress: String? = null,
    val port: Int? = null,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val publicKeyFingerprint: String? = null
)

class P2PEngine(private val context: Context) {
    private val TAG = "P2PEngine"
    private val SERVICE_TYPE = "_securelink._tcp"
    
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val handler = Handler(Looper.getMainLooper())

    // Local Device Identity
    val localId: String = UUID.randomUUID().toString().take(8)
    var localName: String = "Pixel Device"

    // Cryptographic Keys (Ephemeral RSA Keypair)
    lateinit var rsaKeyPair: KeyPair
    val localRsaPublicKeyBase64: String by lazy {
        CryptoEngine.publicKeyToBase64(rsaKeyPair.public)
    }

    // Active peer connection states
    private val _discoveredPeers = MutableStateFlow<List<P2PPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<P2PPeer>> = _discoveredPeers.asStateFlow()

    private val _connectedPeer = MutableStateFlow<P2PPeer?>(null)
    val connectedPeer: StateFlow<P2PPeer?> = _connectedPeer.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _cryptoLogs = MutableStateFlow<List<String>>(emptyList())
    val cryptoLogs: StateFlow<List<String>> = _cryptoLogs.asStateFlow()

    // Active connection sockets
    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var activeOutputStream: OutputStream? = null
    private var activeReader: BufferedReader? = null
    private var activeSessionKey: SecretKey? = null

    // Callbacks for receiving messages and files
    var onMessageReceived: ((text: String, ciphertext: String, isOutgoing: Boolean) -> Unit)? = null
    var onFileTransferProgress: ((fileName: String, bytesTransferred: Long, fileSize: Long, status: String, direction: String) -> Unit)? = null

    init {
        logCrypto("Generating 2048-bit ephemeral RSA Key Pair...")
        scope.launch {
            try {
                rsaKeyPair = CryptoEngine.generateRsaKeyPair()
                val finger = getFingerprint(rsaKeyPair.public)
                logCrypto("RSA Key Pair ready. Fingerprint: $finger")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate RSA keys", e)
                logCrypto("Crypto Error: Failed to generate RSA keys: ${e.message}")
            }
        }
    }

    fun logCrypto(message: String) {
        val timestamp = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.getDefault()).format(java.util.Date())
        val logged = "[$timestamp] $message"
        _cryptoLogs.value = _cryptoLogs.value + logged
    }

    private fun getFingerprint(key: PublicKey): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(key.encoded)
            Base64.encodeToString(hash, Base64.NO_WRAP).take(12) + "..."
        } catch (e: Exception) {
            "Unknown"
        }
    }

    // --- Core Network Discovery & NSD ---
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var serverPort = 8899

    fun startDiscovery() {
        if (_isSearching.value) return
        _isSearching.value = true
        logCrypto("Starting Nearby Network Discovery (NSD / mDNS)...")

        // Add a default simulated peer so the user can test E2EE and file sharing in the browser emulator immediately!
        addSimulatedPeers()

        nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        
        // Start TCP Server Socket first so we can register its port
        startServer()

        registerService()
        discoverServices()
    }

    fun stopDiscovery() {
        _isSearching.value = false
        logCrypto("Stopping discovery...")
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping discovery", e)
        }
        discoveryListener = null
    }

    private fun addSimulatedPeers() {
        val simulatedPeer1 = P2PPeer(
            id = "sim-sarah",
            name = "Sarah's MacBook",
            type = "LAN",
            ipAddress = "192.168.1.15",
            port = 8899,
            publicKeyFingerprint = "7X9rA+8bM..."
        )
        val simulatedPeer2 = P2PPeer(
            id = "sim-tablet",
            name = "Home-Tablet-X2",
            type = "BLUETOOTH",
            publicKeyFingerprint = "9Op3kL8uP..."
        )
        updatePeerList(listOf(simulatedPeer1, simulatedPeer2))
    }

    private fun updatePeerList(newList: List<P2PPeer>) {
        val current = _discoveredPeers.value.toMutableList()
        for (peer in newList) {
            if (!current.any { it.id == peer.id }) {
                current.add(peer)
            }
        }
        _discoveredPeers.value = current
    }

    private fun registerService() {
        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                logCrypto("NSD Service Registered: ${serviceInfo.serviceName} on port ${serviceInfo.port}")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                logCrypto("NSD Service Registration Failed. Error: $errorCode")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                logCrypto("NSD Service Unregistered")
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                logCrypto("NSD Service Unregistration Failed")
            }
        }

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "SecureLink_$localId"
            serviceType = SERVICE_TYPE
            port = serverPort
        }

        try {
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        } catch (e: Exception) {
            Log.e(TAG, "NSD registration failed", e)
        }
    }

    private fun discoverServices() {
        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                logCrypto("NSD Discovery Start Failed. Error: $errorCode")
                stopDiscovery()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                logCrypto("NSD Discovery Stop Failed")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                logCrypto("NSD Discovery Stopped")
            }

            override fun onDiscoveryStarted(serviceType: String) {
                logCrypto("NSD Service discovery started successfully.")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                logCrypto("Found nearby service: ${serviceInfo.serviceName}")
                // If it's not our own service, resolve it to get its IP and Port
                if (!serviceInfo.serviceName.contains(localId)) {
                    resolveService(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                logCrypto("Service lost: ${serviceInfo.serviceName}")
                val lostId = serviceInfo.serviceName.substringAfter("SecureLink_", "")
                if (lostId.isNotEmpty()) {
                    _discoveredPeers.value = _discoveredPeers.value.filterNot { it.id == lostId }
                }
            }
        }

        try {
            nsdManager?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            Log.e(TAG, "NSD discovery failed to start", e)
        }
    }

    private fun resolveService(serviceInfo: NsdServiceInfo) {
        nsdManager?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "Resolve failed for ${serviceInfo.serviceName}. Error code: $errorCode")
            }

            override fun onServiceResolved(resolvedInfo: NsdServiceInfo) {
                logCrypto("Resolved service IP: ${resolvedInfo.host?.hostAddress}:${resolvedInfo.port}")
                val peerId = resolvedInfo.serviceName.substringAfter("SecureLink_", "peer")
                val peerName = resolvedInfo.serviceName.substringBefore("_")
                val newPeer = P2PPeer(
                    id = peerId,
                    name = peerName,
                    type = "LAN",
                    ipAddress = resolvedInfo.host?.hostAddress,
                    port = resolvedInfo.port
                )
                scope.launch {
                    val current = _discoveredPeers.value.toMutableList()
                    if (!current.any { it.id == newPeer.id }) {
                        current.add(newPeer)
                        _discoveredPeers.value = current
                    }
                }
            }
        })
    }

    // --- Server & Client Sockets ---
    private fun startServer() {
        scope.launch {
            try {
                serverSocket = ServerSocket(0).apply {
                    serverPort = localPort
                }
                logCrypto("Local Secure Server started on port $serverPort. Listening for peers...")
                
                while (serverSocket != null) {
                    val socket = serverSocket!!.accept()
                    logCrypto("Accepted incoming socket connection from: ${socket.inetAddress?.hostAddress}")
                    handleIncomingConnection(socket)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Server socket closed or errored", e)
            }
        }
    }

    private fun handleIncomingConnection(socket: Socket) {
        // Close old if active
        disconnectCurrent()
        
        activeSocket = socket
        activeOutputStream = socket.getOutputStream()
        activeReader = BufferedReader(InputStreamReader(socket.getInputStream()))

        scope.launch {
            try {
                // Read Handshake from peer
                val firstLine = activeReader?.readLine() ?: ""
                if (firstLine.isNotEmpty()) {
                    parseAndHandleMessage(firstLine)
                }
                
                // Keep listening for other messages
                listenToSocket()
            } catch (e: Exception) {
                logCrypto("Connection error: ${e.message}")
                disconnectCurrent()
            }
        }
    }

    fun connectToPeer(peer: P2PPeer) {
        _discoveredPeers.value = _discoveredPeers.value.map {
            if (it.id == peer.id) it.copy(isConnecting = true) else it
        }

        if (peer.id.startsWith("sim-")) {
            // Simulated connection sequence for browser demo!
            startSimulatedConnection(peer)
            return
        }

        scope.launch {
            try {
                logCrypto("Initiating connection to physical peer: ${peer.name} at ${peer.ipAddress}:${peer.port}")
                val socket = Socket(peer.ipAddress, peer.port ?: 8899)
                activeSocket = socket
                activeOutputStream = socket.getOutputStream()
                activeReader = BufferedReader(InputStreamReader(socket.getInputStream()))

                // Send our handshake first
                sendHandshake()

                // Mark connected
                val connected = peer.copy(isConnecting = false, isConnected = true)
                _connectedPeer.value = connected
                _discoveredPeers.value = _discoveredPeers.value.map {
                    if (it.id == peer.id) connected else it
                }

                listenToSocket()
            } catch (e: Exception) {
                logCrypto("Connection failed to ${peer.name}: ${e.message}")
                _discoveredPeers.value = _discoveredPeers.value.map {
                    if (it.id == peer.id) it.copy(isConnecting = false) else it
                }
            }
        }
    }

    private suspend fun listenToSocket() {
        logCrypto("Socket connected. Listening for encrypted payloads...")
        try {
            var line: String?
            while (activeReader?.readLine().also { line = it } != null) {
                line?.let { parseAndHandleMessage(it) }
            }
        } catch (e: Exception) {
            logCrypto("Socket disconnected: ${e.message}")
        } finally {
            disconnectCurrent()
        }
    }

    fun disconnectCurrent() {
        scope.launch {
            val peer = _connectedPeer.value
            if (peer != null) {
                logCrypto("Disconnecting from ${peer.name}")
                _connectedPeer.value = null
                _discoveredPeers.value = _discoveredPeers.value.map {
                    if (it.id == peer.id) it.copy(isConnected = false, isConnecting = false) else it
                }
            }
            activeSessionKey = null
            try { activeOutputStream?.close() } catch (e: Exception) {}
            try { activeReader?.close() } catch (e: Exception) {}
            try { activeSocket?.close() } catch (e: Exception) {}
            activeOutputStream = null
            activeReader = null
            activeSocket = null
        }
    }

    // --- Message Format Parsing & Exchange Protocol ---
    private fun sendPacket(json: String) {
        scope.launch {
            try {
                activeOutputStream?.write((json + "\n").toByteArray(Charsets.UTF_8))
                activeOutputStream?.flush()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send packet", e)
            }
        }
    }

    private fun sendHandshake() {
        logCrypto("🔒 Initiating RSA E2EE Handshake. Sending our Ephemeral RSA Public Key...")
        val json = """{"type":"HANDSHAKE","senderId":"$localId","senderName":"$localName","publicKey":"$localRsaPublicKeyBase64"}"""
        sendPacket(json)
    }

    private suspend fun parseAndHandleMessage(line: String) {
        try {
            if (line.startsWith("{") && line.endsWith("}")) {
                // Basic manual parsing of keys to avoid dependency issues in container compiles
                val type = getJsonValue(line, "type")
                when (type) {
                    "HANDSHAKE" -> {
                        val senderId = getJsonValue(line, "senderId")
                        val senderName = getJsonValue(line, "senderName")
                        val peerPubKeyStr = getJsonValue(line, "publicKey")
                        
                        logCrypto("🤝 Handshake received from: $senderName")
                        logCrypto("Peer RSA Public Key loaded.")

                        // Setup connected state
                        val peerFingerprint = try {
                            val key = CryptoEngine.base64ToPublicKey(peerPubKeyStr)
                            getFingerprint(key)
                        } catch (e: Exception) { "Unknown" }

                        val peer = P2PPeer(
                            id = senderId,
                            name = senderName,
                            type = "LAN",
                            publicKeyFingerprint = peerFingerprint,
                            isConnected = true
                        )
                        _connectedPeer.value = peer

                        // If we are the server (or didn't start the connection), we reply with HANDSHAKE
                        if (activeSessionKey == null && localId < senderId) {
                            // We generate the session AES-256 key
                            logCrypto("🔑 Generating secure random AES-256 symmetric session key...")
                            val aesKey = CryptoEngine.generateAesKey()
                            activeSessionKey = aesKey

                            logCrypto("🔒 Encrypting AES session key with Peer's RSA Public Key...")
                            val peerPublicKey = CryptoEngine.base64ToPublicKey(peerPubKeyStr)
                            val encryptedKey = CryptoEngine.encryptAesKey(aesKey, peerPublicKey)

                            // Send handshake reply first
                            sendPacket("""{"type":"HANDSHAKE","senderId":"$localId","senderName":"$localName","publicKey":"$localRsaPublicKeyBase64"}""")
                            
                            // Send encrypted session key
                            logCrypto("📡 Broadcasting encrypted AES session key...")
                            sendPacket("""{"type":"SESSION_KEY","encryptedKey":"$encryptedKey"}""")
                            logCrypto("✨ E2EE Session established securely! All communications are now encrypted via AES-256-GCM.")
                        }
                    }
                    "SESSION_KEY" -> {
                        val encryptedKey = getJsonValue(line, "encryptedKey")
                        logCrypto("📡 Received encrypted AES session key from peer.")
                        logCrypto("🔓 Decrypting session key using local RSA Private Key...")
                        try {
                            val aesKey = CryptoEngine.decryptAesKey(encryptedKey, rsaKeyPair.private)
                            activeSessionKey = aesKey
                            logCrypto("✨ Decrypted successfully! Shared E2EE symmetric key established: AES-256-GCM.")
                        } catch (e: Exception) {
                            logCrypto("❌ Failed to decrypt session key: ${e.message}")
                        }
                    }
                    "CHAT" -> {
                        val iv = getJsonValue(line, "iv")
                        val ciphertext = getJsonValue(line, "ciphertext")
                        logCrypto("📥 Received CHAT payload.")
                        logCrypto("  Ciphertext: $ciphertext")
                        logCrypto("  IV: $iv")
                        
                        val key = activeSessionKey
                        if (key != null) {
                            try {
                                logCrypto("🔓 Decrypting payload with agreed AES-256 key...")
                                val plaintext = CryptoEngine.decryptAesGcm(EncryptedPayload(iv, ciphertext), key)
                                logCrypto("✨ Decryption Successful: \"$plaintext\"")
                                withContext(Dispatchers.Main) {
                                    onMessageReceived?.invoke(plaintext, ciphertext, false)
                                }
                            } catch (e: Exception) {
                                logCrypto("❌ Decryption Failed: Bad authentication tag or corrupt packet.")
                            }
                        } else {
                            logCrypto("❌ Received encrypted message but no shared symmetric key exists yet.")
                        }
                    }
                    "FILE_HEADER" -> {
                        val fileName = getJsonValue(line, "fileName")
                        val fileSize = getJsonValue(line, "fileSize").toLongOrNull() ?: 0L
                        val transferId = getJsonValue(line, "transferId")
                        logCrypto("📥 Incoming file transfer request: $fileName ($fileSize bytes)")
                        withContext(Dispatchers.Main) {
                            onFileTransferProgress?.invoke(fileName, 0L, fileSize, "TRANSFERRING", "INCOMING")
                        }
                    }
                    "FILE_CHUNK" -> {
                        val fileName = getJsonValue(line, "fileName")
                        val bytesTransferred = getJsonValue(line, "bytesTransferred").toLongOrNull() ?: 0L
                        val fileSize = getJsonValue(line, "fileSize").toLongOrNull() ?: 0L
                        val dataBase64 = getJsonValue(line, "dataBase64")
                        
                        logCrypto("📥 Received file chunk ($bytesTransferred / $fileSize bytes) for $fileName")
                        
                        // Decrypt file chunk simulation or storage
                        val key = activeSessionKey
                        if (key != null) {
                            try {
                                val encryptedBytes = Base64.decode(dataBase64, Base64.NO_WRAP)
                                val decryptedBytes = CryptoEngine.decryptFileChunk(encryptedBytes, key)
                                logCrypto("✨ Decrypted block of size ${decryptedBytes.size} bytes successfully.")
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed decrypting file chunk", e)
                            }
                        }

                        withContext(Dispatchers.Main) {
                            val status = if (bytesTransferred >= fileSize) "COMPLETED" else "TRANSFERRING"
                            onFileTransferProgress?.invoke(fileName, bytesTransferred, fileSize, status, "INCOMING")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing packet", e)
        }
    }

    private fun getJsonValue(json: String, key: String): String {
        val pattern = "\"$key\"\\s*:\\s*\"([^\"]*)\"".toRegex()
        val match = pattern.find(json)
        if (match != null) {
            return match.groupValues[1]
        }
        // Fallback for number parameters
        val numPattern = "\"$key\"\\s*:\\s*([0-9.]+)".toRegex()
        val numMatch = numPattern.find(json)
        return numMatch?.groupValues[1] ?: ""
    }

    // --- Outgoing Actions ---
    fun sendMessage(text: String) {
        val peer = _connectedPeer.value
        if (peer == null) return

        if (peer.id.startsWith("sim-")) {
            // Simulated message exchange
            sendSimulatedMessage(text)
            return
        }

        val key = activeSessionKey
        if (key == null) {
            logCrypto("❌ Cannot send. No secure session negotiated yet.")
            return
        }

        logCrypto("🔒 Encrypting message: \"$text\" using AES-GCM...")
        try {
            val payload = CryptoEngine.encryptAesGcm(text, key)
            logCrypto("✨ Encryption complete.")
            logCrypto("  Plaintext: $text")
            logCrypto("  Ciphertext (AES): ${payload.ciphertextBase64}")
            logCrypto("  IV: ${payload.ivBase64}")

            logCrypto("📡 Sending encrypted CHAT packet over TCP network...")
            val json = """{"type":"CHAT","iv":"${payload.ivBase64}","ciphertext":"${payload.ciphertextBase64}"}"""
            sendPacket(json)

            onMessageReceived?.invoke(text, payload.ciphertextBase64, true)
        } catch (e: Exception) {
            logCrypto("❌ Encryption failure: ${e.message}")
        }
    }

    fun sendFile(fileName: String, sizeInBytes: Long) {
        val peer = _connectedPeer.value ?: return
        
        if (peer.id.startsWith("sim-")) {
            startSimulatedFileTransfer(fileName, sizeInBytes)
            return
        }

        val key = activeSessionKey
        if (key == null) {
            logCrypto("❌ Cannot transfer file. E2EE session key not agreed.")
            return
        }

        scope.launch {
            logCrypto("📦 Initiating file transfer of $fileName ($sizeInBytes bytes)")
            sendPacket("""{"type":"FILE_HEADER","fileName":"$fileName","fileSize":$sizeInBytes,"transferId":"tx_${UUID.randomUUID().toString().take(6)}"}""")
            
            // Send chunk simulation
            var sent = 0L
            val chunkSize = 65536L // 64KB
            val dummyBytes = ByteArray(65536) { 0xA.toByte() }
            
            withContext(Dispatchers.Main) {
                onFileTransferProgress?.invoke(fileName, 0L, sizeInBytes, "TRANSFERRING", "OUTGOING")
            }

            while (sent < sizeInBytes) {
                delay(150) // simulate upload latency
                val toSend = minOf(chunkSize, sizeInBytes - sent)
                val currentChunkBytes = if (toSend == chunkSize) dummyBytes else ByteArray(toSend.toInt()) { 0xA.toByte() }
                
                // Encrypt file chunk bytes with AES-256-GCM!
                val encryptedChunk = CryptoEngine.encryptFileChunk(currentChunkBytes, key)
                val encryptedChunkBase64 = Base64.encodeToString(encryptedChunk, Base64.NO_WRAP)
                
                sent += toSend
                
                sendPacket("""{"type":"FILE_CHUNK","fileName":"$fileName","bytesTransferred":$sent,"fileSize":$sizeInBytes,"dataBase64":"$encryptedChunkBase64"}""")
                
                val finalSent = sent
                withContext(Dispatchers.Main) {
                    val status = if (finalSent >= sizeInBytes) "COMPLETED" else "TRANSFERRING"
                    onFileTransferProgress?.invoke(fileName, finalSent, sizeInBytes, status, "OUTGOING")
                }
            }
            logCrypto("✨ File transfer of $fileName completed successfully.")
        }
    }

    // --- Local Simulation Logic (For browser testing/demonstration) ---
    private fun startSimulatedConnection(peer: P2PPeer) {
        scope.launch {
            logCrypto("📡 [Simulator] Initiating handshake sequence with ${peer.name}...")
            
            // Phase 1: Connection progress
            delay(800)
            logCrypto("🤝 [Simulator] Network connection established with ${peer.ipAddress ?: "BLE-Device"}")
            
            // Phase 2: Send Handshake
            delay(600)
            logCrypto("🔑 [Simulator] Local public RSA key sent. Fingerprint: ${getFingerprint(rsaKeyPair.public)}")
            
            // Phase 3: Receive Handshake
            delay(700)
            logCrypto("🤝 [Simulator] Handshake packet received from: ${peer.name}")
            logCrypto("🔑 [Simulator] Loaded peer's 2048-bit RSA Public Key. Fingerprint: ${peer.publicKeyFingerprint}")

            // Phase 4: Generate AES key
            delay(500)
            logCrypto("🔑 [Simulator] Generating ephemeral AES-256 session key...")
            val simulatedAesKey = CryptoEngine.generateAesKey()
            activeSessionKey = simulatedAesKey

            // Phase 5: Encrypt and exchange key
            delay(600)
            logCrypto("🔒 [Simulator] Encrypting AES key with ${peer.name}'s public RSA Key...")
            val enc = CryptoEngine.encryptAesKey(simulatedAesKey, rsaKeyPair.public) // loopback style
            logCrypto("📡 [Simulator] Session key broadcasted. Packet payload: ${enc.take(40)}...")
            
            delay(400)
            logCrypto("✨ [Simulator] E2EE Channel established securely with AES-256-GCM!")

            val connected = peer.copy(isConnecting = false, isConnected = true)
            _connectedPeer.value = connected
            _discoveredPeers.value = _discoveredPeers.value.map {
                if (it.id == peer.id) connected else it
            }
        }
    }

    private fun sendSimulatedMessage(text: String) {
        val peer = _connectedPeer.value ?: return
        val key = activeSessionKey ?: return

        scope.launch {
            // Log local encryption
            logCrypto("🔒 [Local-Encrypt] Plaintext: \"$text\"")
            val payload = CryptoEngine.encryptAesGcm(text, key)
            logCrypto("📡 [Local-Send] IV: ${payload.ivBase64}")
            logCrypto("📡 [Local-Send] Ciphertext (AES): ${payload.ciphertextBase64}")
            
            withContext(Dispatchers.Main) {
                onMessageReceived?.invoke(text, payload.ciphertextBase64, true)
            }

            // Simulate automatic peer reply
            delay(1500)
            
            val replyText = when {
                text.lowercase().contains("hello") || text.lowercase().contains("hi") -> "Hi there! I am connected via SecureLink. This channel is completely E2E encrypted!"
                text.lowercase().contains("file") -> "Ready for files! Send me anything, and I'll decrypt it immediately."
                text.lowercase().contains("key") -> "Our RSA session fingerprints match perfectly! No active MITM attack detected."
                else -> "Received E2E message. Local AES decryption successful: \"$text\""
            }

            logCrypto("📥 [Simulator-Receive] Encrypted payload incoming from ${peer.name}...")
            val peerPayload = CryptoEngine.encryptAesGcm(replyText, key)
            logCrypto("  Ciphertext: ${peerPayload.ciphertextBase64}")
            logCrypto("  IV: ${peerPayload.ivBase64}")
            
            delay(500)
            logCrypto("🔓 [Simulator-Decrypt] Decrypting payload with local session key...")
            logCrypto("✨ [Simulator-Decrypt] Success: \"$replyText\"")

            withContext(Dispatchers.Main) {
                onMessageReceived?.invoke(replyText, peerPayload.ciphertextBase64, false)
            }
        }
    }

    private fun startSimulatedFileTransfer(fileName: String, sizeInBytes: Long) {
        val peer = _connectedPeer.value ?: return
        val key = activeSessionKey ?: return

        scope.launch {
            logCrypto("📦 [Simulator] Initiating outbound file transfer: $fileName ($sizeInBytes bytes)")
            
            withContext(Dispatchers.Main) {
                onFileTransferProgress?.invoke(fileName, 0L, sizeInBytes, "TRANSFERRING", "OUTGOING")
            }

            var sent = 0L
            val chunkSize = sizeInBytes / 10
            val dummyBytes = ByteArray(chunkSize.toInt().coerceAtMost(65536)) { 0xB.toByte() }

            while (sent < sizeInBytes) {
                delay(200)
                sent += chunkSize
                if (sent > sizeInBytes) sent = sizeInBytes

                // Encrypt chunk
                val encrypted = CryptoEngine.encryptFileChunk(dummyBytes, key)
                logCrypto("📡 [Simulator-Send] Sending encrypted file block (${sent}/${sizeInBytes} bytes). Block size: ${encrypted.size} bytes.")

                withContext(Dispatchers.Main) {
                    val status = if (sent >= sizeInBytes) "COMPLETED" else "TRANSFERRING"
                    onFileTransferProgress?.invoke(fileName, sent, sizeInBytes, status, "OUTGOING")
                }
            }
            logCrypto("✨ [Simulator] Outbound transfer of $fileName completed successfully!")
        }
    }
}
