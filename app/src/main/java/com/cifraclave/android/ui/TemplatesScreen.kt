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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.HashAlgorithmOption
import com.cifraclave.android.crypto.PrefixPosition
import com.cifraclave.android.crypto.PrefixTransform
import com.cifraclave.android.data.PrefixTemplate
import com.cifraclave.android.ui.theme.SemanticColors
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun TemplatesScreen(
    modifier: Modifier = Modifier,
    templates: List<PrefixTemplate>,
    onSetDefault: (String) -> Unit,
    onEditTemplate: (PrefixTemplate) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onApplyToGenerator: (PrefixTemplate) -> Unit
) {
    var deleteCandidate by remember { mutableStateOf<PrefixTemplate?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Crea reglas reutilizables de prefijos, posición, separador, transformación, longitud y algoritmo para aplicar en el Generador con un toque.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (templates.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No tienes plantillas de prefijos todavía. Pulsa + para crear tu primera plantilla.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(templates, key = { it.id }) { tpl ->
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
                                        text = tpl.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (tpl.isDefault) {
                                        Surface(
                                            color = SemanticColors.Success.copy(alpha = 0.15f),
                                            shape = MaterialTheme.shapes.small
                                        ) {
                                            Text(
                                                text = "Predeterminada",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SemanticColors.Success,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Prefijo: \"${tpl.prefixText}\" · ${PrefixPosition.fromKey(tpl.position).label} · Sep: \"${tpl.separator}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${PrefixTransform.fromKey(tpl.transform).label} · ${tpl.length} car. · ${tpl.algorithm}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row {
                                IconButton(onClick = { onApplyToGenerator(tpl) }) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = "Usar en generador")
                                }
                                IconButton(onClick = { onSetDefault(tpl.id) }) {
                                    Icon(
                                        imageVector = if (tpl.isDefault) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Marcar predeterminada",
                                        tint = if (tpl.isDefault) SemanticColors.Warning else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onEditTemplate(tpl) }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Editar plantilla")
                                }
                                IconButton(onClick = { deleteCandidate = tpl }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Eliminar plantilla",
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

    deleteCandidate?.let { tpl ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Eliminar plantilla") },
            text = { Text("¿Eliminar la plantilla \"${tpl.name}\"?") },
            confirmButton = {
                Button(onClick = {
                    onDeleteTemplate(tpl.id)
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
fun TemplateEditorDialog(
    initial: PrefixTemplate? = null,
    onDismiss: () -> Unit,
    onSave: (PrefixTemplate) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var prefixText by remember { mutableStateOf(initial?.prefixText ?: "") }
    var position by remember { mutableStateOf(PrefixPosition.fromKey(initial?.position)) }
    var separator by remember { mutableStateOf(initial?.separator ?: "-") }
    var transform by remember { mutableStateOf(PrefixTransform.fromKey(initial?.transform)) }
    var length by remember { mutableIntStateOf(initial?.length ?: 20) }
    var algorithm by remember {
        mutableStateOf(
            HashAlgorithmOption.entries.firstOrNull { it.label == initial?.algorithm }
                ?: HashAlgorithmOption.PBKDF2_SHA256
        )
    }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva plantilla de prefijo" else "Editar plantilla") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre de la plantilla") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prefixText,
                        onValueChange = { prefixText = it },
                        label = { Text("Texto del prefijo") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = separator,
                        onValueChange = { separator = it.take(3) },
                        label = { Text("Sep.") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Posición", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PrefixPosition.entries) { pos ->
                        FilterChip(
                            selected = position == pos,
                            onClick = { position = pos },
                            label = { Text(pos.label) }
                        )
                    }
                }
                Text("Transformación", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PrefixTransform.entries) { tr ->
                        FilterChip(
                            selected = transform == tr,
                            onClick = { transform = tr },
                            label = { Text(tr.label) }
                        )
                    }
                }
                Text("Algoritmo", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(HashAlgorithmOption.entries) { alg ->
                        FilterChip(
                            selected = algorithm == alg,
                            onClick = { algorithm = alg },
                            label = { Text(alg.label) }
                        )
                    }
                }
                Text("Longitud: $length caracteres", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = length.toFloat(),
                    onValueChange = { length = it.roundToInt() },
                    valueRange = 8f..64f
                )
                FilterChip(
                    selected = isDefault,
                    onClick = { isDefault = !isDefault },
                    label = { Text(if (isDefault) "★ Predeterminada" else "☆ Marcar como predeterminada") }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        PrefixTemplate(
                            id = initial?.id ?: "tpl-${UUID.randomUUID().toString().take(8)}",
                            name = name.trim(),
                            prefixText = prefixText.trim(),
                            position = position.key,
                            separator = separator,
                            transform = transform.key,
                            length = length.coerceIn(8, 64),
                            algorithm = algorithm.label,
                            isDefault = isDefault
                        )
                    )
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
