package com.autoledger.app.backup

import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.ParsingRuleEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.repository.LedgerRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtMillis: Long,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val parsingRules: List<ParsingRuleEntity>
)

class BackupManager(private val repository: LedgerRepository) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportJson(): String {
        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtMillis = System.currentTimeMillis(),
            accounts = repository.getAccountsOnce(),
            categories = repository.getCategoriesOnce(),
            transactions = repository.getTransactionsOnce(),
            parsingRules = repository.getRulesOnce()
        )
        return json.encodeToString(payload)
    }

    suspend fun exportCsv(): String {
        return CsvExporter.exportTransactions(
            transactions = repository.getTransactionsOnce(),
            accounts = repository.getAccountsOnce(),
            categories = repository.getCategoriesOnce()
        )
    }

    fun decodeBackup(rawJson: String): BackupPayload = json.decodeFromString(rawJson)

    fun encodeBackup(payload: BackupPayload): String = json.encodeToString(payload)

    suspend fun restoreJson(rawJson: String, replaceExisting: Boolean): RestoreSummary {
        val payload = decodeBackup(rawJson)
        repository.restoreSnapshot(
            accounts = payload.accounts,
            categories = payload.categories,
            transactions = payload.transactions,
            rules = payload.parsingRules,
            replaceExisting = replaceExisting
        )
        return RestoreSummary(
            accountsCount = payload.accounts.size,
            categoriesCount = payload.categories.size,
            transactionsCount = payload.transactions.size,
            rulesCount = payload.parsingRules.size
        )
    }

    suspend fun importDolphinXlsx(
        inputStream: InputStream,
        replacePreviousDolphinHistory: Boolean = false
    ): DolphinImportSummary {
        repository.ensureSeeded()
        val existingAccounts = repository.getAccountsOnce()
        val existingCategories = if (replacePreviousDolphinHistory) {
            repository.getCategoriesOnce().filter { !it.id.startsWith("cat_dolphin_") }
        } else {
            repository.getCategoriesOnce()
        }
        val parsed = DolphinXlsxImporter.parse(
            inputStream = inputStream,
            existingAccounts = existingAccounts,
            existingCategories = existingCategories
        )
        if (replacePreviousDolphinHistory) {
            repository.replaceDolphinHistory(
                accounts = parsed.accountsToUpsert,
                categories = parsed.categoriesToUpsert,
                transactions = parsed.transactionsToUpsert
            )
        } else {
            repository.restoreSnapshot(
                accounts = parsed.accountsToUpsert,
                categories = parsed.categoriesToUpsert,
                transactions = parsed.transactionsToUpsert,
                rules = emptyList(),
                replaceExisting = false
            )
        }
        return DolphinImportSummary(
            transactionsCount = parsed.transactionsToUpsert.size,
            newCategoriesCount = parsed.categoriesToUpsert.size,
            skippedRows = parsed.skippedRows
        )
    }
}

data class DolphinImportSummary(
    val transactionsCount: Int,
    val newCategoriesCount: Int,
    val skippedRows: Int
)

data class RestoreSummary(
    val accountsCount: Int,
    val categoriesCount: Int,
    val transactionsCount: Int,
    val rulesCount: Int
)
