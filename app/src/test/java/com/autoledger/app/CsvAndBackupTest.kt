package com.autoledger.app

import com.autoledger.app.backup.BackupPayload
import com.autoledger.app.backup.CsvExporter
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvAndBackupTest {
    @Test
    fun csvIncludesUtf8BomAndEscapesSpecialCharacters() {
        val tx = TransactionEntity(
            id = "tx-1",
            type = TransactionType.EXPENSE,
            amountMinor = 1999L,
            currency = "USD",
            accountId = DefaultSeedData.ACCT_ICBC_VISA,
            categoryId = DefaultSeedData.CAT_EXP_PRODUCTIVITY,
            merchant = "OpenAI, \"ChatGPT\"",
            note = "line1\nline2",
            sourceChannel = SourceChannel.ICBC,
            status = BillStatus.CONFIRMED,
            occurredAtMillis = 1_700_000_000_000L,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L
        )
        val csv = CsvExporter.exportTransactions(
            transactions = listOf(tx),
            accounts = DefaultSeedData.accounts,
            categories = DefaultSeedData.categories
        )
        assertTrue(csv.startsWith("\uFEFFid,occurred_at,"))
        assertTrue(csv.contains("\"OpenAI, \"\"ChatGPT\"\"\""))
        assertTrue(csv.contains("\"line1\nline2\""))
        assertTrue(csv.contains("19.99,USD"))
    }

    @Test
    fun backupPayloadRoundTripJsonPreservesRecords() {
        val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtMillis = 1_700_000_000_000L,
            accounts = DefaultSeedData.accounts,
            categories = DefaultSeedData.categories,
            transactions = listOf(
                TransactionEntity(
                    id = "tx-1",
                    type = TransactionType.EXPENSE,
                    amountMinor = 3500L,
                    currency = "CNY",
                    accountId = DefaultSeedData.ACCT_WECHAT,
                    categoryId = DefaultSeedData.CAT_EXP_SURVIVAL,
                    merchant = "便利店",
                    sourceChannel = SourceChannel.WECHAT_PAY,
                    status = BillStatus.CONFIRMED,
                    occurredAtMillis = 1_700_000_000_000L,
                    createdAtMillis = 1_700_000_000_000L,
                    updatedAtMillis = 1_700_000_000_000L
                )
            ),
            parsingRules = DefaultSeedData.parsingRules
        )
        val encoded = json.encodeToString(payload)
        val decoded = json.decodeFromString<BackupPayload>(encoded)
        assertEquals(payload, decoded)
    }
}
