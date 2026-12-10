package com.cifraclave.android.services

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePasswordResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPasswordOption
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PasswordCredential
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import androidx.lifecycle.lifecycleScope
import com.cifraclave.android.R
import com.cifraclave.android.crypto.CryptoEngine
import com.cifraclave.android.crypto.PasskeyCrypto
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.VaultRepository
import com.cifraclave.android.data.VaultSessionStore
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/**
 * Handles:
 * 1) Password Autofill unlock-and-fill & manual account picker (Android 8–15)
 * 2) Saving Passkeys & passwords from any external app/browser (Android 14+), with inline unlock if locked
 * 3) Signing FIDO2 Passkey assertions & returning passwords via Credential Manager (Android 14+)
 */
class CredentialProviderActivity : ComponentActivity() {

    companion object {
        const val ACTION_AUTOFILL_UNLOCK = "com.cifraclave.android.ACTION_AUTOFILL_UNLOCK"
        const val ACTION_AUTOFILL_PICK = "com.cifraclave.android.ACTION_AUTOFILL_PICK"
        const val ACTION_UNLOCK_AND_GET_CREDENTIALS = "com.cifraclave.android.ACTION_UNLOCK_AND_GET_CREDENTIALS"
        const val ACTION_CREATE_PASSKEY = "com.cifraclave.android.ACTION_CREATE_PASSKEY"
        const val ACTION_CREATE_PASSWORD = "com.cifraclave.android.ACTION_CREATE_PASSWORD"
        const val ACTION_GET_PASSKEY = "com.cifraclave.android.ACTION_GET_PASSKEY"
        const val ACTION_GET_PASSWORD = "com.cifraclave.android.ACTION_GET_PASSWORD"
        const val EXTRA_CREDENTIAL_ID = "extra_credential_id"
        const val EXTRA_ACCOUNT_ID = "extra_account_id"
        const val EXTRA_AUTOFILL_USERNAME_ID = "extra_af_username_id"
        const val EXTRA_AUTOFILL_PASSWORD_ID = "extra_af_password_id"
        const val EXTRA_AUTOFILL_DOMAIN = "extra_af_domain"
        const val EXTRA_AUTOFILL_PACKAGE = "extra_af_package"
    }

    private lateinit var repository: VaultRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        repository = VaultRepository(applicationContext)

        val action = intent?.action ?: ""
        val requestSummary = extractRequestSummary(action)
        val needsUnlock = !VaultSessionStore.unlocked.value
        val hasLocalBundle = repository.hasLocalEncryptedBundle()

        val title = when (action) {
            ACTION_AUTOFILL_UNLOCK -> "Desbloquear para autorrellenar"
            ACTION_AUTOFILL_PICK -> "Elegir cuenta en CifraClave"
            ACTION_UNLOCK_AND_GET_CREDENTIALS -> "Desbloquear Passkeys y claves"
            ACTION_CREATE_PASSKEY -> "Guardar Passkey en CifraClave"
            ACTION_CREATE_PASSWORD -> "Guardar contraseña en CifraClave"
            ACTION_GET_PASSKEY -> "Firmar acceso con Passkey (ES256)"
            ACTION_GET_PASSWORD -> "Autorrellenar contraseña guardada"
            else -> "Solicitud de CifraClave"
        }

