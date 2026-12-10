package com.cifraclave.android.data

import kotlinx.serialization.Serializable

@Serializable
data class AccountRecord(
    val id: String,
    val serviceName: String,
    val serviceUrl: String,
    val domain: String,
    val username: String,
    val category: String = "other",
    val password: String,
    val hashAlgorithm: String = "PBKDF2-SHA256",
    val prefixLabel: String = "Personal",
    val notes: String = "",
    val isFavorite: Boolean = false,
    val passwordHash: String = "",
    val hashSalt: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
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
data class PrefixTemplate(
    val id: String,
    val name: String,
    val prefixText: String,
    val position: String = "start", // start | end | wrap | hidden_seed
    val separator: String = "-",
    val transform: String = "exact", // exact | upper | leet
    val length: Int = 20,
    val algorithm: String = "PBKDF2-SHA256", // PBKDF2-SHA256 | SHA-256 | SHA-512
    val isDefault: Boolean = false
)

@Serializable
data class DecryptedSyncPayload(
    val accounts: List<AccountRecord> = emptyList(),
    val passkeys: List<PasskeyRecord> = emptyList(),
    val prefixTemplates: List<PrefixTemplate> = emptyList()
)

@Serializable
data class SyncBundleCounts(
    val accounts: Int = 0,
    val passkeys: Int = 0,
    val prefixTemplates: Int = 0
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

enum class VaultCategory(val key: String, val label: String) {
    ALL("all", "Todas"),
    FAVORITES("favorites", "Favoritas"),
    SOCIAL("social", "Redes sociales"),
    MESSAGING("messaging", "Mensajería"),
    STREAMING("streaming", "Streaming y ocio"),
    WORK("work", "Trabajo y correo"),
    FINANCE("finance", "Finanzas"),
    OTHER("other", "Otras cuentas");

    companion object {
        val assignableCategories = listOf(SOCIAL, MESSAGING, STREAMING, WORK, FINANCE, OTHER)

        fun fromKey(key: String?): VaultCategory {
            val clean = (key ?: "").lowercase().trim()
            return entries.firstOrNull { it.key == clean } ?: OTHER
        }

        fun guessCategory(domainOrName: String): String {
            val d = domainOrName.lowercase()
            return when {
                listOf("facebook", "instagram", "twitter", "x.com", "tiktok", "reddit", "linkedin", "pinterest", "threads", "snapchat").any { d.contains(it) } -> SOCIAL.key
                listOf("whatsapp", "telegram", "discord", "signal", "slack", "messenger", "skype", "teams").any { d.contains(it) } -> MESSAGING.key
                listOf("netflix", "spotify", "youtube", "twitch", "disney", "hbo", "max.com", "primevideo", "steam", "epicgames", "playstation", "xbox", "nintendo", "crunchyroll").any { d.contains(it) } -> STREAMING.key
                listOf("gmail", "outlook", "office", "microsoft", "google", "proton", "github", "gitlab", "notion", "figma", "jira", "atlassian", "vercel", "aws", "cloudflare", "icloud", "yahoo").any { d.contains(it) } -> WORK.key
                listOf("bank", "banco", "bbva", "santander", "banamex", "hsbc", "paypal", "stripe", "mercado", "nu.com", "nubank", "binance", "coinbase", "wise", "revolut", "amex", "visa", "sat.gob").any { d.contains(it) } -> FINANCE.key
                else -> OTHER.key
            }
        }
    }
}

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
