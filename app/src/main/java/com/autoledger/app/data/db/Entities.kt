package com.autoledger.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.RawEventStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val accountType: AccountType,
    val institution: Institution,
    val cardLast4: String = "",
    val defaultCurrency: String = "CNY",
    val isActive: Boolean = true,
    val sortOrder: Int = 0
)

@Serializable
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val direction: TransactionType,
    val isQuickAction: Boolean = false,
    val sortOrder: Int = 0
)

@Serializable
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["occurredAtMillis"]),
        Index(value = ["status"]),
        Index(value = ["amountMinor", "currency", "occurredAtMillis"]),
        Index(value = ["dedupFingerprint"])
    ]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: TransactionType,
    val amountMinor: Long,
    val currency: String = "CNY",
    val cnyAmountMinor: Long? = null,
    val accountId: String,
    val targetAccountId: String? = null,
    val categoryId: String,
    val merchant: String = "",
    val note: String = "",
    val sourceChannel: SourceChannel,
    val status: BillStatus = BillStatus.PENDING,
    val dedupFingerprint: String = "",
    val occurredAtMillis: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Serializable
@Entity(
    tableName = "raw_events",
    indices = [Index(value = ["capturedAtMillis"])]
)
data class RawEventEntity(
    @PrimaryKey val id: String,
    val captureSource: CaptureSource,
    val sourceAppOrSender: String,
    val title: String,
    val body: String,
    val capturedAtMillis: Long,
    val status: RawEventStatus = RawEventStatus.UNMATCHED,
    val matchedRuleId: String? = null,
    val linkedTransactionId: String? = null,
    val diagnosticMessage: String = ""
)

@Serializable
@Entity(
    tableName = "parsing_rules",
    indices = [Index(value = ["captureSource", "enabled", "priority"])]
)
data class ParsingRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val captureSource: CaptureSource,
    val sourceMatcher: String,
    val titleRegex: String = "",
    val bodyRegex: String,
    val amountGroup: Int = 1,
    val currencyGroup: Int = 0,
    val merchantGroup: Int = 0,
    val cardLast4Group: Int = 0,
    val transactionType: TransactionType,
    val defaultAccountId: String,
    val defaultInstitution: Institution,
    val defaultCurrency: String = "CNY",
    val defaultCategoryId: String,
    val isBuiltIn: Boolean = false
)
