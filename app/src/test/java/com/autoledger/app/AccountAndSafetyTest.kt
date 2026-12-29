package com.autoledger.app

import com.autoledger.app.backup.BackupPayload
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.parser.ParseResult
import com.autoledger.app.domain.parser.RawCaptureInput
import com.autoledger.app.domain.parser.RuleParserEngine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountAndSafetyTest {
    @Test
    fun customCardAccountRoutesByInstitutionAndLast4() {
        val customIcbcUnionPay = AccountEntity(
            id = "acct_custom_unionpay",
            name = "自定义工行银联卡",
            accountType = AccountType.CREDIT_CARD,
            institution = Institution.ICBC,
            cardLast4 = "9988",
            defaultCurrency = "CNY",
            isActive = true,
            sortOrder = 70
        )
        val accounts = DefaultSeedData.accounts + customIcbcUnionPay
        val result = RuleParserEngine.parse(
            RawCaptureInput(
                captureSource = CaptureSource.SMS,
                sourceAppOrSender = "95588",
                title = "95588",
                body = "您尾号9988卡12月29日快捷支付支出(山姆会员店)人民币300.00元。",
                capturedAtMillis = 1_000L
            ),
            DefaultSeedData.parsingRules,
            accounts
        )
        assertTrue(result is ParseResult.Matched)
        assertEquals("acct_custom_unionpay", (result as ParseResult.Matched).candidate.accountId)
    }

    @Test
    fun inactiveAccountIsSkippedDuringAutoRouting() {
        val disabledCard = AccountEntity(
            id = "acct_disabled_icbc",
            name = "已停用工行卡",
            accountType = AccountType.DEBIT_CARD,
            institution = Institution.ICBC,
            cardLast4 = "7766",
            defaultCurrency = "CNY",
            isActive = false,
            sortOrder = 70
        )
        val result = RuleParserEngine.parse(
            RawCaptureInput(
                captureSource = CaptureSource.SMS,
                sourceAppOrSender = "95588",
                title = "95588",
                body = "您尾号7766卡12月29日快捷支付支出(超市)人民币20.00元。",
                capturedAtMillis = 1_000L
            ),
            DefaultSeedData.parsingRules,
            DefaultSeedData.accounts + disabledCard
        )
        assertTrue(result is ParseResult.Matched)
        assertEquals(DefaultSeedData.ACCT_ICBC_DEBIT, (result as ParseResult.Matched).candidate.accountId)
    }

    @Test
    fun backupRoundTripPreservesCustomInactiveAccountAndCustomizedRule() {
        val customAccount = AccountEntity(
            id = "acct_custom_cash",
            name = "现金钱包",
            accountType = AccountType.WALLET,
            institution = Institution.OTHER,
            cardLast4 = "",
            defaultCurrency = "CNY",
            isActive = false,
            sortOrder = 75
        )
        val customRule = DefaultSeedData.parsingRules.first().copy(
            enabled = false,
            isBuiltIn = false,
            name = "用户自定义规则"
        )
        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtMillis = 1_760_000_000_000L,
            accounts = DefaultSeedData.accounts + customAccount,
            categories = DefaultSeedData.categories,
            transactions = listOf(
                TransactionEntity(
                    id = "tx-custom",
                    type = TransactionType.EXPENSE,
                    amountMinor = 100L,
                    currency = "CNY",
                    accountId = customAccount.id,
                    categoryId = DefaultSeedData.CAT_EXP_SURVIVAL,
                    merchant = "测试",
                    sourceChannel = SourceChannel.MANUAL,
                    status = BillStatus.CONFIRMED,
                    occurredAtMillis = 1_760_000_000_000L,
                    createdAtMillis = 1_760_000_000_000L,
                    updatedAtMillis = 1_760_000_000_000L
                )
            ),
            parsingRules = listOf(customRule)
        )
        val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<BackupPayload>(json.encodeToString(payload))
        assertEquals(payload, decoded)
    }
}
