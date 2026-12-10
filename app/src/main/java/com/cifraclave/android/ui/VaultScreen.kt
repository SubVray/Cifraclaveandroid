package com.cifraclave.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.PasswordGeneratorEngine
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.data.DomainMatcher
import com.cifraclave.android.data.VaultCategory
import com.cifraclave.android.ui.theme.SemanticColors
import java.util.UUID

private enum class StrengthFilter(val label: String) {
    ALL("Todas"),
    STRONG("Fuertes"),
    REVIEW("Revisar")
}

private enum class VaultSort(val label: String) {
    RECENT("Más recientes"),
    ALPHA("Alfabético"),
    STRENGTH("Mayor fortaleza")
}

@Composable
fun VaultScreen(
    modifier: Modifier = Modifier,
    accounts: List<AccountRecord>,
    activeTemplatesCount: Int,
    onCopy: (String, String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEditAccount: (AccountRecord) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onImportCsv: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(VaultCategory.ALL) }
    var strengthFilter by remember { mutableStateOf(StrengthFilter.ALL) }
    var sortOption by remember { mutableStateOf(VaultSort.RECENT) }
    var deleteCandidate by remember { mutableStateOf<AccountRecord?>(null) }

    val avgStrength = remember(accounts) {
        if (accounts.isEmpty()) 0
        else accounts.map { PasswordGeneratorEngine.evaluateStrength(it.password).score }.average().toInt()
    }

    val filtered = remember(accounts, searchQuery, selectedCategory, strengthFilter, sortOption) {
        val q = searchQuery.trim().lowercase()
        val base = accounts.filter { acc ->
            val matchesQuery = q.isBlank() ||
                acc.serviceName.lowercase().contains(q) ||
                acc.domain.lowercase().contains(q) ||
                acc.username.lowercase().contains(q)
            val matchesCat = when (selectedCategory) {
                VaultCategory.ALL -> true
                VaultCategory.FAVORITES -> acc.isFavorite
                else -> VaultCategory.fromKey(acc.category) == selectedCategory
            }
            val strength = PasswordGeneratorEngine.evaluateStrength(acc.password)
            val matchesStrength = when (strengthFilter) {
                StrengthFilter.ALL -> true
                StrengthFilter.STRONG -> !strength.isWeak
                StrengthFilter.REVIEW -> strength.isWeak
            }
            matchesQuery && matchesCat && matchesStrength
        }
        when (sortOption) {
            VaultSort.RECENT -> base.sortedByDescending { it.updatedAt }
            VaultSort.ALPHA -> base.sortedBy { it.serviceName.lowercase() }
            VaultSort.STRENGTH -> base.sortedByDescending { PasswordGeneratorEngine.evaluateStrength(it.password).score }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Summary header (4 metrics)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatCard(
                        modifier = Modifier.weight(1f),
                        title = "Cuentas",
                        value = "${accounts.size}",
                        subtitle = "en bóveda"
                    )
                    SummaryStatCard(
                        modifier = Modifier.weight(1f),
                        title = "Fortaleza prom.",
                        value = if (accounts.isEmpty()) "—" else "$avgStrength%",
                        subtitle = if (avgStrength >= 70) "Saludable" else "Mejorable"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatCard(
                        modifier = Modifier.weight(1f),
                        title = "Plantillas",
                        value = "$activeTemplatesCount",
                        subtitle = "activas"
                    )
                    SummaryStatCard(
                        modifier = Modifier.weight(1f),
                        title = "Cifrado",
                        value = "AES-256",
                        subtitle = "GCM · RAM"
                    )
                }
            }
        }

        // Search & Google CSV import
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por servicio, dominio o usuario...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onImportCsv,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importar CSV de Google Passwords")
                }
            }
        }

        // Category filter chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(VaultCategory.entries) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) }
                    )
                }
            }
        }

        // Strength filter + Sort chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(StrengthFilter.entries) { sf ->
                        FilterChip(
                            selected = strengthFilter == sf,
                            onClick = { strengthFilter = sf },
                            label = { Text("Fortaleza: ${sf.label}") }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VaultSort.entries) { sort ->
                        AssistChip(
                            onClick = { sortOption = sort },
                            label = {
                                Text(
                                    text = if (sortOption == sort) "✓ ${sort.label}" else sort.label,
                                    fontWeight = if (sortOption == sort) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (accounts.isEmpty()) {
                            "Tu bóveda está vacía. Pulsa + para agregar una contraseña, genera una en el Generador o importa tu CSV de Google."
                        } else {
                            "No hay cuentas que coincidan con los filtros seleccionados."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { acc ->
                VaultAccountCard(
                    account = acc,
                    onCopy = onCopy,
                    onToggleFavorite = { onToggleFavorite(acc.id) },
                    onEdit = { onEditAccount(acc) },
                    onDeleteRequest = { deleteCandidate = acc }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Eliminar contraseña") },
            text = { Text("¿Eliminar la cuenta \"${candidate.serviceName}\" (${candidate.username}) de tu bóveda cifrada?") },
            confirmButton = {
                Button(onClick = {
                    onDeleteAccount(candidate.id)
                    deleteCandidate = null
                }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun SummaryStatCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VaultAccountCard(
    account: AccountRecord,
    onCopy: (String, String) -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    var reveal by remember(account.id) { mutableStateOf(false) }
    var showNotes by remember(account.id) { mutableStateOf(false) }
    val strength = remember(account.password) {
        PasswordGeneratorEngine.evaluateStrength(account.password)
    }
    val strengthColor = when {
        strength.score >= 80 -> SemanticColors.Success
        strength.score >= 55 -> SemanticColors.Info
        strength.score >= 35 -> SemanticColors.Warning
        else -> SemanticColors.Danger
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(account.serviceName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                        Surface(
                            color = strengthColor.copy(alpha = 0.14f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = strength.label,
                                color = strengthColor,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "${account.username} · ${account.domain}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${VaultCategory.fromKey(account.category).label} · ${account.hashAlgorithm}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (account.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Favorita",
                        tint = if (account.isFavorite) SemanticColors.Warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = if (reveal) account.password else "••••••••••••••••",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    IconButton(onClick = { reveal = !reveal }) {
                        Icon(
                            if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Ver u ocultar contraseña"
                        )
                    }
                    IconButton(onClick = { onCopy("Usuario", account.username) }) {
                        Icon(Icons.Default.Person, contentDescription = "Copiar usuario")
                    }
                    IconButton(onClick = { onCopy("Contraseña", account.password) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copiar contraseña")
                    }
                }
                Row {
                    if (account.notes.isNotBlank()) {
                        IconButton(onClick = { showNotes = !showNotes }) {
                            Icon(
                                if (showNotes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Ver notas cifradas"
                            )
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar")
                    }
                    IconButton(onClick = onDeleteRequest) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Eliminar",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showNotes && account.notes.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Notas cifradas:\n${account.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AccountEditorDialog(
    initial: AccountRecord? = null,
    prefillPassword: String = "",
    prefillDomain: String = "",
    prefillAlgorithm: String = "PBKDF2-SHA256",
    onDismiss: () -> Unit,
    onSave: (AccountRecord) -> Unit
) {
    var serviceName by remember { mutableStateOf(initial?.serviceName ?: "") }
    var domain by remember { mutableStateOf(initial?.domain ?: prefillDomain) }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: prefillPassword) }
    var category by remember { mutableStateOf(VaultCategory.fromKey(initial?.category)) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var isFavorite by remember { mutableStateOf(initial?.isFavorite ?: false) }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva contraseña" else "Editar contraseña") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                Text("Categoría", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VaultCategory.assignableCategories) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas cifradas (opcional)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                FilterChip(
                    selected = isFavorite,
                    onClick = { isFavorite = !isFavorite },
                    label = { Text(if (isFavorite) "★ Marcada como favorita" else "☆ Marcar como favorita") }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = username.isNotBlank() && password.isNotBlank(),
                onClick = {
                    val normalizedDomain = DomainMatcher.normalizeHost(domain).ifBlank {
                        serviceName.lowercase().replace(" ", "") + ".com"
                    }
                    val now = System.currentTimeMillis()
                    val draft = AccountRecord(
                        id = initial?.id ?: "acc-${UUID.randomUUID().toString().take(10)}",
                        serviceName = serviceName.trim().ifBlank { normalizedDomain },
                        serviceUrl = if (normalizedDomain.contains(".")) "https://$normalizedDomain" else "https://$normalizedDomain.app",
                        domain = normalizedDomain,
                        username = username.trim(),
                        category = category.key,
                        password = password,
                        hashAlgorithm = initial?.hashAlgorithm ?: prefillAlgorithm,
                        prefixLabel = initial?.prefixLabel ?: "Android",
                        notes = notes.trim(),
                        isFavorite = isFavorite,
                        createdAt = initial?.createdAt ?: now,
                        updatedAt = now
                    )
                    onSave(PasswordGeneratorEngine.sealAccountHash(draft))
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
