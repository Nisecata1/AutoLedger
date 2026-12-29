package com.autoledger.app.ui.bills

import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.TransactionType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class CurrencySummary(
    val expenseByCurrency: Map<String, Long>,
    val incomeByCurrency: Map<String, Long>,
    val netByCurrency: Map<String, Long>
)

data class DailyBillGroup(
    val date: LocalDate,
    val transactions: List<TransactionEntity>,
    val expenseByCurrency: Map<String, Long>,
    val incomeByCurrency: Map<String, Long>
)

object BillsDisplayHelper {
    fun quickFilterCategories(categories: List<CategoryEntity>): List<CategoryEntity> =
        categories
            .filter { it.isQuickAction }
            .sortedWith(compareBy<CategoryEntity>({ it.direction.ordinal }, { it.sortOrder }, { it.name }))

    fun quickExpenseClassifyCategories(categories: List<CategoryEntity>): List<CategoryEntity> =
        categories
            .filter { it.direction == TransactionType.EXPENSE && it.isQuickAction }
            .sortedWith(compareBy<CategoryEntity>({ it.sortOrder }, { it.name }))

    fun findOrphanTransactions(
        transactions: List<TransactionEntity>,
        categoryIds: Set<String>
    ): List<TransactionEntity> =
        transactions.filter { it.status != BillStatus.IGNORED && it.categoryId !in categoryIds }

    fun computeSummary(transactions: List<TransactionEntity>): CurrencySummary {
        val visible = transactions.filter { it.status != BillStatus.IGNORED }
        val expenseByCurrency = visible
            .filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.currency }
            .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        val incomeByCurrency = visible
            .filter { it.type == TransactionType.INCOME || it.type == TransactionType.REFUND }
            .groupBy { it.currency }
            .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        val allCurrencies = (expenseByCurrency.keys + incomeByCurrency.keys).toSortedSet()
        val netByCurrency = allCurrencies.associateWith { cur ->
            (incomeByCurrency[cur] ?: 0L) - (expenseByCurrency[cur] ?: 0L)
        }
        return CurrencySummary(
            expenseByCurrency = expenseByCurrency,
            incomeByCurrency = incomeByCurrency,
            netByCurrency = netByCurrency
        )
    }

    fun groupByDate(
        transactions: List<TransactionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<DailyBillGroup> {
        return transactions
            .groupBy { Instant.ofEpochMilli(it.occurredAtMillis).atZone(zoneId).toLocalDate() }
            .entries
            .sortedByDescending { it.key }
            .map { (date, list) ->
                val sortedList = list.sortedWith(
                    compareByDescending<TransactionEntity> { it.occurredAtMillis }
                        .thenByDescending { it.createdAtMillis }
                )
                val expenseByCurrency = sortedList
                    .filter { it.type == TransactionType.EXPENSE && it.status != BillStatus.IGNORED }
                    .groupBy { it.currency }
                    .mapValues { (_, items) -> items.sumOf { it.amountMinor } }
                val incomeByCurrency = sortedList
                    .filter {
                        (it.type == TransactionType.INCOME || it.type == TransactionType.REFUND) &&
                            it.status != BillStatus.IGNORED
                    }
                    .groupBy { it.currency }
                    .mapValues { (_, items) -> items.sumOf { it.amountMinor } }
                DailyBillGroup(
                    date = date,
                    transactions = sortedList,
                    expenseByCurrency = expenseByCurrency,
                    incomeByCurrency = incomeByCurrency
                )
            }
    }

    fun buildSubtitleDetail(categoryName: String, merchant: String, note: String): String {
        val m = merchant.trim()
        val n = note.trim()
        val c = categoryName.trim()
        if (n.isNotEmpty() && (m.isEmpty() || m == c || n.contains(m))) {
            return n
        }
        if (m.isNotEmpty() && m != c) {
            return if (n.isNotEmpty()) "$m · $n" else m
        }
        return ""
    }

    fun formatDayHeader(date: LocalDate, today: LocalDate): String {
        val weekLabel = when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
        return when {
            date == today -> "今天 · ${date.monthValue}月${date.dayOfMonth}日"
            date == today.minusDays(1) -> "昨天 · ${date.monthValue}月${date.dayOfMonth}日"
            date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日 $weekLabel"
            else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日 $weekLabel"
        }
    }
}
