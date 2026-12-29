package com.autoledger.app.data.repository

import androidx.room.withTransaction
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.AppDatabase
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.ParsingRuleEntity
import com.autoledger.app.data.db.RawEventEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.RawEventStatus
import kotlinx.coroutines.flow.Flow

class LedgerRepository(private val database: AppDatabase) {
    private val accountDao = database.accountDao()
    private val categoryDao = database.categoryDao()
    private val transactionDao = database.transactionDao()
    private val rawEventDao = database.rawEventDao()
    private val parsingRuleDao = database.parsingRuleDao()

    val accounts: Flow<List<AccountEntity>> = accountDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeAll()
    val pendingCount: Flow<Int> = transactionDao.observePendingCount()
    val rawEvents: Flow<List<RawEventEntity>> = rawEventDao.observeLatest()
    val parsingRules: Flow<List<ParsingRuleEntity>> = parsingRuleDao.observeAll()

    suspend fun ensureSeeded() {
        database.seedDefaultsIfNeeded()
    }

    suspend fun getAccountsOnce(): List<AccountEntity> = accountDao.getAllOnce()
    suspend fun getCategoriesOnce(): List<CategoryEntity> = categoryDao.getAllOnce()
    suspend fun getQuickActionExpenseCategoriesOnce(): List<CategoryEntity> =
        categoryDao.getQuickActionExpenseCategoriesOnce()
    suspend fun getTransactionsOnce(): List<TransactionEntity> = transactionDao.getAllOnce()
    suspend fun getTransactionById(id: String): TransactionEntity? = transactionDao.getById(id)
    suspend fun getRulesOnce(): List<ParsingRuleEntity> = parsingRuleDao.getAllOnce()
    suspend fun getEnabledRulesOnce(): List<ParsingRuleEntity> = parsingRuleDao.getEnabledRulesOnce()
    suspend fun getRawEventById(id: String): RawEventEntity? = rawEventDao.getById(id)

    suspend fun findRecentCandidates(
        fromMillis: Long,
        toMillis: Long,
        amountMinor: Long,
        currency: String
    ): List<TransactionEntity> =
        transactionDao.findRecentCandidates(fromMillis, toMillis, amountMinor, currency)

    suspend fun upsertAccount(account: AccountEntity) = accountDao.upsert(account)
    suspend fun updateAccountLast4(id: String, cardLast4: String) =
        accountDao.updateCardLast4(id, cardLast4)
    suspend fun deleteAccount(id: String) = accountDao.deleteById(id)

    suspend fun upsertCategory(category: CategoryEntity) = categoryDao.upsert(category)
    suspend fun countTransactionsByCategory(categoryId: String): Int =
        transactionDao.countByCategoryId(categoryId)
    suspend fun countOrphanCategoryTransactions(): Int =
        transactionDao.countOrphanCategoryTransactions()

    suspend fun deleteCategorySafely(
        categoryId: String,
        migrateToCategoryId: String? = null
    ): Int = database.withTransaction {
        require(!DefaultSeedData.isProtectedFallbackCategory(categoryId)) { "系统兜底分类不可删除" }
        val source = categoryDao.getById(categoryId) ?: return@withTransaction 0
        val targetId = migrateToCategoryId?.takeIf { it.isNotBlank() && it != categoryId }
            ?: DefaultSeedData.fallbackCategoryIdFor(source.direction)
        if (categoryDao.getById(targetId) == null) {
            val seed = DefaultSeedData.categories.firstOrNull { it.id == targetId }
                ?: throw IllegalArgumentException("目标迁移分类不存在")
            categoryDao.upsert(seed)
        }
        val now = System.currentTimeMillis()
        val migrated = transactionDao.reassignCategory(categoryId, targetId, now)
        parsingRuleDao.reassignDefaultCategory(categoryId, targetId)
        categoryDao.deleteById(categoryId)
        migrated
    }

    suspend fun deleteCategory(id: String) {
        deleteCategorySafely(id, null)
    }

