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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.PasskeyCrypto
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.PasskeyRecord
import com.cifraclave.android.data.VaultRepository
import com.cifraclave.android.data.VaultSessionStore
import kotlinx.coroutines.launch
import java.util.UUID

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
            val colors = lightColorScheme(
                primary = Color(0xFF2563EB),
                onPrimary = Color.White,
                background = Color(0xFFF7F8FA),
                surface = Color.White
            )
            MaterialTheme(colorScheme = colors) {
                CifraClaveNativeApp(repository = repository)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CifraClaveNativeApp(repository: VaultRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isUnlocked by VaultSessionStore.unlocked.collectAsState()
    val accounts by VaultSessionStore.accounts.collectAsState()
    val passkeys by VaultSessionStore.passkeys.collectAsState()

    var hasBundle by remember { mutableStateOf(repository.hasLocalEncryptedBundle()) }
    var passphrase by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showAddPasskeyDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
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
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val serialized = repository.persistActiveSessionToLocalBundle()
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(serialized) }
                Toast.makeText(context, "Bóveda cifrada exportada para sincronizar con PC.", Toast.LENGTH_LONG).show()
            }.onFailure {
                errorMsg = it.message ?: "Error al exportar."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("CifraClave", fontWeight = FontWeight.Bold) },
                actions = {
                    if (isUnlocked) {
                        TextButton(onClick = { VaultSessionStore.lock() }) {
                            Text("Bloquear")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (isUnlocked && (selectedTab == 0 || selectedTab == 1)) {
                FloatingActionButton(
                    onClick = {
                        if (selectedTab == 0) showAddAccountDialog = true
                        else showAddPasskeyDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = if (selectedTab == 0) "Agregar contraseña" else "Crear Passkey"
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
                        label = { Text("Bóveda") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Fingerprint, contentDescription = null) },
                        label = { Text("Passkeys") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Sistema") }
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
                onImportFile = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                onUnlock = {
                    scope.launch {
                        runCatching {
                            repository.unlockOrInitializeLocalVault(passphrase)
                            hasBundle = true
                            passphrase = ""
                            errorMsg = null
                        }.onFailure {
                            errorMsg = it.message ?: "Frase de cifrado incorrecta."
                        }
                    }
                }
            )
        } else {
            when (selectedTab) {
                0 -> VaultTab(
                    modifier = Modifier.padding(padding),
                    accounts = accounts,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onCopy = { label, text -> copyToClipboard(context, label, text) }
                )
                1 -> PasskeysTab(
                    modifier = Modifier.padding(padding),
                    passkeys = passkeys,
                    onCopy = { label, text -> copyToClipboard(context, label, text) }
                )
                else -> SystemSettingsTab(
                    modifier = Modifier.padding(padding),
                    firebaseReady = repository.isFirebaseConfigured(),
                    onImportFile = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    onExportFile = { exportLauncher.launch("cifraclave-android.cifraclave-sync.json") },
                    onOpenAutofillSettings = { openAndroidAutofillSettings(context) },
                    onOpenCredentialSettings = { openAndroidCredentialSettings(context) }
                )
            }
        }
    }

    if (showAddAccountDialog) {
        AddAccountDialog(
            onDismiss = { showAddAccountDialog = false },
            onSave = { serviceName, domainInput, username, password ->
                scope.launch {
                    runCatching {
                        val normalizedDomain = DomainMatcher.normalizeHost(domainInput).ifBlank {
                            serviceName.lowercase().replace(" ", "") + ".com"
                        }
                        val record = AccountRecord(
                            id = "acc-${UUID.randomUUID()}",
                            serviceName = serviceName.trim().ifBlank { normalizedDomain },
                            serviceUrl = "https://$normalizedDomain",
                            domain = normalizedDomain,
                            username = username.trim(),
                            category = "other",
                            password = password,
                            hashAlgorithm = "AES-256-GCM",
                            prefixLabel = "Android"
                        )
                        VaultSessionStore.upsertAccount(record)
                        repository.persistActiveSessionToLocalBundle()
                        showAddAccountDialog = false
                        Toast.makeText(context, "Contraseña guardada y cifrada.", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "No se pudo guardar.", Toast.LENGTH_LONG).show()
                    }
                }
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
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (hasBundle) "Desbloquea tu bóveda cifrada" else "Activa tu bóveda en Android",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (hasBundle) {
                "Ingresa tu frase de cifrado para activar el autorrelleno nativo de contraseñas y el guardado de Passkeys de otras cuentas."
            } else {
                "Importa tu archivo .cifraclave-sync.json desde PC/Web o define una frase maestra (mín. 6 caracteres) para crear tu bóveda local cifrada."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF475569)
        )

        OutlinedTextField(
            value = passphrase,
            onValueChange = onPassphraseChange,
            label = { Text(if (hasBundle) "Frase de cifrado" else "Nueva frase maestra (mín. 6 caracteres)") },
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
            Text(text = errorMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun VaultTab(
    modifier: Modifier,
    accounts: List<AccountRecord>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onCopy: (String, String) -> Unit
) {
    val filtered = remember(accounts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) accounts
        else accounts.filter {
            it.serviceName.lowercase().contains(q) ||
                it.domain.lowercase().contains(q) ||
                it.username.lowercase().contains(q)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Buscar cuenta, dominio o usuario...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        )
        if (filtered.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text(
                    text = "Aún no hay contraseñas aquí. Pulsa + para agregar una o inicia sesión en cualquier app para guardarla automáticamente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF475569),
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { acc ->
                    var reveal by remember(acc.id) { mutableStateOf(false) }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(acc.serviceName, fontWeight = FontWeight.SemiBold)
                                    Text(acc.username, style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
                                }
                                Row {
                                    IconButton(onClick = { reveal = !reveal }) {
                                        Icon(
                                            if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Mostrar contraseña"
                                        )
                                    }
                                    IconButton(onClick = { onCopy("Contraseña", acc.password) }) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copiar contraseña")
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (reveal) acc.password else "••••••••••••••••",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasskeysTab(
    modifier: Modifier,
    passkeys: List<PasskeyRecord>,
    onCopy: (String, String) -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEFF6FF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Passkeys de otras cuentas (Chrome, Google, GitHub, apps): al activar CifraClave en Ajustes → Proveedor de Passkeys (Android 14+), Android ofrecerá guardarlas y firmarlas aquí automáticamente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF1E3A8A),
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
        items(passkeys, key = { it.id }) { pk ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pk.rpName.ifBlank { pk.rpId }, fontWeight = FontWeight.SemiBold)
                        Text("${pk.username} · ${pk.rpId}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
                        Text(
                            "ES256 (P-256) · ${pk.signCount} firmas",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF059669)
                        )
                    }
                    IconButton(onClick = { onCopy("Credential ID", pk.credentialId) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copiar ID")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddAccountDialog(
    onDismiss: () -> Unit,
    onSave: (serviceName: String, domain: String, username: String, password: String) -> Unit
) {
    var serviceName by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva contraseña") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = serviceName,
                    onValueChange = { serviceName = it },
                    label = { Text("Servicio (ej. GitHub)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = { Text("Dominio (ej. github.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Usuario o correo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Mostrar contraseña"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = username.isNotBlank() && password.isNotBlank(),
                onClick = { onSave(serviceName, domain, username, password) }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun AddPasskeyDialog(
    onDismiss: () -> Unit,
    onCreate: (serviceName: String, rpId: String, username: String) -> Unit
) {
    var serviceName by remember { mutableStateOf("") }
    var rpId by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva Passkey (ES256)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = serviceName,
                    onValueChange = { serviceName = it },
                    label = { Text("Servicio (ej. Google, GitHub)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rpId,
                    onValueChange = { rpId = it },
                    label = { Text("Dominio RP ID (ej. github.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Cuenta / usuario") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = rpId.isNotBlank() && username.isNotBlank(),
                onClick = { onCreate(serviceName, rpId, username) }
            ) {
                Text("Crear y cifrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun SystemSettingsTab(
    modifier: Modifier,
    firebaseReady: Boolean,
    onImportFile: () -> Unit,
    onExportFile: () -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialSettings: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Servicios nativos de Android", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Button(onClick = onOpenAutofillSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Activar Autorrelleno en Ajustes de Android")
        }
        Button(onClick = onOpenCredentialSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Activar Proveedor de Passkeys (Android 14+)")
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Sincronización cifrada (Web ↔ PC ↔ Android)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = onImportFile, modifier = Modifier.fillMaxWidth()) {
            Text("Importar .cifraclave-sync.json")
        }
        OutlinedButton(onClick = onExportFile, modifier = Modifier.fillMaxWidth()) {
            Text("Exportar cambios cifrados (.json)")
        }
        Text(
            text = if (firebaseReady) {
                "Firebase configurado: listo para sincronizar con ${BuildConfig.FIREBASE_PROJECT_ID}."
            } else {
                "Modo local cifrado activo. Para sincronizar en tiempo real con Firebase, añade app/google-services.json y recompila."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF64748B)
        )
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
