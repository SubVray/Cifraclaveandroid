package com.cifraclave.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds unlocked vault items strictly in volatile process RAM.
 * Decrypted secrets are never written to disk in plaintext.
 */
object VaultSessionStore {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private val _accounts = MutableStateFlow<List<AccountRecord>>(emptyList())
    val accounts: StateFlow<List<AccountRecord>> = _accounts.asStateFlow()

    private val _passkeys = MutableStateFlow<List<PasskeyRecord>>(emptyList())
    val passkeys: StateFlow<List<PasskeyRecord>> = _passkeys.asStateFlow()

    private val _prefixTemplates = MutableStateFlow<List<PrefixTemplate>>(emptyList())
    val prefixTemplates: StateFlow<List<PrefixTemplate>> = _prefixTemplates.asStateFlow()

    @Volatile
    private var activePassphrase: String? = null

    fun setUnlockedVault(passphrase: String, payload: DecryptedSyncPayload) {
        activePassphrase = passphrase
        _accounts.value = payload.accounts
        _passkeys.value = payload.passkeys
        _prefixTemplates.value = payload.prefixTemplates
        _unlocked.value = true
    }

    fun currentPassphrase(): String? = activePassphrase

    fun currentPayload(): DecryptedSyncPayload = DecryptedSyncPayload(
        accounts = _accounts.value,
        passkeys = _passkeys.value,
        prefixTemplates = _prefixTemplates.value
    )

    fun upsertAccount(record: AccountRecord) {
        val updated = listOf(record) + _accounts.value.filterNot { it.id == record.id }
        _accounts.value = updated
    }

    fun deleteAccount(id: String) {
        _accounts.value = _accounts.value.filterNot { it.id == id }
    }

    fun toggleAccountFavorite(id: String) {
        _accounts.value = _accounts.value.map {
            if (it.id == id) it.copy(isFavorite = !it.isFavorite, updatedAt = System.currentTimeMillis()) else it
        }
    }

    fun replaceAccounts(records: List<AccountRecord>) {
        _accounts.value = records
    }

    fun upsertPasskey(record: PasskeyRecord) {
        val updated = listOf(record) + _passkeys.value.filterNot { it.credentialId == record.credentialId }
        _passkeys.value = updated
    }

    fun deletePasskey(id: String) {
        _passkeys.value = _passkeys.value.filterNot { it.id == id }
    }

    fun togglePasskeyFavorite(id: String) {
        _passkeys.value = _passkeys.value.map {
            if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it
        }
    }

    fun incrementPasskeySignCount(credentialId: String, nextSignCount: Int) {
        _passkeys.value = _passkeys.value.map {
            if (it.credentialId == credentialId) it.copy(signCount = nextSignCount) else it
        }
    }

    fun upsertTemplate(template: PrefixTemplate) {
        val base = if (template.isDefault) {
            _prefixTemplates.value.map { it.copy(isDefault = false) }
        } else {
            _prefixTemplates.value
        }
        _prefixTemplates.value = listOf(template) + base.filterNot { it.id == template.id }
    }

    fun deleteTemplate(id: String) {
        _prefixTemplates.value = _prefixTemplates.value.filterNot { it.id == id }
    }

    fun setDefaultTemplate(id: String) {
        _prefixTemplates.value = _prefixTemplates.value.map {
            it.copy(isDefault = it.id == id)
        }
    }

    fun lock() {
        activePassphrase = null
        _accounts.value = emptyList()
        _passkeys.value = emptyList()
        _prefixTemplates.value = emptyList()
        _unlocked.value = false
    }
}
