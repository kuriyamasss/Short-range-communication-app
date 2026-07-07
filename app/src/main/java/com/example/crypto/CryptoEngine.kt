package com.example.crypto

import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoEngine {
    private const val RSA_ALGORITHM = "RSA"
    private const val RSA_TRANSFORMATION = "RSA/ECB/PKCS1Padding"
    private const val AES_ALGORITHM = "AES"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val AES_KEY_SIZE = 256
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_LENGTH = 128

    // Generate local RSA 2048-bit key pair
    fun generateRsaKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance(RSA_ALGORITHM)
        kpg.initialize(2048)
        return kpg.genKeyPair()
    }

    // Convert RSA Public Key to Base64 String
    fun publicKeyToBase64(publicKey: PublicKey): String {
        return Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
    }

    // Load RSA Public Key from Base64 String
    fun base64ToPublicKey(base64Str: String): PublicKey {
        val keyBytes = Base64.decode(base64Str, Base64.NO_WRAP)
        val spec = X509EncodedKeySpec(keyBytes)
        val kf = KeyFactory.getInstance(RSA_ALGORITHM)
        return kf.generatePublic(spec)
    }

    // Generate a secure random 256-bit AES key
    fun generateAesKey(): SecretKey {
        val keyGen = KeyGenerator.getInstance(AES_ALGORITHM)
        keyGen.init(AES_KEY_SIZE)
        return keyGen.generateKey()
    }

    // Encrypt AES Key with Peer's RSA Public Key
    fun encryptAesKey(aesKey: SecretKey, peerPublicKey: PublicKey): String {
        val cipher = Cipher.getInstance(RSA_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, peerPublicKey)
        val encryptedBytes = cipher.doFinal(aesKey.encoded)
        return Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
    }

    // Decrypt AES Key with Local Private Key
    fun decryptAesKey(encryptedAesKeyBase64: String, localPrivateKey: PrivateKey): SecretKey {
        val encryptedBytes = Base64.decode(encryptedAesKeyBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(RSA_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, localPrivateKey)
        val decryptedBytes = cipher.doFinal(encryptedBytes)
        return SecretKeySpec(decryptedBytes, AES_ALGORITHM)
    }

    // Encrypt plaintext string using AES-256-GCM
    fun encryptAesGcm(plaintext: String, secretKey: SecretKey): EncryptedPayload {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val iv = ByteArray(GCM_IV_LENGTH)
        SecureRandom().nextBytes(iv)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        )
    }

    // Decrypt AES-256-GCM ciphertext back to plaintext string
    fun decryptAesGcm(payload: EncryptedPayload, secretKey: SecretKey): String {
        val iv = Base64.decode(payload.ivBase64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(payload.ciphertextBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        val decryptedBytes = cipher.doFinal(ciphertext)
        return String(decryptedBytes, Charsets.UTF_8)
    }

    // Encrypt file chunk bytes with AES-256-GCM
    fun encryptFileChunk(chunkBytes: ByteArray, secretKey: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val iv = ByteArray(GCM_IV_LENGTH)
        SecureRandom().nextBytes(iv)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)
        val ciphertext = cipher.doFinal(chunkBytes)
        // Combine IV and Ciphertext so receiver can parse easily
        return iv + ciphertext
    }

    // Decrypt file chunk bytes with AES-256-GCM
    fun decryptFileChunk(combinedBytes: ByteArray, secretKey: SecretKey): ByteArray {
        if (combinedBytes.size < GCM_IV_LENGTH) throw IllegalArgumentException("Invalid encrypted packet")
        val iv = combinedBytes.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = combinedBytes.copyOfRange(GCM_IV_LENGTH, combinedBytes.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        return cipher.doFinal(ciphertext)
    }
}

data class EncryptedPayload(
    val ivBase64: String,
    val ciphertextBase64: String
)
