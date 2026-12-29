package com.autoledger.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.RawEventStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE isActive = 1 ORDER BY sortOrder ASC, name ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<AccountEntity>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(accounts: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Query("UPDATE accounts SET cardLast4 = :cardLast4 WHERE id = :id")
    suspend fun updateCardLast4(id: String, cardLast4: String)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY direction ASC, sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE direction = 'EXPENSE' AND isQuickAction = 1 ORDER BY sortOrder ASC, name ASC")
    suspend fun getQuickActionExpenseCategoriesOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CategoryEntity?

    @Query("SELECT * FROM categories ORDER BY direction ASC, sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id LIKE 'cat_dolphin_%' AND id NOT IN (SELECT DISTINCT categoryId FROM transactions)")
    suspend fun deleteUnusedDolphinCategories()

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, createdAtMillis DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE occurredAtMillis >= :startMillis AND occurredAtMillis < :endMillis ORDER BY occurredAtMillis DESC")
    fun observeInRange(startMillis: Long, endMillis: Long): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM transactions
        WHERE occurredAtMillis >= :fromMillis
          AND occurredAtMillis <= :toMillis
          AND amountMinor = :amountMinor
          AND currency = :currency
          AND status != 'IGNORED'
        ORDER BY occurredAtMillis DESC
        """
    )
    suspend fun findRecentCandidates(
        fromMillis: Long,
        toMillis: Long,
        amountMinor: Long,
        currency: String
    ): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transactions: List<TransactionEntity>)

    @Query(
        """
        UPDATE transactions
        SET categoryId = :categoryId, status = :status, updatedAtMillis = :updatedAtMillis
        WHERE id = :id
        """
    )
    suspend fun updateCategoryAndStatus(
        id: String,
        categoryId: String,
        status: BillStatus,
        updatedAtMillis: Long
    )

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId OR targetAccountId = :accountId")
    suspend fun countByAccountId(accountId: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    suspend fun countByCategoryId(categoryId: String): Int

    @Query(
        """
        UPDATE transactions
        SET categoryId = :targetCategoryId, updatedAtMillis = :updatedAtMillis
        WHERE categoryId = :sourceCategoryId
        """
    )
    suspend fun reassignCategory(
        sourceCategoryId: String,
        targetCategoryId: String,
        updatedAtMillis: Long
    ): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId NOT IN (SELECT id FROM categories)")
    suspend fun countOrphanCategoryTransactions(): Int

    @Query(
        """
        UPDATE transactions
        SET categoryId = CASE type
            WHEN 'INCOME' THEN :incomeFallbackId
            WHEN 'REFUND' THEN :refundFallbackId
            WHEN 'TRANSFER' THEN :transferFallbackId
            ELSE :expenseFallbackId
        END,
        updatedAtMillis = :updatedAtMillis
        WHERE categoryId NOT IN (SELECT id FROM categories)
        """
    )
    suspend fun repairOrphanCategoryTransactions(
        expenseFallbackId: String,
        incomeFallbackId: String,
        refundFallbackId: String,
        transferFallbackId: String,
        updatedAtMillis: Long
    ): Int

    @Query("DELETE FROM transactions WHERE accountId = :accountId")
    suspend fun deleteByAccountId(accountId: String)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface RawEventDao {
    @Query("SELECT * FROM raw_events ORDER BY capturedAtMillis DESC LIMIT 200")
    fun observeLatest(): Flow<List<RawEventEntity>>

    @Query("SELECT * FROM raw_events WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RawEventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: RawEventEntity)

    @Update
    suspend fun update(event: RawEventEntity)

    @Query(
        """
        UPDATE raw_events
        SET status = :status,
            matchedRuleId = :matchedRuleId,
            linkedTransactionId = :linkedTransactionId,
            diagnosticMessage = :diagnosticMessage
        WHERE id = :id
        """
    )
    suspend fun updateResult(
        id: String,
        status: RawEventStatus,
        matchedRuleId: String?,
        linkedTransactionId: String?,
        diagnosticMessage: String
    )

    @Query("DELETE FROM raw_events WHERE capturedAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM raw_events WHERE captureSource = :source")
    suspend fun deleteAllBySource(source: com.autoledger.app.data.model.CaptureSource)

    @Query("DELETE FROM raw_events")
    suspend fun deleteAll()
}

@Dao
interface ParsingRuleDao {
    @Query("SELECT * FROM parsing_rules ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<ParsingRuleEntity>>

    @Query("SELECT * FROM parsing_rules WHERE enabled = 1 ORDER BY priority ASC, name ASC")
    suspend fun getEnabledRulesOnce(): List<ParsingRuleEntity>

    @Query("SELECT * FROM parsing_rules ORDER BY priority ASC, name ASC")
    suspend fun getAllOnce(): List<ParsingRuleEntity>

    @Query("SELECT COUNT(*) FROM parsing_rules")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<ParsingRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: ParsingRuleEntity)

    @Query("DELETE FROM parsing_rules WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE parsing_rules SET defaultCategoryId = :targetCategoryId WHERE defaultCategoryId = :sourceCategoryId")
    suspend fun reassignDefaultCategory(sourceCategoryId: String, targetCategoryId: String)

    @Query("DELETE FROM parsing_rules WHERE isBuiltIn = 1")
    suspend fun deleteBuiltIn()

    @Query("DELETE FROM parsing_rules")
    suspend fun deleteAll()
}