        setContent {
            var passphrase by remember { mutableStateOf("") }
            var errorText by remember { mutableStateOf<String?>(null) }
            var isBusy by remember { mutableStateOf(false) }

            MaterialTheme {
                Surface(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (requestSummary.isNotBlank()) {
                            Text(
                                text = requestSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF1E293B)
                            )
                        }

                        if (action == ACTION_AUTOFILL_PICK && !needsUnlock) {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(VaultSessionStore.accounts.value, key = { it.id }) { acc ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { finishWithSingleAutofillAccount(acc) }
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(acc.serviceName, fontWeight = FontWeight.SemiBold)
                                            Text(acc.username, style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { cancelRequest(action) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cancelar")
                            }
                        } else {
                            if (needsUnlock) {
                                Text(
                                    text = if (hasLocalBundle) {
                                        "Tu bóveda está bloqueada. Ingresa tu frase de cifrado para completar esta operación."
                                    } else {
                                        "Define una frase de cifrado (mínimo 6 caracteres) para crear tu bóveda local cifrada y guardar esta credencial."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF475569)
                                )
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("Frase de cifrado") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = "Confirma que deseas autorizar esta operación con tu bóveda cifrada AES-256-GCM.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF475569)
                                )
                            }

                            if (!errorText.isNullOrBlank()) {
                                Text(
                                    text = errorText!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { cancelRequest(action) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancelar")
                                }
                                Button(
                                    onClick = {
                                        isBusy = true
                                        errorText = null
                                        lifecycleScope.launch {
                                            val err = handleConfirmSuspend(action, passphrase)
                                            if (err != null) {
                                                errorText = err
                                                isBusy = false
                                            }
                                        }
                                    },
                                    enabled = !isBusy && (!needsUnlock || passphrase.trim().length >= 6),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isBusy) "Procesando..." else "Autorizar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readAutofillId(extraKey: String): AutofillId? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(extraKey, AutofillId::class.java)
        } else {
            intent.getParcelableExtra(extraKey)
        }
    }

    private fun extractRequestSummary(action: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val domain = intent.getStringExtra(EXTRA_AUTOFILL_DOMAIN).orEmpty()
            val pkg = intent.getStringExtra(EXTRA_AUTOFILL_PACKAGE).orEmpty()
            return if (domain.isNotBlank()) "Sitio: $domain" else if (pkg.isNotBlank()) "App: $pkg" else ""
        }
        return when (action) {
            ACTION_CREATE_PASSKEY -> {
                val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
                val pkReq = req?.callingRequest as? CreatePublicKeyCredentialRequest ?: return ""
                runCatching {
                    val obj = Json.parseToJsonElement(pkReq.requestJson) as JsonObject
                    val rp = obj["rp"]?.jsonObject?.get("name")?.jsonPrimitive?.content
                        ?: obj["rp"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: "Sitio"
                    val user = obj["user"]?.jsonObject?.get("name")?.jsonPrimitive?.content ?: "cuenta"
                    "Sitio: $rp · Cuenta: $user"
                }.getOrDefault("")
            }
            ACTION_GET_PASSKEY -> {
                val credId = intent.getStringExtra(EXTRA_CREDENTIAL_ID)
                val pk = VaultSessionStore.passkeys.value.find { it.credentialId == credId }
                if (pk != null) "Sitio: ${pk.rpName} · Usuario: ${pk.username}" else ""
            }
            else -> ""
        }
    }

    private fun finishWithSingleAutofillAccount(account: AccountRecord) {
        val userId = readAutofillId(EXTRA_AUTOFILL_USERNAME_ID)
        val passId = readAutofillId(EXTRA_AUTOFILL_PASSWORD_ID)
        val presentation = RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
            setTextViewText(R.id.autofill_title, account.serviceName)
            setTextViewText(R.id.autofill_subtitle, account.username)
        }
        val ds = Dataset.Builder(presentation)
        userId?.let { ds.setValue(it, AutofillValue.forText(account.username)) }
        passId?.let { ds.setValue(it, AutofillValue.forText(account.password)) }

        val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, ds.build())
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun finishWithUnlockedAutofillResponse() {
        val userId = readAutofillId(EXTRA_AUTOFILL_USERNAME_ID)
        val passId = readAutofillId(EXTRA_AUTOFILL_PASSWORD_ID)
        val domain = intent.getStringExtra(EXTRA_AUTOFILL_DOMAIN).orEmpty()
        val appPkg = intent.getStringExtra(EXTRA_AUTOFILL_PACKAGE).orEmpty()

        val matches = VaultSessionStore.accounts.value.filter { acc ->
            DomainMatcher.matchesPackageOrDomain(appPkg, domain, acc)
        }.ifEmpty { VaultSessionStore.accounts.value.take(6) }

        val responseBuilder = FillResponse.Builder()
        for (acc in matches) {
            val presentation = RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
                setTextViewText(R.id.autofill_title, acc.serviceName)
                setTextViewText(R.id.autofill_subtitle, acc.username)
            }
            val ds = Dataset.Builder(presentation)
            userId?.let { ds.setValue(it, AutofillValue.forText(acc.username)) }
            passId?.let { ds.setValue(it, AutofillValue.forText(acc.password)) }
            responseBuilder.addDataset(ds.build())
        }

        val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, responseBuilder.build())
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun cancelRequest(action: String) {
        if (action == ACTION_AUTOFILL_UNLOCK || action == ACTION_AUTOFILL_PICK) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val resultIntent = Intent()
            if (action == ACTION_CREATE_PASSKEY || action == ACTION_CREATE_PASSWORD) {
                PendingIntentHandler.setCreateCredentialException(
                    resultIntent,
                    CreateCredentialCancellationException("Cancelado por el usuario.")
                )
            } else {
                PendingIntentHandler.setGetCredentialException(
                    resultIntent,
                    GetCredentialCancellationException("Cancelado por el usuario.")
                )
            }
            setResult(Activity.RESULT_OK, resultIntent)
        } else {
            setResult(Activity.RESULT_CANCELED)
        }
        finish()
    }

    private suspend fun handleConfirmSuspend(action: String, passphrase: String): String? {
        if (!VaultSessionStore.unlocked.value) {
            val unlockErr = runCatching {
                repository.unlockOrInitializeLocalVault(passphrase)
            }.exceptionOrNull()
            if (unlockErr != null) {
                return unlockErr.message ?: "Frase de cifrado incorrecta."
            }
        }

        if (action == ACTION_AUTOFILL_UNLOCK) {
            finishWithUnlockedAutofillResponse()
            return null
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            cancelRequest(action)
            return null
        }

        return handleAndroid14CredentialAction(action)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun resolveWebAuthnOrigin(callingAppInfo: CallingAppInfo, fallbackRpId: String): String {
        val explicitOrigin = callingAppInfo.origin
        if (!explicitOrigin.isNullOrBlank()) return explicitOrigin
        val certBytes = runCatching {
            callingAppInfo.signingInfo.apkContentsSigners?.firstOrNull()?.toByteArray()
        }.getOrNull()
        if (certBytes != null) {
            val hashB64u = CryptoEngine.bytesToBase64Url(CryptoEngine.sha256(certBytes))
            return "android:apk-key-hash:$hashB64u"
        }
        return "https://$fallbackRpId"
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun handleAndroid14CredentialAction(action: String): String? {
        val resultIntent = Intent()

        when (action) {
            ACTION_UNLOCK_AND_GET_CREDENTIALS -> {
                val beginReq = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
                if (beginReq == null) {
                    cancelRequest(action)
                    return null
                }
                val beginResp = CifraClaveCredentialProviderService.buildGetCredentialResponse(this, beginReq)
                PendingIntentHandler.setBeginGetCredentialResponse(resultIntent, beginResp)
            }

            ACTION_CREATE_PASSKEY -> {
                val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
                val pkReq = req?.callingRequest as? CreatePublicKeyCredentialRequest
                if (pkReq == null) {
                    cancelRequest(action)
                    return null
                }
                val parsed = Json.parseToJsonElement(pkReq.requestJson) as JsonObject
                val rpObj = parsed["rp"]?.jsonObject
                val userObj = parsed["user"]?.jsonObject
                val rpId = rpObj?.get("id")?.jsonPrimitive?.content ?: "unknown.local"
                val rpName = rpObj?.get("name")?.jsonPrimitive?.content ?: rpId
                val username = userObj?.get("name")?.jsonPrimitive?.content ?: "usuario"
                val displayName = userObj?.get("displayName")?.jsonPrimitive?.content ?: username
                val userHandle = userObj?.get("id")?.jsonPrimitive?.content
                val challenge = parsed["challenge"]?.jsonPrimitive?.content ?: ""

                val created = PasskeyCrypto.generateSoftwarePasskey(
                    rpId = rpId,
                    rpName = rpName,
                    serviceUrl = "https://$rpId",
                    username = username,
                    userDisplayName = displayName,
                    userHandleB64u = userHandle,
                    challengeB64u = challenge,
                    originForClientData = resolveWebAuthnOrigin(req.callingAppInfo, rpId)
                )
                VaultSessionStore.upsertPasskey(created.record)
                repository.persistActiveSessionToLocalBundle()

                PendingIntentHandler.setCreateCredentialResponse(
                    resultIntent,
                    CreatePublicKeyCredentialResponse(created.registrationResponseJson)
                )
            }

            ACTION_CREATE_PASSWORD -> {
                val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
                val pwReq = req?.callingRequest as? CreatePasswordRequest
                if (pwReq == null) {
                    cancelRequest(action)
                    return null
                }
                val domain = req.callingAppInfo.origin?.removePrefix("https://")?.substringBefore("/")
                    ?: req.callingAppInfo.packageName
                val newAcc = AccountRecord(
                    id = "acc-" + UUID.randomUUID().toString().take(8),
                    serviceName = domain,
                    serviceUrl = "https://$domain",
                    domain = domain,
                    username = pwReq.id,
                    password = pwReq.password
                )
                VaultSessionStore.upsertAccount(newAcc)
                repository.persistActiveSessionToLocalBundle()
                PendingIntentHandler.setCreateCredentialResponse(resultIntent, CreatePasswordResponse())
            }

            ACTION_GET_PASSKEY -> {
                val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
                val pkOption = req?.credentialOptions?.filterIsInstance<GetPublicKeyCredentialOption>()?.firstOrNull()
                val credId = intent.getStringExtra(EXTRA_CREDENTIAL_ID)
                val passkey = VaultSessionStore.passkeys.value.find { it.credentialId == credId }
                if (pkOption == null || passkey == null) {
                    cancelRequest(action)
                    return null
                }
                val parsed = Json.parseToJsonElement(pkOption.requestJson) as JsonObject
                val challenge = parsed["challenge"]?.jsonPrimitive?.content ?: ""
                val signed = PasskeyCrypto.signAssertion(
                    passkey = passkey,
                    challengeB64u = challenge,
                    origin = resolveWebAuthnOrigin(req.callingAppInfo, passkey.rpId),
                    clientDataHashOverride = pkOption.clientDataHash
                )
                VaultSessionStore.incrementPasskeySignCount(passkey.credentialId, signed.nextSignCount)
                repository.persistActiveSessionToLocalBundle()
                PendingIntentHandler.setGetCredentialResponse(
                    resultIntent,
                    GetCredentialResponse(PublicKeyCredential(signed.authenticationResponseJson))
                )
            }

            ACTION_GET_PASSWORD -> {
                val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
                val pwOption = req?.credentialOptions?.filterIsInstance<GetPasswordOption>()?.firstOrNull()
                val accId = intent.getStringExtra(EXTRA_ACCOUNT_ID)
                val account = VaultSessionStore.accounts.value.find { it.id == accId }
                if (pwOption == null || account == null) {
                    cancelRequest(action)
                    return null
                }
                PendingIntentHandler.setGetCredentialResponse(
                    resultIntent,
                    GetCredentialResponse(PasswordCredential(account.username, account.password))
                )
            }
        }

        setResult(Activity.RESULT_OK, resultIntent)
        finish()
        return null
    }
}
