package com.cifraclave.android.data

import kotlinx.serialization.Serializable

@Serializable
data class AccountRecord(
    val id: String,
    val serviceName: String,
    val serviceUrl: String,
    val domain: String,
    val username: String,
    val category: String = "social",
    val password: String,
    val hashAlgorithm: String = "PBKDF2-SHA256",
    val prefixLabel: String = "Personal",
    val notes: String = "",
    val isFavorite: Boolean = false
)

@Serializable
data class PasskeyRecord(
    val id: String,
    val rpId: String,
    val rpName: String,
    val serviceUrl: String,
    val username: String,
    val userDisplayName: String,
    val userHandle: String,
    val credentialId: String,
    val publicKeySpki: String,
    val privateJwk: String,
    val algorithm: Int = -7,
    val signCount: Int = 0,
    val transports: String = "internal,hybrid",
    val origin: String = "android-app",
    val isFavorite: Boolean = false
)

@Serializable
data class DecryptedSyncPayload(
    val accounts: List<AccountRecord> = emptyList(),
    val passkeys: List<PasskeyRecord> = emptyList()
)

@Serializable
data class SyncBundleCounts(
    val accounts: Int = 0,
    val passkeys: Int = 0
)

@Serializable
data class EncryptedSyncBundle(
    val format: String = "cifraclave-sync-v1",
    val exportedAt: String = "",
    val kdf: String = "PBKDF2-SHA256",
    val iterations: Int = 100000,
    val kdfSalt: String,
    val iv: String,
    val ciphertext: String,
    val counts: SyncBundleCounts = SyncBundleCounts()
)

object DomainMatcher {
    fun normalizeHost(raw: String?): String {
        return (raw ?: "")
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
            .removePrefix("www.")
            .trim()
    }

    fun matchesDomain(targetHost: String?, itemDomain: String?): Boolean {
        val h = normalizeHost(targetHost)
        val d = normalizeHost(itemDomain)
        if (h.isBlank() || d.isBlank()) return false
        return h == d || h.endsWith(".$d") || d.endsWith(".$h")
    }

    fun matchesPackageOrDomain(packageName: String?, webDomain: String?, item: AccountRecord): Boolean {
        if (!webDomain.isNullOrBlank() && matchesDomain(webDomain, item.domain)) return true
        val pkg = (packageName ?: "").lowercase()
        val baseBrand = normalizeHost(item.domain).substringBefore(".")
        if (baseBrand.length >= 3 && pkg.contains(baseBrand)) return true
        return false
    }
}
