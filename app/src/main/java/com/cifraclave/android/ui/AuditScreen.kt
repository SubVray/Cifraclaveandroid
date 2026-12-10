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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cifraclave.android.crypto.PasswordGeneratorEngine
import com.cifraclave.android.data.AccountRecord
import com.cifraclave.android.ui.theme.SemanticColors

@Composable
fun AuditScreen(
    modifier: Modifier = Modifier,
    accounts: List<AccountRecord>,
    onRepairHashes: () -> Unit,
    onEditAccount: (AccountRecord) -> Unit
) {
    val audit = remember(accounts) {
        val weak = accounts.filter { PasswordGeneratorEngine.evaluateStrength(it.password).isWeak }
        val reusedGroups = accounts.groupBy { it.password }.filter { it.key.isNotBlank() && it.value.size > 1 }
        val reusedCount = reusedGroups.values.sumOf { it.size }
        val verifiedHashes = accounts.count { PasswordGeneratorEngine.verifyHashIntegrity(it) }
        val missingOrInvalidHashes = accounts.filterNot { PasswordGeneratorEngine.verifyHashIntegrity(it) }

        val health = if (accounts.isEmpty()) {
            100
        } else {
            val avgStrength = accounts.map { PasswordGeneratorEngine.evaluateStrength(it.password).score }.average()
            val weakPenalty = (weak.size.toDouble() / accounts.size) * 35.0
            val reusePenalty = (reusedCount.toDouble() / accounts.size) * 35.0
            val hashBonus = (verifiedHashes.toDouble() / accounts.size) * 15.0
            (avgStrength * 0.85 + hashBonus - weakPenalty - reusePenalty).toInt().coerceIn(0, 100)
        }

        AuditSummary(
            healthScore = health,
            weakAccounts = weak,
            reusedGroups = reusedGroups.values.toList(),
            verifiedHashCount = verifiedHashes,
            invalidHashAccounts = missingOrInvalidHashes
        )
    }

    val healthColor = when {
        audit.healthScore >= 80 -> SemanticColors.Success
        audit.healthScore >= 55 -> SemanticColors.Warning
        else -> SemanticColors.Danger
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Overall health card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Salud general de la bóveda",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${audit.healthScore}/100",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = healthColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { audit.healthScore / 100f },
                        color = healthColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Débiles: ${audit.weakAccounts.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (audit.weakAccounts.isEmpty()) SemanticColors.Success else SemanticColors.Danger
                        )
                        Text(
                            text = "Reutilizadas: ${audit.reusedGroups.sumOf { it.size }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (audit.reusedGroups.isEmpty()) SemanticColors.Success else SemanticColors.Warning
                        )
                        Text(
                            text = "Hashes OK: ${audit.verifiedHashCount}/${accounts.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (audit.invalidHashAccounts.isEmpty()) SemanticColors.Success else SemanticColors.Info
                        )
                    }
                }
            }
        }

        // Hash integrity section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Integridad criptográfica (passwordHash + hashSalt)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (audit.invalidHashAccounts.isEmpty()) {
                        Text(
                            text = "Todas las contraseñas (${accounts.size}) tienen su hash SHA-256 con sal verificado correctamente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SemanticColors.Success
                        )
                    } else {
                        Text(
                            text = "${audit.invalidHashAccounts.size} cuenta(s) no tienen hash con sal o requieren resellado criptográfico.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SemanticColors.Warning
                        )
                        Button(onClick = onRepairHashes, modifier = Modifier.fillMaxWidth()) {
                            Text("Sellar y verificar hashes faltantes")
                        }
                    }
                }
            }
        }

        // Weak passwords section
        if (audit.weakAccounts.isNotEmpty()) {
            item {
                Text(
                    text = "Contraseñas débiles (${audit.weakAccounts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = SemanticColors.Danger
                )
            }
            items(audit.weakAccounts, key = { "weak-${it.id}" }) { acc ->
                val st = PasswordGeneratorEngine.evaluateStrength(acc.password)
                AuditIssueCard(
                    title = acc.serviceName,
                    subtitle = "${acc.username} · ${st.label} (${st.entropyBits.toInt()} bits)",
                    badge = "Débil",
                    badgeColor = SemanticColors.Danger,
                    onClick = { onEditAccount(acc) }
                )
            }
        }

        // Reused passwords section
        if (audit.reusedGroups.isNotEmpty()) {
            item {
                Text(
                    text = "Contraseñas reutilizadas (${audit.reusedGroups.size} grupos)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = SemanticColors.Warning
                )
            }
            items(audit.reusedGroups.indices.toList(), key = { "reuse-$it" }) { idx ->
                val group = audit.reusedGroups[idx]
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Misma contraseña en ${group.size} cuentas:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = SemanticColors.Warning
                        )
                        group.forEach { acc ->
                            Text(
                                text = "• ${acc.serviceName} (${acc.username})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        if (accounts.isNotEmpty() && audit.weakAccounts.isEmpty() && audit.reusedGroups.isEmpty() && audit.invalidHashAccounts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SemanticColors.Success.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Excelente: no se detectaron contraseñas débiles, reutilizadas ni discrepancias de hash.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SemanticColors.Success,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

private data class AuditSummary(
    val healthScore: Int,
    val weakAccounts: List<AccountRecord>,
    val reusedGroups: List<List<AccountRecord>>,
    val verifiedHashCount: Int,
    val invalidHashAccounts: List<AccountRecord>
)

@Composable
private fun AuditIssueCard(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                color = badgeColor.copy(alpha = 0.15f),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = badge,
                    color = badgeColor,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
