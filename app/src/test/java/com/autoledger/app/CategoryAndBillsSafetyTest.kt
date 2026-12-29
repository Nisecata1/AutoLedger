package com.autoledger.app

import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.ui.bills.BillsDisplayHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CategoryAndBillsSafetyTest {
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun tx(
        id: String,
        type: TransactionType = TransactionType.EXPENSE,
        amountMinor: Long = 1000L,
        currency: String = "CNY",
        categoryId: String = DefaultSeedData.CAT_EXP_SURVIVAL,
        merchant: String = "商户",
        note: String = "",
        status: BillStatus = BillStatus.CONFIRMED,
        date: LocalDate = LocalDate.of(2026, 12, 30),
        hour: Int = 12
    ): TransactionEntity {
        val millis = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return TransactionEntity(
            id = id,
            type = type,
            amountMinor = amountMinor,
            currency = currency,
            accountId = DefaultSeedData.ACCT_WECHAT,
            categoryId = categoryId,
            merchant = merchant,
            note = note,
            sourceChannel = SourceChannel.MANUAL,
            status = status,
            occurredAtMillis = millis,
            createdAtMillis = millis,
            updatedAtMillis = millis
        )
    }

    @Test
    fun protectedFallbackCategoriesCoverAllTransactionTypes() {
        TransactionType.entries.forEach { type ->
            val fallbackId = DefaultSeedData.fallbackCategoryIdFor(type)
            assertTrue(DefaultSeedData.isProtectedFallbackCategory(fallbackId))
            assertTrue(DefaultSeedData.categories.any { it.id == fallbackId && it.direction == type })
        }
        assertFalse(DefaultSeedData.isProtectedFallbackCategory(DefaultSeedData.CAT_EXP_SURVIVAL))
    }

    @Test
    fun quickCategoriesDoNotTruncatePastThree() {
        val cats = listOf(
            CategoryEntity("c1", "餐饮", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 10),
            CategoryEntity("c2", "交通", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 20),
            CategoryEntity("c3", "工具", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 30),
            CategoryEntity("c4", "社交", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 40),
            CategoryEntity("c5", "工资", TransactionType.INCOME, isQuickAction = true, sortOrder = 10),
            CategoryEntity("c6", "普通", TransactionType.EXPENSE, isQuickAction = false, sortOrder = 5)
        )
        val quickExpense = BillsDisplayHelper.quickExpenseClassifyCategories(cats)
        val quickFilter = BillsDisplayHelper.quickFilterCategories(cats)
        assertEquals(listOf("c1", "c2", "c3", "c4"), quickExpense.map { it.id })
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), quickFilter.map { it.id })
    }

    @Test
    fun findOrphanTransactionsDetectsMissingCategoryAndSkipsIgnored() {
        val list = listOf(
            tx(id = "ok", categoryId = DefaultSeedData.CAT_EXP_SURVIVAL),
            tx(id = "orphan", categoryId = "deleted_cat_id"),
            tx(id = "ignored_orphan", categoryId = "deleted_cat_id", status = BillStatus.IGNORED)
        )
        val orphans = BillsDisplayHelper.findOrphanTransactions(list, setOf(DefaultSeedData.CAT_EXP_SURVIVAL))
        assertEquals(listOf("orphan"), orphans.map { it.id })
    }

    @Test
    fun computeSummaryAggregatesMultiCurrencyAndExcludesTransfersAndIgnored() {
        val list = listOf(
            tx(id = "e1", type = TransactionType.EXPENSE, amountMinor = 2000L, currency = "CNY"),
            tx(id = "e2", type = TransactionType.EXPENSE, amountMinor = 500L, currency = "USD"),
            tx(id = "i1", type = TransactionType.INCOME, amountMinor = 5000L, currency = "CNY"),
            tx(id = "r1", type = TransactionType.REFUND, amountMinor = 300L, currency = "CNY"),
            tx(id = "t1", type = TransactionType.TRANSFER, amountMinor = 9999L, currency = "CNY"),
            tx(id = "ig", type = TransactionType.EXPENSE, amountMinor = 8888L, currency = "CNY", status = BillStatus.IGNORED)
        )
        val summary = BillsDisplayHelper.computeSummary(list)
        assertEquals(2000L, summary.expenseByCurrency["CNY"])
        assertEquals(500L, summary.expenseByCurrency["USD"])
        assertEquals(5300L, summary.incomeByCurrency["CNY"])
        assertEquals(3300L, summary.netByCurrency["CNY"])
        assertEquals(-500L, summary.netByCurrency["USD"])
    }

    @Test
    fun groupByDateOrdersDescendingAndComputesDailySubtotals() {
        val d1 = LocalDate.of(2026, 12, 29)
        val d2 = LocalDate.of(2026, 12, 30)
        val list = listOf(
            tx(id = "a", type = TransactionType.EXPENSE, amountMinor = 100L, date = d1, hour = 9),
            tx(id = "b", type = TransactionType.EXPENSE, amountMinor = 200L, date = d2, hour = 10),
            tx(id = "c", type = TransactionType.INCOME, amountMinor = 500L, date = d2, hour = 15),
            tx(id = "d", type = TransactionType.TRANSFER, amountMinor = 900L, date = d2, hour = 16)
        )
        val groups = BillsDisplayHelper.groupByDate(list, zone)
        assertEquals(listOf(d2, d1), groups.map { it.date })
        assertEquals(listOf("d", "c", "b"), groups[0].transactions.map { it.id })
        assertEquals(200L, groups[0].expenseByCurrency["CNY"])
        assertEquals(500L, groups[0].incomeByCurrency["CNY"])
        assertEquals(100L, groups[1].expenseByCurrency["CNY"])
    }

    @Test
    fun buildSubtitleDetailDeduplicatesMerchantCategoryAndNote() {
        assertEquals("午饭", BillsDisplayHelper.buildSubtitleDetail("餐饮", "餐饮", "午饭"))
        assertEquals("美团外卖 · 公司加班", BillsDisplayHelper.buildSubtitleDetail("餐饮", "美团外卖", "公司加班"))
        assertEquals("美团外卖买饭", BillsDisplayHelper.buildSubtitleDetail("餐饮", "美团外卖", "美团外卖买饭"))
        assertEquals("", BillsDisplayHelper.buildSubtitleDetail("餐饮", "餐饮", ""))
        assertEquals("星巴克", BillsDisplayHelper.buildSubtitleDetail("餐饮", "星巴克", ""))
    }
}
