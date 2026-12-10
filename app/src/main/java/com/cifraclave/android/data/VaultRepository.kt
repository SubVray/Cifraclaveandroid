package com.cifraclave.android.data

import android.content.Context
import com.cifraclave.android.BuildConfig
import com.cifraclave.android.crypto.CryptoEngine
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/**
 * Dual-mode encrypted repository:
 * 1) Offline encrypted local vault (.cifraclave-sync.json stored strictly encrypted in app-private filesDir)
 * 2) Direct Firebase Firestore sync (users/{uid}/vaultConfig/main, vaultItems, prefixTemplates, passkeys)
 */
class VaultRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val localBundleFile: File
        get() = File(context.filesDir, "cifraclave_vault.cifraclave-sync.json")

    fun hasLocalEncryptedBundle(): Boolean = localBundleFile.exists()

    fun readLocalBundleSummary(): SyncBundleCounts? {
        if (!localBundleFile.exists()) return null
        return runCatching {
            val bundle = json.decodeFromString<EncryptedSyncBundle>(localBundleFile.readText(Charsets.UTF_8))
            bundle.counts
        }.getOrNull()
    }

    suspend fun importEncryptedSyncJson(rawJson: String): EncryptedSyncBundle = withContext(Dispatchers.IO) {
        val bundle = json.decodeFromString<EncryptedSyncBundle>(rawJson)
        require(bundle.format == "cifraclave-sync-v1") {
            "El archivo no corresponde a una bóveda cifrada de CifraClave."
        }
        localBundleFile.writeText(rawJson, Charsets.UTF_8)
        bundle
    }

    suspend fun unlockLocalBundle(passphrase: String): DecryptedSyncPayload = withContext(Dispatchers.Default) {
        require(localBundleFile.exists()) { "Primero importa tu archivo .cifraclave-sync.json." }
        val bundle = json.decodeFromString<EncryptedSyncBundle>(localBundleFile.readText(Charsets.UTF_8))
        val key = CryptoEngine.deriveAesKey(passphrase.trim(), bundle.kdfSalt)
        val plain = CryptoEngine.decryptText(bundle.ciphertext, bundle.iv, key)
        val payload = json.decodeFromString<DecryptedSyncPayload>(plain)
        VaultSessionStore.setUnlockedVault(passphrase.trim(), payload)
        payload
    }

    suspend fun unlockOrInitializeLocalVault(passphrase: String): DecryptedSyncPayload {
        val clean = passphrase.trim()
        require(clean.length >= 6) { "Usa una frase de cifrado de al menos 6 caracteres." }
        return if (localBundleFile.exists()) {
            unlockLocalBundle(clean)
        } else {
            val starterTemplates = listOf(
                PrefixTemplate(
                    id = "tpl-default-personal",
                    name = "Personal segura",
                    prefixText = "CC",
                    position = "start",
                    separator = "-",
                    transform = "upper",
                    length = 20,
                    algorithm = "PBKDF2-SHA256",
                    isDefault = true
                )
            )
            val emptyPayload = DecryptedSyncPayload(prefixTemplates = starterTemplates)
            VaultSessionStore.setUnlockedVault(clean, emptyPayload)
            persistActiveSessionToLocalBundle()
            emptyPayload
        }
    }

    suspend fun persistActiveSessionToLocalBundle(): String = withContext(Dispatchers.IO) {
        val passphrase = VaultSessionStore.currentPassphrase()
            ?: throw IllegalStateException("Bóveda bloqueada.")
        val payload = VaultSessionStore.currentPayload()
        val kdfSalt = CryptoEngine.generateRandomHex(16)
        val key = CryptoEngine.deriveAesKey(passphrase, kdfSalt)
        val encrypted = CryptoEngine.encryptText(json.encodeToString(payload), key)
        val bundle = EncryptedSyncBundle(
            format = "cifraclave-sync-v1",
            exportedAt = Instant.now().toString(),
            kdf = "PBKDF2-SHA256",
            iterations = 100000,
            kdfSalt = kdfSalt,
            iv = encrypted.iv,
            ciphertext = encrypted.ciphertext,
            counts = SyncBundleCounts(
                accounts = payload.accounts.size,
                passkeys = payload.passkeys.size,
                prefixTemplates = payload.prefixTemplates.size
            )
        )
        val serialized = json.encodeToString(bundle)
        localBundleFile.writeText(serialized, Charsets.UTF_8)
        serialized
    }

    fun isFirebaseConfigured(): Boolean {
        return BuildConfig.FIREBASE_SYNC_ENABLED && FirebaseApp.getApps(context).isNotEmpty()
    }

    fun currentFirebaseEmail(): String? {
        if (!isFirebaseConfigured()) return null
        return runCatching { FirebaseAuth.getInstance().currentUser?.email }.getOrNull()
    }

    /**
     * Pulls encrypted accounts, prefixTemplates, and Passkeys directly from CifraClave Firestore
     * when google-services.json is configured and user is authenticated with Firebase Auth.
     */
    suspend fun syncFromFirebase(masterPassphrase: String): DecryptedSyncPayload = withContext(Dispatchers.IO) {
        check(isFirebaseConfigured()) { "Agrega app/google-services.json para activar la sincronización con Firebase." }
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Inicia sesión en Firebase Auth para sincronizar.")

        val db = if (BuildConfig.FIRESTORE_DATABASE_ID.isNotBlank() && BuildConfig.FIRESTORE_DATABASE_ID != "(default)") {
            FirebaseFirestore.getInstance(FirebaseApp.getInstance(), BuildConfig.FIRESTORE_DATABASE_ID)
        } else {
            FirebaseFirestore.getInstance()
        }

        val configSnap = db.collection("users").document(user.uid)
            .collection("vaultConfig").document("main").get().await()
        val kdfSalt = configSnap.getString("kdfSalt")
            ?: throw IllegalStateException("No se encontró configuración de bóveda en Firebase.")
        val hasCustom = configSnap.getBoolean("hasCustomPassphrase") ?: false
        val effectivePass = if (hasCustom) masterPassphrase.trim() else "cifraclave-cloud-v1:${user.uid}"
        val aesKey = CryptoEngine.deriveAesKey(effectivePass, kdfSalt)

        val itemsSnap = db.collection("users").document(user.uid).collection("vaultItems").get().await()
        val accounts = itemsSnap.documents.mapNotNull { doc ->
            val encPass = doc.getString("encryptedPassword") ?: return@mapNotNull null
            val iv = doc.getString("iv") ?: return@mapNotNull null
            val password = runCatching { CryptoEngine.decryptText(encPass, iv, aesKey) }.getOrNull() ?: return@mapNotNull null
            val encNotes = doc.getString("encryptedNotes") ?: ""
            val notesIv = doc.getString("notesIv") ?: ""
            val notes = if (encNotes.isNotBlank() && notesIv.isNotBlank()) {
                runCatching { CryptoEngine.decryptText(encNotes, notesIv, aesKey) }.getOrDefault("")
            } else ""

            AccountRecord(
                id = doc.id,
                serviceName = doc.getString("serviceName") ?: "Servicio",
                serviceUrl = doc.getString("serviceUrl") ?: "https://example.com",
                domain = doc.getString("domain") ?: "",
                username = doc.getString("username") ?: "",
                category = doc.getString("category") ?: "other",
                password = password,
                hashAlgorithm = doc.getString("hashAlgorithm") ?: "PBKDF2-SHA256",
                prefixLabel = doc.getString("prefixLabel") ?: "Nube",
                notes = notes,
                isFavorite = doc.getBoolean("isFavorite") ?: false,
                passwordHash = doc.getString("passwordHash") ?: "",
                hashSalt = doc.getString("hashSalt") ?: ""
            )
        }

        val tplSnap = runCatching {
            db.collection("users").document(user.uid).collection("prefixTemplates").get().await()
        }.getOrNull()
        val templates = tplSnap?.documents?.mapNotNull { doc ->
            PrefixTemplate(
                id = doc.id,
                name = doc.getString("name") ?: return@mapNotNull null,
                prefixText = doc.getString("prefixText") ?: "",
                position = doc.getString("position") ?: "start",
                separator = doc.getString("separator") ?: "-",
                transform = doc.getString("transform") ?: "exact",
                length = (doc.getLong("length") ?: 20L).toInt(),
                algorithm = doc.getString("algorithm") ?: "PBKDF2-SHA256",
                isDefault = doc.getBoolean("isDefault") ?: false
            )
        } ?: VaultSessionStore.prefixTemplates.value

        val pkSnap = db.collection("users").document(user.uid).collection("passkeys").get().await()
        val passkeys = pkSnap.documents.mapNotNull { doc ->
            val encJwk = doc.getString("encryptedPrivateJwk") ?: return@mapNotNull null
            val iv = doc.getString("iv") ?: return@mapNotNull null
            val privateJwk = runCatching { CryptoEngine.decryptText(encJwk, iv, aesKey) }.getOrNull() ?: return@mapNotNull null
            PasskeyRecord(
                id = doc.id,
                rpId = doc.getString("rpId") ?: return@mapNotNull null,
                rpName = doc.getString("rpName") ?: "",
                serviceUrl = doc.getString("serviceUrl") ?: "",
                username = doc.getString("username") ?: "",
                userDisplayName = doc.getString("userDisplayName") ?: "",
                userHandle = doc.getString("userHandle") ?: "",
                credentialId = doc.getString("credentialId") ?: return@mapNotNull null,
                publicKeySpki = doc.getString("publicKeySpki") ?: "",
                privateJwk = privateJwk,
                algorithm = (doc.getLong("algorithm") ?: -7L).toInt(),
                signCount = (doc.getLong("signCount") ?: 0L).toInt(),
                transports = doc.getString("transports") ?: "internal,hybrid",
                origin = doc.getString("origin") ?: "web-vault",
                isFavorite = doc.getBoolean("isFavorite") ?: false
            )
        }

        val payload = DecryptedSyncPayload(
            accounts = accounts,
            passkeys = passkeys,
            prefixTemplates = templates
        )
        VaultSessionStore.setUnlockedVault(effectivePass, payload)
        persistActiveSessionToLocalBundle()
        payload
    }
}
