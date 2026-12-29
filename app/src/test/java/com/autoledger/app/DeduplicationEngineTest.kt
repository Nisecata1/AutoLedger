package com.autoledger.app

import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.dedup.DeduplicationDecision
import com.autoledger.app.domain.dedup.DeduplicationEngine
import com.autoledger.app.domain.parser.ParsedCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeduplicationEngineTest {
    private fun tx(
        id: String,
        channel: SourceChannel,
        accountId: String,
        merchant: String,
        amountMinor: Long,
        occurredAtMillis: Long,
        currency: String = "CNY",
        note: String = ""
    ) = TransactionEntity(
        id = id,
        type = TransactionType.EXPENSE,
        amountMinor = amountMinor,
        currency = currency,
        accountId = accountId,
        categoryId = DefaultSeedData.CAT_EXP_UNCATEGORIZED,
        merchant = merchant,
        note = note,
        sourceChannel = channel,
        status = BillStatus.PENDING,
        occurredAtMillis = occurredAtMillis,
        createdAtMillis = occurredAtMillis,
        updatedAtMillis = occurredAtMillis
    )

    private fun cand(
        channel: SourceChannel,
        accountId: String,
        merchant: String,
        amountMinor: Long,
        currency: String = "CNY",
        note: String = ""
    ) = ParsedCandidate(
        ruleId = "r1",
        ruleName = "test",
        type = TransactionType.EXPENSE,
        amountMinor = amountMinor,
        currency = currency,
        merchant = merchant,
        cardLast4 = "",
        accountId = accountId,
        targetAccountId = null,
        categoryId = DefaultSeedData.CAT_EXP_UNCATEGORIZED,
        sourceChannel = channel,
        note = note
    )

    @Test
    fun ignoresSameChannelDuplicateWithin10Seconds() {
        val existing = tx("t1", SourceChannel.WECHAT_PAY, DefaultSeedData.ACCT_WECHAT, "全家", 3250L, 100_000L)
        val decision = DeduplicationEngine.evaluate(
            cand(SourceChannel.WECHAT_PAY, DefaultSeedData.ACCT_WECHAT, "全家", 3250L),
            105_000L,
            listOf(existing)
        )
        assertTrue(decision is DeduplicationDecision.IgnoreDuplicate)
    }

    @Test
    fun mergesWechatThenCmbKeepingBankAccountAndWalletMerchant() {
        val existing = tx("t1", SourceChannel.WECHAT_PAY, DefaultSeedData.ACCT_WECHAT, "喜茶", 6800L, 100_000L)
        val decision = DeduplicationEngine.evaluate(
            cand(SourceChannel.CMB, DefaultSeedData.ACCT_CMB_MC_DEBIT, "财付通", 6800L, note = "尾号4321"),
            104_000L,
            listOf(existing)
        )
        assertTrue(decision is DeduplicationDecision.MergeIntoExisting)
        val merged = decision as DeduplicationDecision.MergeIntoExisting
        assertEquals(DefaultSeedData.ACCT_CMB_MC_DEBIT, merged.updatedAccountId)
        assertEquals("喜茶", merged.updatedMerchant)
        assertTrue(merged.updatedNote.contains("尾号4321"))
    }

    @Test
    fun mergesReverseOrderIcbcVisaThenAlipay() {
        val existing = tx("t1", SourceChannel.ICBC, DefaultSeedData.ACCT_ICBC_VISA, "支付宝-快捷支付", 4100L, 100_000L)
        val decision = DeduplicationEngine.evaluate(
            cand(SourceChannel.ALIPAY, DefaultSeedData.ACCT_ALIPAY, "星巴克", 4100L),
            115_000L,
            listOf(existing)
        )
        assertTrue(decision is DeduplicationDecision.MergeIntoExisting)
        val merged = decision as DeduplicationDecision.MergeIntoExisting
        assertEquals(DefaultSeedData.ACCT_ICBC_VISA, merged.updatedAccountId)
        assertEquals("星巴克", merged.updatedMerchant)
    }

    @Test
    fun insertsSeparateTransactionOutside60SecondWindow() {
        val existing = tx("t1", SourceChannel.WECHAT_PAY, DefaultSeedData.ACCT_WECHAT, "喜茶", 6800L, 100_000L)
        val decision = DeduplicationEngine.evaluate(
            cand(SourceChannel.CMB, DefaultSeedData.ACCT_CMB_MC_DEBIT, "财付通", 6800L),
            165_000L,
            listOf(existing)
        )
        assertTrue(decision is DeduplicationDecision.InsertNew)
    }
}
