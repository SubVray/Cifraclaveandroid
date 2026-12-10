package com.cifraclave.android.crypto

import com.cifraclave.android.data.AccountRecord
import kotlin.math.log2

enum class GeneratorMode(val label: String) {
    DETERMINISTIC("Hash determinista"),
    RANDOM_HASH("Aleatorio con hash"),
    PURE_HASH("Hash puro")
}

enum class HashAlgorithmOption(val label: String) {
    PBKDF2_SHA256("PBKDF2-SHA256"),
    SHA256("SHA-256"),
    SHA512("SHA-512")
}

enum class PureHashEncoding(val label: String) {
    HEX("Hex"),
    BASE64URL("Base64URL")
}

enum class PrefixPosition(val key: String, val label: String) {
    START("start", "Al inicio"),
    END("end", "Al final"),
    WRAP("wrap", "Envolvente"),
    HIDDEN_SEED("hidden_seed", "Semilla interna oculta");

    companion object {
        fun fromKey(key: String?): PrefixPosition =
            entries.firstOrNull { it.key == key } ?: START
    }
}

enum class PrefixTransform(val key: String, val label: String) {
    EXACT("exact", "Exacto"),
    UPPER("upper", "Mayúsculas"),
    LEET("leet", "Leet (4/3/1/0)");

    companion object {
        fun fromKey(key: String?): PrefixTransform =
            entries.firstOrNull { it.key == key } ?: EXACT
    }
}

data class GeneratorConfig(
    val mode: GeneratorMode = GeneratorMode.RANDOM_HASH,
    val algorithm: HashAlgorithmOption = HashAlgorithmOption.PBKDF2_SHA256,
    val pureEncoding: PureHashEncoding = PureHashEncoding.HEX,
    val length: Int = 20,
    // Deterministic mode inputs
    val domain: String = "",
    val secretSeed: String = "",
    val version: Int = 1,
    // Prefix options
    val prefixText: String = "",
    val prefixPosition: PrefixPosition = PrefixPosition.START,
    val prefixSeparator: String = "-",
    val prefixTransform: PrefixTransform = PrefixTransform.EXACT,
    // Character options
    val includeUpper: Boolean = true,
    val includeLower: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val customSymbols: String = "!@#\$%^&*()-_=+[]{}",
    val excludeAmbiguous: Boolean = false,
    val groupBlocks: Boolean = false,
    val blockSize: Int = 4
)

data class PasswordStrength(
    val score: Int, // 0..100
    val entropyBits: Double,
    val label: String, // Débil, Media, Fuerte, Muy fuerte, Criptográfica
    val isWeak: Boolean
)

data class GeneratedPasswordResult(
    val password: String,
    val strength: PasswordStrength,
    val hashSalt: String,
    val passwordHash: String
)

object PasswordGeneratorEngine {

    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val AMBIGUOUS = "0O1lI|"

    fun applyPrefixTransform(text: String, transform: PrefixTransform): String {
        val trimmed = text.trim()
        return when (transform) {
            PrefixTransform.EXACT -> trimmed
            PrefixTransform.UPPER -> trimmed.uppercase()
            PrefixTransform.LEET -> trimmed
                .replace('a', '4', ignoreCase = true)
                .replace('e', '3', ignoreCase = true)
                .replace('i', '1', ignoreCase = true)
                .replace('o', '0', ignoreCase = true)
        }
    }

    fun generate(config: GeneratorConfig): GeneratedPasswordResult {
        val targetLength = config.length.coerceIn(8, 64)
        val cleanPrefix = applyPrefixTransform(config.prefixText, config.prefixTransform)

        val saltInput = when (config.mode) {
            GeneratorMode.DETERMINISTIC -> {
                val dom = config.domain.trim().lowercase().ifBlank { "cifraclave.local" }
                val hidden = if (config.prefixPosition == PrefixPosition.HIDDEN_SEED) cleanPrefix else ""
                "cifraclave-det:v${config.version}:$dom:$hidden"
            }
            GeneratorMode.RANDOM_HASH, GeneratorMode.PURE_HASH -> {
                val hidden = if (config.prefixPosition == PrefixPosition.HIDDEN_SEED) cleanPrefix else ""
                "cifraclave-rnd:${CryptoEngine.generateRandomHex(16)}:$hidden"
            }
        }

        val secretInput = when (config.mode) {
            GeneratorMode.DETERMINISTIC -> config.secretSeed.ifBlank { "semilla-cifraclave" }
            GeneratorMode.RANDOM_HASH, GeneratorMode.PURE_HASH -> CryptoEngine.generateRandomHex(24)
        }

        // Derive 64 bytes of deterministic/random cryptographic material
        val digestBytes = deriveMaterial(secretInput, saltInput, config.algorithm, 64)

        val corePassword = if (config.mode == GeneratorMode.PURE_HASH) {
            val encoded = when (config.pureEncoding) {
                PureHashEncoding.HEX -> CryptoEngine.bytesToHex(digestBytes)
                PureHashEncoding.BASE64URL -> CryptoEngine.bytesToBase64Url(digestBytes)
            }
            encoded.take(targetLength)
        } else {
            val alphabet = buildAlphabet(config)
            val sb = StringBuilder(targetLength)
            var byteIndex = 0
            var pool = digestBytes
            while (sb.length < targetLength) {
                if (byteIndex >= pool.size) {
                    pool = CryptoEngine.sha512(pool + byteArrayOf(sb.length.toByte()))
                    byteIndex = 0
                }
                val idx = (pool[byteIndex].toInt() and 0xFF) % alphabet.length
                sb.append(alphabet[idx])
                byteIndex++
            }
            sb.toString()
        }

        val withBlocks = if (config.groupBlocks && config.blockSize in 3..8) {
            corePassword.chunked(config.blockSize).joinToString("-")
        } else {
            corePassword
        }

        val finalPassword = applyPrefixLayout(
            core = withBlocks,
            prefix = cleanPrefix,
            position = config.prefixPosition,
            separator = config.prefixSeparator
        )

        val hashSalt = CryptoEngine.generateRandomHex(12)
        val passwordHash = CryptoEngine.computeSaltedPasswordHash(finalPassword, hashSalt)
        val strength = evaluateStrength(finalPassword)

        return GeneratedPasswordResult(
            password = finalPassword,
            strength = strength,
            hashSalt = hashSalt,
            passwordHash = passwordHash
        )
    }

