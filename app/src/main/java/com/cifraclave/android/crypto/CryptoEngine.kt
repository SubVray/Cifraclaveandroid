package com.cifraclave.android.crypto

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 100% compatible with CifraClave Web (Web Crypto API) and Chrome/Edge MV3 Extension:
 * - PBKDF2WithHmacSHA256, 100,000 iterations, salt = UTF-8("cifraclave-aes:" + kdfSalt)
 * - AES-256-GCM (12-byte IV, 128-bit auth tag)
 */
object CryptoEngine {
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    data class EncryptedPayload(
        val ciphertext: String,
        val iv: String
    )

    fun generateRandomHex(byteLength: Int = 16): String {
        val bytes = ByteArray(byteLength)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun sha256(input: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(input)
    }

    fun sha512(input: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-512").digest(input)
    }

    fun pbkdf2Sha256(
        secret: String,
        salt: String,
        iterations: Int = PBKDF2_ITERATIONS,
        lengthBytes: Int = 32
    ): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(
            secret.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            iterations,
            lengthBytes * 8
        )
        return factory.generateSecret(spec).encoded
    }

    fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    /**
     * Salted password integrity hash compatible with Audit screen.
     */
    fun computeSaltedPasswordHash(password: String, hashSalt: String): String {
        val raw = sha256("$hashSalt:$password".toByteArray(Charsets.UTF_8))
        return bytesToHex(raw)
    }

    fun bytesToBase64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun base64ToBytes(b64: String): ByteArray =
        Base64.decode(b64, Base64.DEFAULT)

    fun bytesToBase64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun base64UrlToBytes(b64u: String): ByteArray =
        Base64.decode(b64u, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun deriveAesKey(passphrase: String, kdfSalt: String): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val saltBytes = "cifraclave-aes:$kdfSalt".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(passphrase.toCharArray(), saltBytes, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptText(plaintext: String, key: SecretKeySpec): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertext = bytesToBase64(encrypted),
            iv = bytesToBase64(iv)
        )
    }

    fun decryptText(ciphertextB64: String, ivB64: String, key: SecretKeySpec): String {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = base64ToBytes(ivB64)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(base64ToBytes(ciphertextB64))
        return String(plain, Charsets.UTF_8)
    }
}
