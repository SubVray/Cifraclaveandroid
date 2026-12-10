package com.cifraclave.android.data

import com.cifraclave.android.crypto.PasswordGeneratorEngine
import java.util.UUID

data class CsvImportSummary(
    val imported: List<AccountRecord>,
    val skippedDuplicates: Int,
    val androidAppsDetected: Int
)

/**
 * Parses Google Passwords CSV exports (name,url,username,password,note)
 * with RFC-4180 quote handling, duplicate detection, and android:// app package parsing.
 */
object GoogleCsvImporter {

    fun parseGooglePasswordsCsv(
        csvContent: String,
        existingAccounts: List<AccountRecord>
    ): CsvImportSummary {
        val rows = parseCsvRows(csvContent)
        if (rows.isEmpty()) return CsvImportSummary(emptyList(), 0, 0)

        val header = rows.first().map { it.trim().lowercase() }
        val nameIdx = header.indexOfFirst { it in listOf("name", "title", "service", "nombre") }.takeIf { it >= 0 } ?: 0
        val urlIdx = header.indexOfFirst { it in listOf("url", "website", "origin", "dominio") }.takeIf { it >= 0 } ?: 1
        val userIdx = header.indexOfFirst { it in listOf("username", "user", "login", "usuario") }.takeIf { it >= 0 } ?: 2
        val passIdx = header.indexOfFirst { it in listOf("password", "pass", "contraseña") }.takeIf { it >= 0 } ?: 3
        val noteIdx = header.indexOfFirst { it in listOf("note", "notes", "notas") }

        val existingKeys = existingAccounts.map {
            "${DomainMatcher.normalizeHost(it.domain)}|${it.username.trim().lowercase()}|${it.password}"
        }.toMutableSet()

        val imported = mutableListOf<AccountRecord>()
        var skipped = 0
        var androidApps = 0

        for (row in rows.drop(1)) {
            if (row.size <= passIdx) continue
            val rawName = row.getOrNull(nameIdx)?.trim().orEmpty()
            val rawUrl = row.getOrNull(urlIdx)?.trim().orEmpty()
            val username = row.getOrNull(userIdx)?.trim().orEmpty()
            val password = row.getOrNull(passIdx)?.trim().orEmpty()
            val notes = if (noteIdx >= 0) row.getOrNull(noteIdx)?.trim().orEmpty() else ""

            if (password.isBlank()) continue

            val isAndroidApp = rawUrl.startsWith("android://", ignoreCase = true)
            if (isAndroidApp) androidApps++

            val domain = if (isAndroidApp) {
                // android://<hash>@com.package.name/ -> com.package.name
                rawUrl.substringAfter("@", rawUrl.removePrefix("android://"))
                    .substringBefore("/")
                    .trim()
                    .ifBlank { rawName.lowercase().replace(" ", "") }
            } else {
                DomainMatcher.normalizeHost(rawUrl).ifBlank {
                    DomainMatcher.normalizeHost(rawName)
                }
            }

            val dedupKey = "${DomainMatcher.normalizeHost(domain)}|${username.lowercase()}|$password"
            if (dedupKey in existingKeys) {
                skipped++
                continue
            }
            existingKeys.add(dedupKey)

            val serviceName = rawName.ifBlank {
                domain.substringBefore(".").replaceFirstChar { it.uppercase() }.ifBlank { "Cuenta importada" }
            }
            val serviceUrl = when {
                isAndroidApp -> rawUrl
                rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
                domain.isNotBlank() -> "https://$domain"
                else -> "https://example.com"
            }

            val record = PasswordGeneratorEngine.sealAccountHash(
                AccountRecord(
                    id = "csv-${UUID.randomUUID().toString().take(10)}",
                    serviceName = serviceName,
                    serviceUrl = serviceUrl,
                    domain = domain,
                    username = username.ifBlank { "usuario" },
                    category = VaultCategory.guessCategory("$serviceName $domain"),
                    password = password,
                    hashAlgorithm = "PBKDF2-SHA256",
                    prefixLabel = if (isAndroidApp) "Android CSV" else "Google CSV",
                    notes = notes
                )
            )
            imported.add(record)
        }

        return CsvImportSummary(
            imported = imported,
            skippedDuplicates = skipped,
            androidAppsDetected = androidApps
        )
    }

    private fun parseCsvRows(input: String): List<List<String>> {
        val result = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val text = input.removePrefix("\uFEFF")

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.clear()
                    if (currentRow.any { it.isNotBlank() }) result.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\n' -> {
                    currentRow.add(field.toString())
                    field.clear()
                    if (currentRow.any { it.isNotBlank() }) result.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) result.add(currentRow.toList())
        }
        return result
    }
}