    private fun deriveMaterial(
        secret: String,
        salt: String,
        algorithm: HashAlgorithmOption,
        lengthBytes: Int
    ): ByteArray {
        return when (algorithm) {
            HashAlgorithmOption.PBKDF2_SHA256 -> CryptoEngine.pbkdf2Sha256(
                secret = secret,
                salt = salt,
                iterations = 10_000, // Fast interactive generation while still PBKDF2-HMAC-SHA256
                lengthBytes = lengthBytes
            )
            HashAlgorithmOption.SHA256 -> {
                val p1 = CryptoEngine.sha256("$secret:$salt:1".toByteArray(Charsets.UTF_8))
                val p2 = CryptoEngine.sha256("$secret:$salt:2".toByteArray(Charsets.UTF_8))
                (p1 + p2).copyOf(lengthBytes)
            }
            HashAlgorithmOption.SHA512 -> {
                CryptoEngine.sha512("$secret:$salt".toByteArray(Charsets.UTF_8)).copyOf(lengthBytes)
            }
        }
    }

    private fun buildAlphabet(config: GeneratorConfig): String {
        val sb = StringBuilder()
        if (config.includeUpper) sb.append(UPPER)
        if (config.includeLower) sb.append(LOWER)
        if (config.includeDigits) sb.append(DIGITS)
        if (config.includeSymbols) sb.append(config.customSymbols.ifBlank { "!@#\$%^&*" })
        var result = sb.toString()
        if (config.excludeAmbiguous) {
            result = result.filterNot { it in AMBIGUOUS }
        }
        return result.ifBlank { LOWER + DIGITS }
    }

    private fun applyPrefixLayout(
        core: String,
        prefix: String,
        position: PrefixPosition,
        separator: String
    ): String {
        if (prefix.isBlank() || position == PrefixPosition.HIDDEN_SEED) return core
        return when (position) {
            PrefixPosition.START -> "$prefix$separator$core"
            PrefixPosition.END -> "$core$separator$prefix"
            PrefixPosition.WRAP -> "$prefix$separator$core$separator$prefix"
            PrefixPosition.HIDDEN_SEED -> core
        }
    }

    fun evaluateStrength(password: String): PasswordStrength {
        if (password.isEmpty()) {
            return PasswordStrength(score = 0, entropyBits = 0.0, label = "Débil", isWeak = true)
        }
        var poolSize = 0
        if (password.any { it.isLowerCase() }) poolSize += 26
        if (password.any { it.isUpperCase() }) poolSize += 26
        if (password.any { it.isDigit() }) poolSize += 10
        if (password.any { !it.isLetterOrDigit() }) poolSize += 32
        if (poolSize == 0) poolSize = 26

        val entropy = password.length * log2(poolSize.toDouble())
        val uniqueRatio = password.toSet().size.toDouble() / password.length.toDouble()
        val adjustedEntropy = entropy * (0.65 + 0.35 * uniqueRatio)

        val score = ((adjustedEntropy / 128.0) * 100.0).toInt().coerceIn(5, 100)
        val label = when {
            adjustedEntropy < 42.0 -> "Débil"
            adjustedEntropy < 60.0 -> "Media"
            adjustedEntropy < 82.0 -> "Fuerte"
            adjustedEntropy < 108.0 -> "Muy fuerte"
            else -> "Criptográfica"
        }
        return PasswordStrength(
            score = score,
            entropyBits = adjustedEntropy,
            label = label,
            isWeak = adjustedEntropy < 55.0 || password.length < 10
        )
    }

    fun verifyHashIntegrity(account: AccountRecord): Boolean {
        if (account.passwordHash.isBlank() || account.hashSalt.isBlank()) return false
        val expected = CryptoEngine.computeSaltedPasswordHash(account.password, account.hashSalt)
        return expected.equals(account.passwordHash, ignoreCase = true)
    }

    fun sealAccountHash(account: AccountRecord): AccountRecord {
        val salt = account.hashSalt.ifBlank { CryptoEngine.generateRandomHex(12) }
        val hash = CryptoEngine.computeSaltedPasswordHash(account.password, salt)
        return account.copy(hashSalt = salt, passwordHash = hash)
    }
}
