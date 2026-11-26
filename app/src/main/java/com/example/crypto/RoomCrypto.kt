package com.example.crypto

import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertextBase64: String,
    val ivBase64: String,
)

object RoomCrypto {
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PBKDF2_ITERATIONS = 12_000
    private const val AES_KEY_BITS = 256
    private val secureRandom = SecureRandom()

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun passcodeVerifierHash(roomId: String, passcode: String): String {
        return sha256Hex("${roomId.trim().uppercase()}:${passcode.trim()}")
    }

    fun deriveEpochKey(roomId: String, passcode: String, epoch: Long): SecretKeySpec {
        val normalizedRoom = roomId.trim().uppercase()
        val salt = "GPrivateRoom|$normalizedRoom|epoch:$epoch".toByteArray(StandardCharsets.UTF_8)
        val spec = PBEKeySpec(
            passcode.trim().toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            AES_KEY_BITS
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun keyFingerprint(roomId: String, passcode: String, epoch: Long): String {
        val raw = sha256Hex("FP|${roomId.trim().uppercase()}|${passcode.trim()}|$epoch")
            .uppercase()
            .take(16)
        return raw.chunked(4).joinToString(" • ")
    }

    fun encryptText(
        plaintext: String,
        key: SecretKeySpec,
        roomId: String,
        epoch: Long,
    ): EncryptedPayload {
        return encryptBytes(plaintext.toByteArray(StandardCharsets.UTF_8), key, roomId, epoch)
    }

    fun encryptBytes(
        plainBytes: ByteArray,
        key: SecretKeySpec,
        roomId: String,
        epoch: Long,
    ): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("$roomId|epoch:$epoch".toByteArray(StandardCharsets.UTF_8))
        val encrypted = cipher.doFinal(plainBytes)
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
        )
    }

    fun decryptText(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKeySpec,
        roomId: String,
        epoch: Long,
    ): String {
        val bytes = decryptBytes(ciphertextBase64, ivBase64, key, roomId, epoch)
        return String(bytes, StandardCharsets.UTF_8)
    }

    fun decryptBytes(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKeySpec,
        roomId: String,
        epoch: Long,
    ): ByteArray {
        val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("$roomId|epoch:$epoch".toByteArray(StandardCharsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashAppPassword(password: String, saltHex: String): String {
        val salt = ("GChatVault|$saltHex").toByteArray(StandardCharsets.UTF_8)
        val spec = PBEKeySpec(password.toCharArray(), salt, 24_000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        return derived.joinToString("") { "%02x".format(it) }
    }

    fun verifyAppPassword(password: String, saltHex: String, expectedHashHex: String): Boolean {
        if (saltHex.isBlank() || expectedHashHex.isBlank()) return false
        val computed = hashAppPassword(password, saltHex)
        return MessageDigest.isEqual(
            computed.toByteArray(StandardCharsets.UTF_8),
            expectedHashHex.lowercase().toByteArray(StandardCharsets.UTF_8),
        )
    }
}
