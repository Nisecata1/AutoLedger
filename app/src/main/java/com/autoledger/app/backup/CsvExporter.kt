package com.autoledger.app.backup

import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.domain.parser.MoneyParser
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object CsvExporter {
    private const val UTF8_BOM = "\uFEFF"
    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    fun exportTransactions(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>
    ): String {
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }

        val sb = StringBuilder()
        sb.append(UTF8_BOM)
        sb.append("id,occurred_at,type,amount,currency,cny_amount,account,target_account,category,merchant,source_channel,status,note\r\n")

        for (tx in transactions) {
            val fields = listOf(
                tx.id,
                DATE_FORMATTER.format(Instant.ofEpochMilli(tx.occurredAtMillis)),
                tx.type.displayName,
                MoneyParser.formatPlainDecimal(tx.amountMinor),
                tx.currency,
                tx.cnyAmountMinor?.let { MoneyParser.formatPlainDecimal(it) }.orEmpty(),
                accountMap[tx.accountId]?.name ?: tx.accountId,
                tx.targetAccountId?.let { id -> accountMap[id]?.name ?: id }.orEmpty(),
                categoryMap[tx.categoryId]?.name ?: "未分类（原分类已删）",
                tx.merchant,
                tx.sourceChannel.displayName,
                tx.status.displayName,
                tx.note
            )
            sb.append(fields.joinToString(",") { escapeCsv(it) })
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
