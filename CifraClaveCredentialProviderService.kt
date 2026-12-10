package com.cifraclave.android.services

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePasswordCredentialRequest
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.VaultSessionStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Native Android 14+ (API 34+) Credential Provider Service.
 * Lets Chrome, Edge, and native apps save Passkeys from other accounts into CifraClave
 * and sign in with saved Passkeys or passwords (including unlock via AuthenticationAction when locked).
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class CifraClaveCredentialProviderService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>
    ) {
        val action = when (request) {
            is BeginCreatePublicKeyCredentialRequest -> CredentialProviderActivity.ACTION_CREATE_PASSKEY
            is BeginCreatePasswordCredentialRequest -> CredentialProviderActivity.ACTION_CREATE_PASSWORD
            else -> {
                callback.onError(CreateCredentialUnknownException("Tipo de credencial no soportado."))
                return
            }
        }

        val intent = Intent(this, CredentialProviderActivity::class.java).apply {
            this.action = action
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val description = if (VaultSessionStore.unlocked.value) {
            "Guardar Passkey/clave cifrada AES-256-GCM en tu bóveda"
        } else {
            "Desbloquear CifraClave y guardar cifrado en tu bóveda"
        }

        val entry = CreateEntry.Builder(
            accountName = "Bóveda CifraClave",
            pendingIntent = pendingIntent
        )
            .setDescription(description)
            .setPublicKeyCredentialCount(VaultSessionStore.passkeys.value.size)
            .setPasswordCredentialCount(VaultSessionStore.accounts.value.size)
            .build()

        callback.onResult(
            BeginCreateCredentialResponse.Builder()
                .setCreateEntries(listOf(entry))
                .build()
        )
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>
    ) {
        if (!VaultSessionStore.unlocked.value) {
            // Official Android 14+ AuthenticationAction: keeps CifraClave visible in the system sheet while locked
            val unlockIntent = Intent(this, CredentialProviderActivity::class.java).apply {
                action = CredentialProviderActivity.ACTION_UNLOCK_AND_GET_CREDENTIALS
            }
            val pi = PendingIntent.getActivity(
                this,
                3001,
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val authAction = AuthenticationAction(
                title = "Desbloquear CifraClave",
                pendingIntent = pi
            )
            callback.onResult(
                BeginGetCredentialResponse.Builder()
                    .addAuthenticationAction(authAction)
                    .build()
            )
            return
        }

        val response = buildGetCredentialResponse(this, request)
        callback.onResult(response)
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>
    ) {
        callback.onResult(null)
    }

    companion object {
        fun buildGetCredentialResponse(
            context: android.content.Context,
            request: BeginGetCredentialRequest
        ): BeginGetCredentialResponse {
            val responseBuilder = BeginGetCredentialResponse.Builder()
            var reqCode = 2000

            for (option in request.beginGetCredentialOptions) {
                when (option) {
                    is BeginGetPublicKeyCredentialOption -> {
                        val rpId = extractRpId(option.requestJson)
                        val matchingPasskeys = VaultSessionStore.passkeys.value.filter { pk ->
                            rpId.isBlank() || DomainMatcher.matchesDomain(rpId, pk.rpId)
                        }
                        for (pk in matchingPasskeys) {
                            val intent = Intent(context, CredentialProviderActivity::class.java).apply {
                                action = CredentialProviderActivity.ACTION_GET_PASSKEY
                                putExtra(CredentialProviderActivity.EXTRA_CREDENTIAL_ID, pk.credentialId)
                            }
                            val pi = PendingIntent.getActivity(
                                context,
                                reqCode++,
                                intent,
                                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                            )
                            responseBuilder.addCredentialEntry(
                                PublicKeyCredentialEntry.Builder(
                                    context = context,
                                    username = pk.username,
                                    pendingIntent = pi,
                                    beginGetPublicKeyCredentialOption = option
                                )
                                    .setDisplayName(pk.rpName)
                                    .build()
                            )
                        }
                    }

                    is BeginGetPasswordOption -> {
                        val callingPkg = request.callingAppInfo?.packageName
                        val matchingAccounts = VaultSessionStore.accounts.value.filter { acc ->
                            DomainMatcher.matchesPackageOrDomain(callingPkg, null, acc)
                        }.ifEmpty { VaultSessionStore.accounts.value.take(5) }

                        for (acc in matchingAccounts) {
                            val intent = Intent(context, CredentialProviderActivity::class.java).apply {
                                action = CredentialProviderActivity.ACTION_GET_PASSWORD
                                putExtra(CredentialProviderActivity.EXTRA_ACCOUNT_ID, acc.id)
                            }
                            val pi = PendingIntent.getActivity(
                                context,
                                reqCode++,
                                intent,
                                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                            )
                            responseBuilder.addCredentialEntry(
                                PasswordCredentialEntry.Builder(
                                    context = context,
                                    username = acc.username,
                                    pendingIntent = pi,
                                    beginGetPasswordOption = option
                                )
                                    .setDisplayName(acc.serviceName)
                                    .build()
                            )
                        }
                    }
                }
            }

            return responseBuilder.build()
        }

        fun extractRpId(requestJson: String): String {
            return runCatching {
                val obj = Json.parseToJsonElement(requestJson) as JsonObject
                obj["rpId"]?.jsonPrimitive?.content
                    ?: obj["rp"]?.jsonObject?.get("id")?.jsonPrimitive?.content
                    ?: ""
            }.getOrDefault("")
        }
    }
}
