package com.autoledger.app

import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.parser.ParseResult
import com.autoledger.app.domain.parser.RawCaptureInput
import com.autoledger.app.domain.parser.RuleParserEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleParserEngineTest {
    private val accounts = DefaultSeedData.accounts.map { acc ->
        when (acc.id) {
            DefaultSeedData.ACCT_ICBC_DEBIT -> acc.copy(cardLast4 = "1234")
            DefaultSeedData.ACCT_ICBC_VISA -> acc.copy(cardLast4 = "6789")
            DefaultSeedData.ACCT_CMB_MC_DEBIT -> acc.copy(cardLast4 = "4321")
            else -> acc
        }
    }
    private val rules = DefaultSeedData.parsingRules

    @Test
    fun wechatExpenseAndRefundAndIncome() {
        val exp = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.tencent.mm", "微信支付", "已支付¥32.50，收款方：全家便利店", 1_000L),
            rules,
            accounts
        )
        assertTrue(exp is ParseResult.Matched)
        val c1 = (exp as ParseResult.Matched).candidate
        assertEquals(TransactionType.EXPENSE, c1.type)
        assertEquals(3250L, c1.amountMinor)
        assertEquals("CNY", c1.currency)
        assertEquals("全家便利店", c1.merchant)
        assertEquals(SourceChannel.WECHAT_PAY, c1.sourceChannel)

        val refund = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.tencent.mm", "微信支付", "向美团外卖退款¥18.80元", 2_000L),
            rules,
            accounts
        )
        assertTrue(refund is ParseResult.Matched)
        assertEquals(TransactionType.REFUND, (refund as ParseResult.Matched).candidate.type)
        assertEquals(1880L, refund.candidate.amountMinor)

        val inc = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.tencent.mm", "微信收款助手", "收到¥200.00元，来自：李四", 3_000L),
            rules,
            accounts
        )
        assertTrue(inc is ParseResult.Matched)
        assertEquals(TransactionType.INCOME, (inc as ParseResult.Matched).candidate.type)
        assertEquals(20000L, inc.candidate.amountMinor)
    }

    @Test
    fun wechatRegularChatIsStrictlyIgnored() {
        val result = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.tencent.mm", "张三", "今天已支付¥100元，记得转我", 1_000L),
            rules,
            accounts
        )
        assertTrue(result is ParseResult.IgnoredNoise)
    }

    @Test
    fun alipayExpenseAndCreditRepayment() {
        val exp = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.eg.android.AlipayGphone", "支付宝", "您已向星巴克成功付款¥41.00", 1_000L),
            rules,
            accounts
        )
        assertTrue(exp is ParseResult.Matched)
        val c1 = (exp as ParseResult.Matched).candidate
        assertEquals(TransactionType.EXPENSE, c1.type)
        assertEquals(4100L, c1.amountMinor)
        assertEquals("星巴克", c1.merchant)

        val alt = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.eg.android.AlipayGphone", "支付宝交易提醒", "你有一笔28.50元的支出，商户：罗森便利店", 1_500L),
            rules,
            accounts
        )
        assertTrue(alt is ParseResult.Matched)
        val cAlt = (alt as ParseResult.Matched).candidate
        assertEquals(2850L, cAlt.amountMinor)
        assertEquals("罗森便利店", cAlt.merchant)

        val repay = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.NOTIFICATION, "com.eg.android.AlipayGphone", "支付宝", "信用卡自动还款¥1,500.00元成功", 2_000L),
            rules,
            accounts
        )
        assertTrue(repay is ParseResult.Matched)
        assertEquals(TransactionType.TRANSFER, (repay as ParseResult.Matched).candidate.type)
        assertEquals(150000L, repay.candidate.amountMinor)
    }

    @Test
    fun wechatOfficialAccountBankNotificationsMatchWhileChatRejected() {
        val icbcWx = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.NOTIFICATION,
                "com.tencent.mm",
                "中国工商银行客户服务",
                "您尾号1234卡支出(京东商城)人民币128.00元。",
                1_000L
            ),
            rules,
            accounts
        )
        assertTrue(icbcWx is ParseResult.Matched)
        val icbcC = (icbcWx as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_ICBC_DEBIT, icbcC.accountId)
        assertEquals(12800L, icbcC.amountMinor)
        assertEquals("京东商城", icbcC.merchant)
        assertEquals(SourceChannel.ICBC, icbcC.sourceChannel)

        val cmbWxFx = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.NOTIFICATION,
                "com.tencent.mm",
                "招商银行信用卡",
                "您尾号4321消费USD 9.99，商户Apple",
                2_000L
            ),
            rules,
            accounts
        )
        assertTrue(cmbWxFx is ParseResult.Matched)
        val cmbC = (cmbWxFx as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_CMB_MC_DEBIT, cmbC.accountId)
        assertEquals("USD", cmbC.currency)
        assertEquals(999L, cmbC.amountMinor)
        assertEquals("Apple", cmbC.merchant)
    }

    @Test
    fun bankAppNotificationsMatchWithOrWithoutCardLast4() {
        val icbcApp = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.NOTIFICATION,
                "com.icbc",
                "工商银行",
                "您信用卡消费USD 25.00，商户Google",
                1_000L
            ),
            rules,
            accounts
        )
        assertTrue(icbcApp is ParseResult.Matched)
        val icbcC = (icbcApp as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_ICBC_VISA, icbcC.accountId)
        assertEquals("USD", icbcC.currency)
        assertEquals(2500L, icbcC.amountMinor)

        val cmbApp = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.NOTIFICATION,
                "cmb.pb",
                "招商银行",
                "您账户4321快捷支付人民币52.00元，付给瑞幸咖啡",
                2_000L
            ),
            rules,
            accounts
        )
        assertTrue(cmbApp is ParseResult.Matched)
        val cmbC = (cmbApp as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_CMB_MC_DEBIT, cmbC.accountId)
        assertEquals(5200L, cmbC.amountMinor)
        assertEquals("瑞幸咖啡", cmbC.merchant)
    }

    @Test
    fun icbcDisambiguatesDebitVsVisaByLast4AndForeignCurrency() {
        val debit = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "106980095588", "95588", "您尾号1234卡12月23日快捷支付支出(美团外卖)人民币45.80元。", 1_000L),
            rules,
            accounts
        )
        assertTrue(debit is ParseResult.Matched)
        val dc = (debit as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_ICBC_DEBIT, dc.accountId)
        assertEquals(4580L, dc.amountMinor)
        assertEquals("CNY", dc.currency)
        assertEquals("美团外卖", dc.merchant)

        val visaUsd = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "95588", "95588", "您尾号6789的Visa信用卡12月23日消费USD 19.99，商户OpenAI。", 2_000L),
            rules,
            accounts
        )
        assertTrue(visaUsd is ParseResult.Matched)
        val vc = (visaUsd as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_ICBC_VISA, vc.accountId)
        assertEquals(1999L, vc.amountMinor)
        assertEquals("USD", vc.currency)
        assertEquals("OpenAI", vc.merchant)

        val visaJpy = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "95588", "95588", "您尾号6789信用卡消费日元1500，商户Amazon JP。", 3_000L),
            rules,
            accounts
        )
        assertTrue(visaJpy is ParseResult.Matched)
        assertEquals("JPY", (visaJpy as ParseResult.Matched).candidate.currency)
        assertEquals(150000L, visaJpy.candidate.amountMinor)

        val repay = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "95588", "95588", "您尾号6789信用卡自动还款人民币2,300.00元成功。", 4_000L),
            rules,
            accounts
        )
        assertTrue(repay is ParseResult.Matched)
        assertEquals(TransactionType.TRANSFER, (repay as ParseResult.Matched).candidate.type)
        assertEquals(DefaultSeedData.ACCT_ICBC_VISA, repay.candidate.accountId)
    }

    @Test
    fun cmbMastercardDebitCnyAndFxAndIncome() {
        val fx = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "95555", "95555", "您账户4321于12月23日消费EUR 12.50，商户Steam。", 1_000L),
            rules,
            accounts
        )
        assertTrue(fx is ParseResult.Matched)
        val fc = (fx as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_CMB_MC_DEBIT, fc.accountId)
        assertEquals("EUR", fc.currency)
        assertEquals(1250L, fc.amountMinor)
        assertEquals("Steam", fc.merchant)

        val cny = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "1065502095555", "95555", "您账户4321于12月23日快捷支付人民币68.00元，付给财付通。", 2_000L),
            rules,
            accounts
        )
        assertTrue(cny is ParseResult.Matched)
        val cc = (cny as ParseResult.Matched).candidate
        assertEquals(DefaultSeedData.ACCT_CMB_MC_DEBIT, cc.accountId)
        assertEquals(6800L, cc.amountMinor)
        assertEquals("CNY", cc.currency)

        val income = RuleParserEngine.parse(
            RawCaptureInput(CaptureSource.SMS, "95555", "95555", "您账户4321于12月23日入账人民币5000.00元。", 3_000L),
            rules,
            accounts
        )
        assertTrue(income is ParseResult.Matched)
        assertEquals(TransactionType.INCOME, (income as ParseResult.Matched).candidate.type)
    }

    @Test
    fun accessibilityPaymentSuccessSnippetMatches() {
        val result = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.ACCESSIBILITY,
                "com.tencent.mm",
                "微信支付页面",
                "支付成功 | ¥28.00 | 完成",
                1_000L
            ),
            rules,
            accounts
        )
        assertTrue(result is ParseResult.Matched)
        assertEquals(2800L, (result as ParseResult.Matched).candidate.amountMinor)

        val separated = RuleParserEngine.parse(
            RawCaptureInput(
                CaptureSource.ACCESSIBILITY,
                "com.eg.android.AlipayGphone",
                "支付宝支付页面",
                "付款成功 | 星巴克 | ￥ | 36.50 | 完成",
                2_000L
            ),
            rules,
            accounts
        )
        assertTrue(separated is ParseResult.Matched)
        assertEquals(3650L, (separated as ParseResult.Matched).candidate.amountMinor)
    }
}
