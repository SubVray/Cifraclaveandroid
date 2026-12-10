package com.cifraclave.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cifraclave.android.BuildConfig
import com.cifraclave.android.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncSettingsSheet(
    themeMode: ThemeMode,
    firebaseReady: Boolean,
    firebaseEmail: String?,
    onThemeModeChange: (ThemeMode) -> Unit,
    onImportSyncJson: () -> Unit,
    onExportSyncJson: () -> Unit,
    onImportGoogleCsv: () -> Unit,
    onSyncFirebase: () -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Ajustes y sincronización",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Apariencia",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            HorizontalDivider()

            Text(
                text = "Servicios nativos de Android",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Button(onClick = onOpenAutofillSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Activar Autorrelleno en Ajustes de Android")
            }
            Button(onClick = onOpenCredentialSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Activar Proveedor de Passkeys (Android 14+)")
            }

            HorizontalDivider()

            Text(
                text = "Sincronización cifrada (Web ↔ PC ↔ Android)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedButton(onClick = onImportSyncJson, modifier = Modifier.fillMaxWidth()) {
                Text("Importar bóveda (.cifraclave-sync.json)")
            }
            OutlinedButton(onClick = onExportSyncJson, modifier = Modifier.fillMaxWidth()) {
                Text("Exportar bóveda cifrada (.cifraclave-sync.json)")
            }
            OutlinedButton(onClick = onImportGoogleCsv, modifier = Modifier.fillMaxWidth()) {
                Text("Importar CSV de Google Passwords")
            }

            HorizontalDivider()

            Text(
                text = "Sincronización con Firebase",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (firebaseReady) {
                Text(
                    text = "Proyecto: ${BuildConfig.FIREBASE_PROJECT_ID}" +
                        if (!firebaseEmail.isNullOrBlank()) " · Sesión: $firebaseEmail" else " · Sin sesión iniciada",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onSyncFirebase, modifier = Modifier.fillMaxWidth()) {
                    Text("Sincronizar ahora desde Firestore")
                }
            } else {
                Text(
                    text = "Modo local cifrado AES-256-GCM activo. Para sincronizar con Cloud Firestore (users/{uid}/vaultConfig, vaultItems, prefixTemplates, passkeys), añade app/google-services.json y recompila.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
