package com.cifraclave.android.services

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.cifraclave.android.R
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.VaultRepository
import com.cifraclave.android.data.VaultSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Native Android System AutofillService for passwords across Chrome, Edge, and native apps.
 * Supports:
 * - Direct password & username autofill when unlocked
 * - Inline unlock-and-fill (EXTRA_AUTHENTICATION_RESULT) when locked
 * - Fallback manual vault picker when an app package doesn't match a domain automatically
 * - Automatic encrypted saving of newly entered credentials via onSaveRequest
 */
class CifraClaveAutofillService : AutofillService() {

    private data class ParsedForm(
        var usernameId: AutofillId? = null,
        var passwordId: AutofillId? = null,
        var usernameValue: String? = null,
        var passwordValue: String? = null,
        var webDomain: String? = null,
        var appPackage: String? = null
    )

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: run {
            callback.onSuccess(null)
            return
        }

        val form = ParsedForm(appPackage = structure.activityComponent?.packageName)
        for (i in 0 until structure.windowNodeCount) {
            traverseNode(structure.getWindowNodeAt(i).rootViewNode, form)
        }

        val targetIds = listOfNotNull(form.usernameId, form.passwordId).toTypedArray()
        if (targetIds.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val responseBuilder = FillResponse.Builder()

        if (!VaultSessionStore.unlocked.value) {
            val unlockIntent = Intent(this, CredentialProviderActivity::class.java).apply {
                action = CredentialProviderActivity.ACTION_AUTOFILL_UNLOCK
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_USERNAME_ID, form.usernameId)
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_PASSWORD_ID, form.passwordId)
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_DOMAIN, form.webDomain ?: "")
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_PACKAGE, form.appPackage ?: "")
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                1001,
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val presentation = RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
                setTextViewText(R.id.autofill_title, "Desbloquear CifraClave")
                setTextViewText(R.id.autofill_subtitle, "Toca para desbloquear y autorrellenar")
            }
            responseBuilder.setAuthentication(targetIds, pendingIntent.intentSender, presentation)
            callback.onSuccess(responseBuilder.build())
            return
        }

        val matches = VaultSessionStore.accounts.value.filter { account ->
            DomainMatcher.matchesPackageOrDomain(form.appPackage, form.webDomain, account)
        }.take(6)

        for (account in matches) {
            val presentation = RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
                setTextViewText(R.id.autofill_title, account.serviceName)
                setTextViewText(R.id.autofill_subtitle, account.username)
            }
            val datasetBuilder = Dataset.Builder(presentation)
            form.usernameId?.let { id ->
                datasetBuilder.setValue(id, AutofillValue.forText(account.username))
            }
            form.passwordId?.let { id ->
                datasetBuilder.setValue(id, AutofillValue.forText(account.password))
            }
            responseBuilder.addDataset(datasetBuilder.build())
        }

        // Always include a manual picker dataset so any saved account can be filled even if package name differs
        if (VaultSessionStore.accounts.value.isNotEmpty()) {
            val pickIntent = Intent(this, CredentialProviderActivity::class.java).apply {
                action = CredentialProviderActivity.ACTION_AUTOFILL_PICK
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_USERNAME_ID, form.usernameId)
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_PASSWORD_ID, form.passwordId)
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_DOMAIN, form.webDomain ?: "")
                putExtra(CredentialProviderActivity.EXTRA_AUTOFILL_PACKAGE, form.appPackage ?: "")
            }
            val pickPending = PendingIntent.getActivity(
                this,
                1002,
                pickIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val pickPresentation = RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
                setTextViewText(R.id.autofill_title, "Buscar en CifraClave...")
                setTextViewText(R.id.autofill_subtitle, "Elegir otra contraseña de tu bóveda")
            }
            val pickerDataset = Dataset.Builder(pickPresentation)
                .setAuthentication(pickPending.intentSender)
            form.usernameId?.let { id -> pickerDataset.setValue(id, null) }
            form.passwordId?.let { id -> pickerDataset.setValue(id, null) }
            responseBuilder.addDataset(pickerDataset.build())
        }

        if (form.passwordId != null) {
            responseBuilder.setSaveInfo(
                SaveInfo.Builder(
                    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD,
                    targetIds
                ).build()
            )
        }

        callback.onSuccess(responseBuilder.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null || !VaultSessionStore.unlocked.value) {
            callback.onSuccess()
            return
        }

        val form = ParsedForm(appPackage = structure.activityComponent?.packageName)
        for (i in 0 until structure.windowNodeCount) {
            traverseNode(structure.getWindowNodeAt(i).rootViewNode, form)
        }

        val password = form.passwordValue?.trim().orEmpty()
        if (password.isBlank()) {
            callback.onSuccess()
            return
        }

        val username = form.usernameValue?.trim().orEmpty().ifBlank { "usuario" }
        val domain = DomainMatcher.normalizeHost(form.webDomain)
            .ifBlank { form.appPackage ?: "android.app" }

        val record = AccountRecord(
            id = "acc-" + UUID.randomUUID().toString().take(8),
            serviceName = domain.substringBefore(".").replaceFirstChar { it.uppercase() },
            serviceUrl = if (domain.contains(".")) "https://$domain" else "https://$domain.app",
            domain = domain,
            username = username,
            password = password,
            prefixLabel = "Android Autofill"
        )
        VaultSessionStore.upsertAccount(record)
        val repo = VaultRepository(applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                repo.persistActiveSessionToLocalBundle()
            }.onSuccess {
                callback.onSuccess()
            }.onFailure { err ->
                callback.onFailure(err.message ?: "No se pudo cifrar y guardar la contraseña.")
            }
        }
    }

    private fun traverseNode(node: AssistStructure.ViewNode?, form: ParsedForm) {
        if (node == null) return
        if (!node.webDomain.isNullOrBlank() && form.webDomain == null) {
            form.webDomain = node.webDomain
        }

        val hints = node.autofillHints?.map { it.lowercase() } ?: emptyList()
        val idEntry = (node.idEntry ?: "").lowercase()
        val hintText = (node.hint ?: "").lowercase()
        val htmlTag = node.htmlInfo?.tag?.lowercase() ?: ""
        val htmlAttrs = node.htmlInfo?.attributes?.associate {
            it.first.lowercase() to it.second.lowercase()
        } ?: emptyMap()
        val htmlType = htmlAttrs["type"] ?: ""
        val htmlAutocomplete = htmlAttrs["autocomplete"] ?: ""

        val inputType = node.inputType
        val isPasswordType =
            (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                (inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                (htmlTag == "input" && htmlType == "password") ||
                htmlAutocomplete.contains("password")

        val isUsernameType =
            hints.any {
                it.contains(View.AUTOFILL_HINT_USERNAME) ||
                    it.contains(View.AUTOFILL_HINT_EMAIL_ADDRESS) ||
                    it.contains("email") ||
                    it.contains("user")
            } ||
                (htmlTag == "input" && (htmlType == "email" || htmlAutocomplete.contains("username") || htmlAutocomplete.contains("email"))) ||
                idEntry.contains("email") ||
                idEntry.contains("user") ||
                hintText.contains("correo") ||
                hintText.contains("usuario") ||
                hintText.contains("email")

        val autofillId = node.autofillId
        val textVal = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
        if (autofillId != null) {
            when {
                form.passwordId == null && (
                    hints.any { it.contains(View.AUTOFILL_HINT_PASSWORD) || it.contains("pass") } ||
                        isPasswordType ||
                        idEntry.contains("pass") ||
                        hintText.contains("contrase") ||
                        hintText.contains("password")
                    ) -> {
                    form.passwordId = autofillId
                    if (!textVal.isNullOrBlank()) form.passwordValue = textVal
                }

                form.usernameId == null && isUsernameType -> {
                    form.usernameId = autofillId
                    if (!textVal.isNullOrBlank()) form.usernameValue = textVal
                }
            }
        }

        for (i in 0 until node.childCount) {
            traverseNode(node.getChildAt(i), form)
        }
    }
}
