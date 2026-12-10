package com.cifraclave.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.PasskeyCrypto
import com.cifraclave.android.crypto.PasswordGeneratorEngine
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.GoogleCsvImporter
import com.cifraclave.android.data.PrefixTemplate
import com.cifraclave.android.data.VaultRepository
import com.cifraclave.android.data.VaultSessionStore
import com.cifraclave.android.ui.AccountEditorDialog
import com.cifraclave.android.ui.AddPasskeyDialog
import com.cifraclave.android.ui.AuditScreen
import com.cifraclave.android.ui.GeneratorScreen
import com.cifraclave.android.ui.PasskeysScreen
import com.cifraclave.android.ui.SyncSettingsSheet
import com.cifraclave.android.ui.TemplateEditorDialog
import com.cifraclave.android.ui.TemplatesScreen
import com.cifraclave.android.ui.VaultScreen
import com.cifraclave.android.ui.theme.CifraClaveTheme
import com.cifraclave.android.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent screenshots and recents preview leakage of sensitive passwords
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        val repository = VaultRepository(applicationContext)
        setContent {
            var themeMode by remember { mutableStateOf(ThemeMode.SYSTEM) }
            CifraClaveTheme(themeMode = themeMode) {
                CifraClaveNativeApp(
                    repository = repository,
                    themeMode = themeMode,
                    onThemeModeChange = { themeMode = it }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CifraClaveNativeApp(
    repository: VaultRepository,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isUnlocked by VaultSessionStore.unlocked.collectAsState()
    val accounts by VaultSessionStore.accounts.collectAsState()
    val passkeys by VaultSessionStore.passkeys.collectAsState()
    val templates by VaultSessionStore.prefixTemplates.collectAsState()

    var hasBundle by remember { mutableStateOf(repository.hasLocalEncryptedBundle()) }
    var passphrase by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAccountEditor by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountRecord?>(null) }
    var prefillPassword by remember { mutableStateOf("") }
    var prefillDomain by remember { mutableStateOf("") }
    var prefillAlgorithm by remember { mutableStateOf("PBKDF2-SHA256") }

    var showAddPasskeyDialog by remember { mutableStateOf(false) }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<PrefixTemplate?>(null) }
    var appliedTemplateForGenerator by remember { mutableStateOf<PrefixTemplate?>(null) }

    fun persistSafely(successToast: String? = null) {
        scope.launch {
            runCatching {
                repository.persistActiveSessionToLocalBundle()
                if (successToast != null) {
                    Toast.makeText(context, successToast, Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(context, it.message ?: "Error al guardar cifrado.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val importSyncLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("No se pudo leer el archivo.")
                val bundle = repository.importEncryptedSyncJson(raw)
                hasBundle = true
                errorMsg = null
                Toast.makeText(
                    context,
                    "Bóveda cifrada importada (${bundle.counts.accounts} claves, ${bundle.counts.passkeys} Passkeys).",
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure {
                errorMsg = it.message ?: "Archivo inválido."
                Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportSyncLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val serialized = repository.persistActiveSessionToLocalBundle()
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(serialized) }
                Toast.makeText(context, "Bóveda cifrada exportada para sincronizar con Web/PC.", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, it.message ?: "Error al exportar.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("No se pudo leer el CSV.")
                val summary = GoogleCsvImporter.parseGooglePasswordsCsv(raw, VaultSessionStore.accounts.value)
                summary.imported.forEach { VaultSessionStore.upsertAccount(it) }
                if (summary.imported.isNotEmpty()) {
                    repository.persistActiveSessionToLocalBundle()
                }
                Toast.makeText(
                    context,
                    "Importadas ${summary.imported.size} cuentas (${summary.skippedDuplicates} duplicadas omitidas, ${summary.androidAppsDetected} apps Android).",
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure {
                Toast.makeText(context, it.message ?: "Error al importar CSV.", Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("CifraClave", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Ajustes y sincronización")
                    }
                    if (isUnlocked) {
                        TextButton(onClick = { VaultSessionStore.lock() }) {
                            Text("Bloquear")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (isUnlocked && selectedTab in listOf(0, 1, 3)) {
                FloatingActionButton(
                    onClick = {
                        when (selectedTab) {
                            0 -> {
                                editingAccount = null
                                prefillPassword = ""
                                prefillDomain = ""
                                prefillAlgorithm = "PBKDF2-SHA256"
                                showAccountEditor = true
                            }
                            1 -> showAddPasskeyDialog = true
                            3 -> {
                                editingTemplate = null
                                showTemplateEditor = true
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = when (selectedTab) {
                            0 -> "Agregar contraseña"
                            1 -> "Crear Passkey"
                            else -> "Crear plantilla"
                        }
                    )
                }
            }
        },
        bottomBar = {
            if (isUnlocked) {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        label = { Text("Bóveda", maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Fingerprint, contentDescription = null) },
                        label = { Text("Passkeys", maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                        label = { Text("Generar", maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                        label = { Text("Prefijos", maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 4,
                        onClick = { selectedTab = 4 },
                        icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                        label = { Text("Auditoría", maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        if (!isUnlocked) {
            UnlockScreen(
                modifier = Modifier.padding(padding),
                hasBundle = hasBundle,
                passphrase = passphrase,
                errorMsg = errorMsg,
                onPassphraseChange = { passphrase = it },
                onImportFile = { importSyncLauncher.launch(arrayOf("application/json", "*/*")) },
                onUnlock = {
                    scope.launch {
                        runCatching {
                            repository.unlockOrInitializeLocalVault(passphrase)
                            hasBundle = true
                            passphrase = ""
                            errorMsg = null
                        }.onFailure {
                            errorMsg = it.message ?: "Frase maestra incorrecta."
                        }
                    }
                }
            )
        } else {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 220),
                label = "main_tab_crossfade"
            ) { tab ->
                when (tab) {
                    0 -> VaultScreen(
                        modifier = Modifier.padding(padding),
                        accounts = accounts,
                        activeTemplatesCount = templates.size,
                        onCopy = { label, text -> copyToClipboard(context, label, text) },
                        onToggleFavorite = { id ->
                            VaultSessionStore.toggleAccountFavorite(id)
                            persistSafely()
                        },
                        onEditAccount = { acc ->
                            editingAccount = acc
                            showAccountEditor = true
                        },
                        onDeleteAccount = { id ->
                            VaultSessionStore.deleteAccount(id)
                            persistSafely("Contraseña eliminada.")
                        },
                        onImportCsv = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*")) }
                    )
                    1 -> PasskeysScreen(
                        modifier = Modifier.padding(padding),
                        passkeys = passkeys,
                        onCopy = { label, text -> copyToClipboard(context, label, text) },
                        onToggleFavorite = { id ->
                            VaultSessionStore.togglePasskeyFavorite(id)
                            persistSafely()
                        },
                        onDeletePasskey = { id ->
                            VaultSessionStore.deletePasskey(id)
                            persistSafely("Passkey eliminada.")
                        },
                        onOpenAutofillSettings = { openAndroidAutofillSettings(context) },
                        onOpenCredentialSettings = { openAndroidCredentialSettings(context) }
                    )
                    2 -> GeneratorScreen(
                        modifier = Modifier.padding(padding),
                        templates = templates,
                        appliedTemplate = appliedTemplateForGenerator,
                        onClearAppliedTemplate = { appliedTemplateForGenerator = null },
                        onCopy = { label, text -> copyToClipboard(context, label, text) },
                        onSaveToVault = { pwd, dom, alg ->
                            editingAccount = null
                            prefillPassword = pwd
                            prefillDomain = dom
                            prefillAlgorithm = alg
                            showAccountEditor = true
                        }
                    )
                    3 -> TemplatesScreen(
                        modifier = Modifier.padding(padding),
                        templates = templates,
                        onSetDefault = { id ->
                            VaultSessionStore.setDefaultTemplate(id)
                            persistSafely("Plantilla predeterminada actualizada.")
                        },
                        onEditTemplate = { tpl ->
                            editingTemplate = tpl
                            showTemplateEditor = true
                        },
                        onDeleteTemplate = { id ->
                            VaultSessionStore.deleteTemplate(id)
                            persistSafely("Plantilla eliminada.")
                        },
                        onApplyToGenerator = { tpl ->
                            appliedTemplateForGenerator = tpl
                            selectedTab = 2
                        }
                    )
                    else -> AuditScreen(
                        modifier = Modifier.padding(padding),
                        accounts = accounts,
                        onRepairHashes = {
                            val sealed = VaultSessionStore.accounts.value.map {
                                PasswordGeneratorEngine.sealAccountHash(it)
                            }
                            VaultSessionStore.replaceAccounts(sealed)
                            persistSafely("Hashes criptográficos verificados y sellados.")
                        },
                        onEditAccount = { acc ->
                            editingAccount = acc
                            showAccountEditor = true
                        }
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        SyncSettingsSheet(
            themeMode = themeMode,
            firebaseReady = repository.isFirebaseConfigured(),
            firebaseEmail = repository.currentFirebaseEmail(),
            onThemeModeChange = onThemeModeChange,
            onImportSyncJson = {
                showSettingsSheet = false
                importSyncLauncher.launch(arrayOf("application/json", "*/*"))
            },
            onExportSyncJson = {
                showSettingsSheet = false
                exportSyncLauncher.launch("cifraclave-android.cifraclave-sync.json")
            },
            onImportGoogleCsv = {
                showSettingsSheet = false
                importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*"))
            },
            onSyncFirebase = {
                scope.launch {
                    runCatching {
                        val activePass = VaultSessionStore.currentPassphrase() ?: passphrase
                        repository.syncFromFirebase(activePass)
                        Toast.makeText(context, "Sincronización con Firebase completada.", Toast.LENGTH_LONG).show()
                        showSettingsSheet = false
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "No se pudo sincronizar con Firebase.", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onOpenAutofillSettings = { openAndroidAutofillSettings(context) },
            onOpenCredentialSettings = { openAndroidCredentialSettings(context) },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showAccountEditor) {
        AccountEditorDialog(
            initial = editingAccount,
            prefillPassword = prefillPassword,
            prefillDomain = prefillDomain,
            prefillAlgorithm = prefillAlgorithm,
            onDismiss = { showAccountEditor = false },
            onSave = { record ->
                VaultSessionStore.upsertAccount(record)
                showAccountEditor = false
                persistSafely("Contraseña guardada y cifrada.")
            }
        )
    }

    if (showAddPasskeyDialog) {
        AddPasskeyDialog(
            onDismiss = { showAddPasskeyDialog = false },
            onCreate = { serviceName, rpIdInput, username ->
                scope.launch {
                    runCatching {
                        val rpId = DomainMatcher.normalizeHost(rpIdInput)
                        require(rpId.isNotBlank()) { "Indica el dominio (ej. github.com)." }
                        val created = PasskeyCrypto.generateSoftwarePasskey(
                            rpId = rpId,
                            rpName = serviceName.trim().ifBlank { rpId },
                            serviceUrl = "https://$rpId",
                            username = username.trim(),
                            userDisplayName = username.trim()
                        )
                        VaultSessionStore.upsertPasskey(created.record)
                        repository.persistActiveSessionToLocalBundle()
                        showAddPasskeyDialog = false
                        Toast.makeText(context, "Passkey ES256 creada y cifrada.", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "No se pudo crear la Passkey.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (showTemplateEditor) {
        TemplateEditorDialog(
            initial = editingTemplate,
            onDismiss = { showTemplateEditor = false },
            onSave = { tpl ->
                VaultSessionStore.upsertTemplate(tpl)
                showTemplateEditor = false
                persistSafely("Plantilla guardada.")
            }
        )
    }
}

@Composable
private fun UnlockScreen(
    modifier: Modifier,
    hasBundle: Boolean,
    passphrase: String,
    errorMsg: String?,
    onPassphraseChange: (String) -> Unit,
    onImportFile: () -> Unit,
    onUnlock: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (hasBundle) "Desbloquea tu bóveda cifrada" else "Activa tu bóveda en Android",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (hasBundle) {
                "Ingresa tu frase maestra para descifrar tus contraseñas en memoria RAM y activar el autorrelleno y Passkeys."
            } else {
                "Importa tu archivo .cifraclave-sync.json desde Web/PC o define una frase maestra (mín. 6 caracteres) para crear tu bóveda local cifrada AES-256-GCM."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = passphrase,
            onValueChange = onPassphraseChange,
            label = { Text(if (hasBundle) "Frase maestra" else "Nueva frase maestra (mín. 6 caracteres)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onUnlock,
            enabled = passphrase.length >= 6,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (hasBundle) "Desbloquear bóveda" else "Crear bóveda local cifrada")
        }
        OutlinedButton(
            onClick = onImportFile,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (hasBundle) "Actualizar archivo .cifraclave-sync.json"
                else "Importar archivo cifrado (.cifraclave-sync.json)"
            )
        }

        if (!errorMsg.isNullOrBlank()) {
            Text(
                text = errorMsg,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, value)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "$label copiado al portapapeles.", Toast.LENGTH_SHORT).show()
}

private fun openAndroidAutofillSettings(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    runCatching { context.startActivity(intent) }
        .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
}

private fun openAndroidCredentialSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        Intent("android.settings.CREDENTIAL_PROVIDER").apply {
            data = Uri.parse("package:${context.packageName}")
        }
    } else {
        Intent(Settings.ACTION_SETTINGS)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
}
