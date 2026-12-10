package com.cifraclave.android.ui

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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cifraclave.android.data.PasskeyRecord
import com.cifraclave.android.ui.theme.SemanticColors

@Composable
fun PasskeysScreen(
    modifier: Modifier = Modifier,
    passkeys: List<PasskeyRecord>,
    onCopy: (String, String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeletePasskey: (String) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialSettings: () -> Unit
) {
    var deleteCandidate by remember { mutableStateOf<PasskeyRecord?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Banner + direct Android settings shortcuts
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Proveedor nativo de Passkeys (Android 14+)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Guarda Passkeys de otras cuentas (Google, GitHub, apps) con llaves ECDSA P-256 (ES256) y fírmalas incluso si la bóveda está bloqueada.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenCredentialSettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Ajustes Passkeys", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenAutofillSettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Autorrelleno", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (passkeys.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Aún no tienes Passkeys guardadas. Pulsa + para crear una manualmente o guarda una desde Chrome o cualquier app compatible.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(passkeys, key = { it.id }) { pk ->
                val originLabel = when (pk.origin.lowercase()) {
                    "web", "web-vault" -> "Web"
                    "extension", "chrome-extension", "edge-extension" -> "Extensión PC"
                    else -> "Android"
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = pk.rpName.ifBlank { pk.rpId },
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            text = originLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${pk.username} · ${pk.rpId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "ES256 (COSE ${pk.algorithm}) · ${pk.signCount} firmas",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SemanticColors.Success
                                )
                            }
                            Row {
                                IconButton(onClick = { onToggleFavorite(pk.id) }) {
                                    Icon(
                                        imageVector = if (pk.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Favorita",
                                        tint = if (pk.isFavorite) SemanticColors.Warning else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onCopy("Credential ID", pk.credentialId) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copiar Credential ID")
                                }
                                IconButton(onClick = { deleteCandidate = pk }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Eliminar Passkey",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    deleteCandidate?.let { pk ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Eliminar Passkey") },
            text = { Text("¿Eliminar la Passkey de ${pk.rpName.ifBlank { pk.rpId }} (${pk.username})?") },
            confirmButton = {
                Button(onClick = {
                    onDeletePasskey(pk.id)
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
fun AddPasskeyDialog(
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
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
