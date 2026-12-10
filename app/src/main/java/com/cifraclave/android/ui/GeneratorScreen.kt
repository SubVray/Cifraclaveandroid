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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.GeneratedPasswordResult
import com.cifraclave.android.crypto.GeneratorConfig
import com.cifraclave.android.crypto.GeneratorMode
import com.cifraclave.android.crypto.HashAlgorithmOption
import com.cifraclave.android.crypto.PasswordGeneratorEngine
import com.cifraclave.android.crypto.PrefixPosition
import com.cifraclave.android.crypto.PrefixTransform
import com.cifraclave.android.crypto.PureHashEncoding
import com.cifraclave.android.data.PrefixTemplate
import com.cifraclave.android.ui.theme.SemanticColors
import kotlin.math.roundToInt

@Composable
fun GeneratorScreen(
    modifier: Modifier = Modifier,
    templates: List<PrefixTemplate>,
    appliedTemplate: PrefixTemplate?,
    onClearAppliedTemplate: () -> Unit,
    onCopy: (String, String) -> Unit,
    onSaveToVault: (password: String, domain: String, algorithm: String) -> Unit
) {
    var config by remember { mutableStateOf(GeneratorConfig()) }
    var result by remember { mutableStateOf<GeneratedPasswordResult?>(null) }

    fun regenerate(cfg: GeneratorConfig = config) {
        result = PasswordGeneratorEngine.generate(cfg)
    }

    LaunchedEffect(appliedTemplate) {
        if (appliedTemplate != null) {
            val alg = HashAlgorithmOption.entries.firstOrNull { it.label == appliedTemplate.algorithm }
                ?: HashAlgorithmOption.PBKDF2_SHA256
            val updated = config.copy(
                prefixText = appliedTemplate.prefixText,
                prefixPosition = PrefixPosition.fromKey(appliedTemplate.position),
                prefixSeparator = appliedTemplate.separator,
                prefixTransform = PrefixTransform.fromKey(appliedTemplate.transform),
                length = appliedTemplate.length.coerceIn(8, 64),
                algorithm = alg
            )
            config = updated
            regenerate(updated)
            onClearAppliedTemplate()
        } else if (result == null) {
            val defTpl = templates.firstOrNull { it.isDefault }
            if (defTpl != null) {
                val alg = HashAlgorithmOption.entries.firstOrNull { it.label == defTpl.algorithm }
                    ?: HashAlgorithmOption.PBKDF2_SHA256
                val updated = config.copy(
                    prefixText = defTpl.prefixText,
                    prefixPosition = PrefixPosition.fromKey(defTpl.position),
                    prefixSeparator = defTpl.separator,
                    prefixTransform = PrefixTransform.fromKey(defTpl.transform),
                    length = defTpl.length.coerceIn(8, 64),
                    algorithm = alg
                )
                config = updated
                regenerate(updated)
            } else {
                regenerate(config)
            }
        }
    }

    val currentResult = result ?: PasswordGeneratorEngine.generate(config)
    val strength = currentResult.strength
    val strengthColor = when {
        strength.score >= 85 -> SemanticColors.Purple
        strength.score >= 70 -> SemanticColors.Success
        strength.score >= 50 -> SemanticColors.Info
        strength.score >= 30 -> SemanticColors.Warning
        else -> SemanticColors.Danger
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Generated password output & strength meter
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = currentResult.password,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    LinearProgressIndicator(
                        progress = { (strength.score / 100f).coerceIn(0f, 1f) },
                        color = strengthColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Fortaleza: ${strength.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = strengthColor,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${strength.entropyBits.roundToInt()} bits · ${currentResult.password.length} car.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { regenerate() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generar")
                        }
                        OutlinedButton(
                            onClick = { onCopy("Contraseña generada", currentResult.password) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copiar")
                        }
                    }
                    Button(
                        onClick = {
                            onSaveToVault(
                                currentResult.password,
                                config.domain,
                                config.algorithm.label
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Guardar en la bóveda")
                    }
                }
            }
        }

        // Mode & Algorithm
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Modo de generación", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(GeneratorMode.entries) { m ->
                            FilterChip(
                                selected = config.mode == m,
                                onClick = {
                                    config = config.copy(mode = m)
                                    regenerate(config)
                                },
                                label = { Text(m.label) }
                            )
                        }
                    }

                    if (config.mode == GeneratorMode.DETERMINISTIC) {
                        OutlinedTextField(
                            value = config.domain,
                            onValueChange = {
                                config = config.copy(domain = it)
                                regenerate(config)
                            },
                            label = { Text("Dominio (ej. github.com)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = config.secretSeed,
                            onValueChange = {
                                config = config.copy(secretSeed = it)
                                regenerate(config)
                            },
                            label = { Text("Semilla secreta") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Versión: v${config.version}", style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = {
                                val next = (config.version - 1).coerceAtLeast(1)
                                config = config.copy(version = next)
                                regenerate(config)
                            }) { Text("-") }
                            OutlinedButton(onClick = {
                                config = config.copy(version = config.version + 1)
                                regenerate(config)
                            }) { Text("+") }
                        }
                    }

                    if (config.mode == GeneratorMode.PURE_HASH) {
                        Text("Codificación de hash puro", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PureHashEncoding.entries.forEach { enc ->
                                FilterChip(
                                    selected = config.pureEncoding == enc,
                                    onClick = {
                                        config = config.copy(pureEncoding = enc)
                                        regenerate(config)
                                    },
                                    label = { Text(enc.label) }
                                )
                            }
                        }
                    }

                    Text("Algoritmo criptográfico", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(HashAlgorithmOption.entries) { alg ->
                            FilterChip(
                                selected = config.algorithm == alg,
                                onClick = {
                                    config = config.copy(algorithm = alg)
                                    regenerate(config)
                                },
                                label = { Text(alg.label) }
                            )
                        }
                    }

                    Text("Longitud: ${config.length} caracteres", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = config.length.toFloat(),
                        onValueChange = {
                            config = config.copy(length = it.roundToInt())
                            regenerate(config)
                        },
                        valueRange = 8f..64f
                    )
                }
            }
        }

        // Prefix & Templates
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Prefijos personalizables", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (templates.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(templates, key = { it.id }) { tpl ->
                                FilterChip(
                                    selected = config.prefixText == tpl.prefixText &&
                                        config.prefixPosition.key == tpl.position,
                                    onClick = {
                                        val alg = HashAlgorithmOption.entries.firstOrNull { it.label == tpl.algorithm }
                                            ?: config.algorithm
                                        config = config.copy(
                                            prefixText = tpl.prefixText,
                                            prefixPosition = PrefixPosition.fromKey(tpl.position),
                                            prefixSeparator = tpl.separator,
                                            prefixTransform = PrefixTransform.fromKey(tpl.transform),
                                            length = tpl.length.coerceIn(8, 64),
                                            algorithm = alg
                                        )
                                        regenerate(config)
                                    },
                                    label = { Text(tpl.name) }
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = config.prefixText,
                            onValueChange = {
                                config = config.copy(prefixText = it)
                                regenerate(config)
                            },
                            label = { Text("Texto de prefijo") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = config.prefixSeparator,
                            onValueChange = {
                                config = config.copy(prefixSeparator = it.take(3))
                                regenerate(config)
                            },
                            label = { Text("Sep.") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Posición", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PrefixPosition.entries) { pos ->
                            FilterChip(
                                selected = config.prefixPosition == pos,
                                onClick = {
                                    config = config.copy(prefixPosition = pos)
                                    regenerate(config)
                                },
                                label = { Text(pos.label) }
                            )
                        }
                    }
                    Text("Transformación", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PrefixTransform.entries) { tr ->
                            FilterChip(
                                selected = config.prefixTransform == tr,
                                onClick = {
                                    config = config.copy(prefixTransform = tr)
                                    regenerate(config)
                                },
                                label = { Text(tr.label) }
                            )
                        }
                    }
                }
            }
        }

        // Character options
        if (config.mode != GeneratorMode.PURE_HASH) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Opciones de caracteres", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ToggleOptionRow("Mayúsculas (A-Z)", config.includeUpper) {
                            config = config.copy(includeUpper = it); regenerate(config)
                        }
                        ToggleOptionRow("Minúsculas (a-z)", config.includeLower) {
                            config = config.copy(includeLower = it); regenerate(config)
                        }
                        ToggleOptionRow("Números (0-9)", config.includeDigits) {
                            config = config.copy(includeDigits = it); regenerate(config)
                        }
                        ToggleOptionRow("Símbolos personalizados", config.includeSymbols) {
                            config = config.copy(includeSymbols = it); regenerate(config)
                        }
                        if (config.includeSymbols) {
                            OutlinedTextField(
                                value = config.customSymbols,
                                onValueChange = {
                                    config = config.copy(customSymbols = it)
                                    regenerate(config)
                                },
                                label = { Text("Símbolos permitidos") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        ToggleOptionRow("Excluir caracteres ambiguos (0O1lI|)", config.excludeAmbiguous) {
                            config = config.copy(excludeAmbiguous = it); regenerate(config)
                        }
                        ToggleOptionRow("Agrupar por bloques (xxxx-xxxx)", config.groupBlocks) {
                            config = config.copy(groupBlocks = it); regenerate(config)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun ToggleOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