    suspend fun repairOrphanedTransactions(
        expenseTargetId: String? = null,
        incomeTargetId: String? = null,
        refundTargetId: String? = null,
        transferTargetId: String? = null
    ): Int = database.withTransaction {
        DefaultSeedData.PROTECTED_FALLBACK_CATEGORY_IDS.forEach { fallbackId ->
            if (categoryDao.getById(fallbackId) == null) {
                DefaultSeedData.categories.firstOrNull { it.id == fallbackId }?.let {
                    categoryDao.upsert(it)
                }
            }
        }
        suspend fun resolveTarget(supplied: String?, type: com.autoledger.app.data.model.TransactionType): String {
            val candidate = supplied?.takeIf { it.isNotBlank() }
            if (candidate != null && categoryDao.getById(candidate) != null) {
                return candidate
            }
            return DefaultSeedData.fallbackCategoryIdFor(type)
        }
        val expId = resolveTarget(expenseTargetId, com.autoledger.app.data.model.TransactionType.EXPENSE)
        val incId = resolveTarget(incomeTargetId, com.autoledger.app.data.model.TransactionType.INCOME)
        val refId = resolveTarget(refundTargetId, com.autoledger.app.data.model.TransactionType.REFUND)
        val trfId = resolveTarget(transferTargetId, com.autoledger.app.data.model.TransactionType.TRANSFER)
        transactionDao.repairOrphanCategoryTransactions(
            expenseFallbackId = expId,
            incomeFallbackId = incId,
            refundFallbackId = refId,
            transferFallbackId = trfId,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun upsertTransaction(transaction: TransactionEntity) = transactionDao.upsert(transaction)
    suspend fun updateTransactionCategoryAndStatus(
        id: String,
        categoryId: String,
        status: BillStatus,
        updatedAtMillis: Long = System.currentTimeMillis()
    ) = transactionDao.updateCategoryAndStatus(id, categoryId, status, updatedAtMillis)
    suspend fun deleteTransaction(id: String) = transactionDao.deleteById(id)
    suspend fun countTransactionsByAccount(accountId: String): Int =
        transactionDao.countByAccountId(accountId)

    suspend fun insertRawEvent(event: RawEventEntity) = rawEventDao.insert(event)
    suspend fun updateRawEventResult(
        id: String,
        status: RawEventStatus,
        matchedRuleId: String?,
        linkedTransactionId: String?,
        diagnosticMessage: String
    ) = rawEventDao.updateResult(id, status, matchedRuleId, linkedTransactionId, diagnosticMessage)
    suspend fun clearRawEvents() = rawEventDao.deleteAll()
    suspend fun pruneRawEventsOlderThan(cutoffMillis: Long) = rawEventDao.deleteOlderThan(cutoffMillis)

    suspend fun upsertRule(rule: ParsingRuleEntity) = parsingRuleDao.upsert(rule)
    suspend fun deleteRule(id: String) = parsingRuleDao.deleteById(id)
    suspend fun resetBuiltInRules() {
        database.withTransaction {
            parsingRuleDao.deleteBuiltIn()
            parsingRuleDao.upsertAll(DefaultSeedData.parsingRules)
        }
    }

    suspend fun syncBuiltInRulesPreservingEnabledState() {
        database.withTransaction {
            val allExisting = parsingRuleDao.getAllOnce()
            val customizedIds = allExisting.filter { !it.isBuiltIn }.map { it.id }.toSet()
            val existingEnabledMap = allExisting.filter { it.isBuiltIn }.associate { it.id to it.enabled }
            // Never overwrite rules that the user manually customized (marked isBuiltIn = false).
            val upgraded = DefaultSeedData.parsingRules
                .filter { it.id !in customizedIds }
                .map { seed ->
                    val savedEnabled = existingEnabledMap[seed.id]
                    if (savedEnabled != null) seed.copy(enabled = savedEnabled) else seed
                }
            parsingRuleDao.deleteBuiltIn()
            if (upgraded.isNotEmpty()) {
                parsingRuleDao.upsertAll(upgraded)
            }
        }
    }

    suspend fun clearSimulationRecords(): Int {
        var deletedCount = 0
        database.withTransaction {
            val simTx = transactionDao.getAllOnce().filter { it.note.contains("模拟样本") }
            simTx.forEach {
                transactionDao.deleteById(it.id)
                deletedCount++
            }
            rawEventDao.deleteAllBySource(com.autoledger.app.data.model.CaptureSource.SIMULATION)
        }
        return deletedCount
    }

    suspend fun replaceDolphinHistory(
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        transactions: List<TransactionEntity>
    ) {
        database.withTransaction {
            transactionDao.deleteByAccountId(com.autoledger.app.backup.DolphinXlsxImporter.HISTORY_ACCOUNT_ID)
            if (accounts.isNotEmpty()) accountDao.upsertAll(accounts)
            if (categories.isNotEmpty()) categoryDao.upsertAll(categories)
            if (transactions.isNotEmpty()) transactionDao.upsertAll(transactions)
            categoryDao.deleteUnusedDolphinCategories()
        }
    }

    suspend fun restoreSnapshot(
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        transactions: List<TransactionEntity>,
        rules: List<ParsingRuleEntity>,
        replaceExisting: Boolean
    ) {
        database.withTransaction {
            if (replaceExisting) {
                transactionDao.deleteAll()
                parsingRuleDao.deleteAll()
                categoryDao.deleteAll()
                accountDao.deleteAll()
            }
            if (accounts.isNotEmpty()) accountDao.upsertAll(accounts)
            if (categories.isNotEmpty()) categoryDao.upsertAll(categories)
            if (rules.isNotEmpty()) parsingRuleDao.upsertAll(rules)
            if (transactions.isNotEmpty()) transactionDao.upsertAll(transactions)
        }
    }
}
