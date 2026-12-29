package com.autoledger.app.domain.parser

import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.ParsingRuleEntity
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType

data class RawCaptureInput(
    val captureSource: CaptureSource,
    val sourceAppOrSender: String,
    val title: String,
    val body: String,
    val capturedAtMillis: Long
)

data class ParsedCandidate(
    val ruleId: String,
    val ruleName: String,
    val type: TransactionType,
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val cardLast4: String,
    val accountId: String,
    val targetAccountId: String?,
    val categoryId: String,
    val sourceChannel: SourceChannel,
    val note: String
)

sealed interface ParseResult {
    data class Matched(val candidate: ParsedCandidate) : ParseResult
    data class IgnoredNoise(val reason: String) : ParseResult
    data class Unmatched(val reason: String) : ParseResult
}

object RuleParserEngine {
    private val WECHAT_PAYMENT_TITLE_REGEX =
        Regex("(微信支付|微信收款助手|支付凭证|付款成功|扣费凭证|收款通知|二维码收款|微信记账本|退款|中国工商银行|工银微金融|工商银行|招商银行|招行)")
    private val ICBC_CREDIT_HINT_REGEX = Regex("(信用卡|贷记卡|VISA|Visa|visa|全币种)")
    private val WHITESPACE_NORMALIZER = Regex("\\s+")

    fun parse(
        input: RawCaptureInput,
        enabledRules: List<ParsingRuleEntity>,
        accounts: List<AccountEntity>
    ): ParseResult {
        val effectiveSource = if (input.captureSource == CaptureSource.SIMULATION) {
            inferSourceForSimulation(input.sourceAppOrSender)
        } else {
            input.captureSource
        }

        val matchingSourceRules = enabledRules
            .asSequence()
            .filter { it.enabled && it.captureSource == effectiveSource }
            .filter { sourceMatches(it.captureSource, it.sourceMatcher, input.sourceAppOrSender) }
            .sortedBy { it.priority }
            .toList()

        if (matchingSourceRules.isEmpty()) {
            return ParseResult.IgnoredNoise("非白名单来源: ${input.sourceAppOrSender}")
        }

        // Reject regular WeChat chat/group notifications strictly before running body regexes.
        if (effectiveSource == CaptureSource.NOTIFICATION &&
            input.sourceAppOrSender.equals("com.tencent.mm", ignoreCase = true) &&
            !WECHAT_PAYMENT_TITLE_REGEX.containsMatchIn(input.title)
        ) {
            return ParseResult.IgnoredNoise("微信非支付通知(标题不匹配)")
        }

        val cleanTitle = input.title.trim()
        val cleanBody = input.body.replace("\r", "").trim()

        for (rule in matchingSourceRules) {
            val titleOk = if (rule.titleRegex.isBlank()) {
                true
            } else {
                safeRegex(rule.titleRegex)?.containsMatchIn(cleanTitle) == true
            }
            if (!titleOk) continue

            val regex = safeRegex(rule.bodyRegex) ?: continue
            val match = regex.find(cleanBody) ?: continue

            val rawAmount = groupValue(match, rule.amountGroup) ?: continue
            val amountMinor = MoneyParser.parseMinorUnits(rawAmount) ?: continue

            val rawCurrency = if (rule.currencyGroup > 0) groupValue(match, rule.currencyGroup) else null
            val currency = MoneyParser.normalizeCurrency(rawCurrency, rule.defaultCurrency)

            val rawMerchant = if (rule.merchantGroup > 0) groupValue(match, rule.merchantGroup) else null
            val merchant = rawMerchant
                ?.replace(WHITESPACE_NORMALIZER, " ")
                ?.trim(' ', '，', ',', '。', '；', ';', '：', ':', '-', '(', ')')
                .orEmpty()

            val cardLast4 = if (rule.cardLast4Group > 0) {
                groupValue(match, rule.cardLast4Group)?.trim().orEmpty()
            } else {
                ""
            }

            val resolvedAccountId = resolveAccountId(
                rule = rule,
                cardLast4 = cardLast4,
                hintText = "$cleanTitle $cleanBody",
                accounts = accounts
            )

            val sourceChannel = institutionToSourceChannel(rule.defaultInstitution)
            val noteParts = mutableListOf<String>()
            if (cardLast4.isNotEmpty()) {
                noteParts.add("尾号$cardLast4")
            }
            if (input.captureSource == CaptureSource.SIMULATION) {
                noteParts.add("模拟样本")
            }

            return ParseResult.Matched(
                ParsedCandidate(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    type = rule.transactionType,
                    amountMinor = amountMinor,
                    currency = currency,
                    merchant = merchant,
                    cardLast4 = cardLast4,
                    accountId = resolvedAccountId,
                    targetAccountId = if (rule.transactionType == TransactionType.TRANSFER &&
                        resolvedAccountId != DefaultSeedData.ACCT_ICBC_VISA &&
                        ICBC_CREDIT_HINT_REGEX.containsMatchIn("$cleanTitle $cleanBody")
                    ) {
                        DefaultSeedData.ACCT_ICBC_VISA
                    } else {
                        null
                    },
                    categoryId = rule.defaultCategoryId,
                    sourceChannel = sourceChannel,
                    note = noteParts.joinToString(" | ")
                )
            )
        }

        return ParseResult.Unmatched("已进入白名单但未命中任何解析规则")
    }

    fun sourceMatches(
        captureSource: CaptureSource,
        matcher: String,
        actualSource: String
    ): Boolean {
        val m = matcher.trim()
        val s = actualSource.trim()
        if (m.isEmpty() || s.isEmpty()) return false
        return when (captureSource) {
            CaptureSource.SMS -> s.contains(m, ignoreCase = true)
            CaptureSource.NOTIFICATION, CaptureSource.ACCESSIBILITY, CaptureSource.SIMULATION ->
                s.equals(m, ignoreCase = true)
        }
    }

    private fun resolveAccountId(
        rule: ParsingRuleEntity,
        cardLast4: String,
        hintText: String,
        accounts: List<AccountEntity>
    ): String {
        // 1. Prefer exact cardLast4 + institution match (handles ICBC debit vs ICBC Visa accurately).
        if (cardLast4.isNotEmpty()) {
            val matchedByLast4 = accounts.firstOrNull { account ->
                account.isActive &&
                    account.institution == rule.defaultInstitution &&
                    account.cardLast4.isNotBlank() &&
                    account.cardLast4.trim() == cardLast4
            }
            if (matchedByLast4 != null) return matchedByLast4.id
        }

        // 2. For ICBC messages without matched cardLast4, check explicit credit/Visa hints.
        if (rule.defaultInstitution == Institution.ICBC && ICBC_CREDIT_HINT_REGEX.containsMatchIn(hintText)) {
            val icbcCredit = accounts.firstOrNull {
                it.isActive && it.institution == Institution.ICBC && it.accountType == AccountType.CREDIT_CARD
            }
            if (icbcCredit != null) return icbcCredit.id
        }

        return rule.defaultAccountId
    }

    private fun inferSourceForSimulation(sourceAppOrSender: String): CaptureSource {
        return if (sourceAppOrSender.all { it.isDigit() || it == '+' || it == '-' }) {
            CaptureSource.SMS
        } else {
            CaptureSource.NOTIFICATION
        }
    }

    private fun institutionToSourceChannel(institution: Institution): SourceChannel {
        return when (institution) {
            Institution.WECHAT -> SourceChannel.WECHAT_PAY
            Institution.ALIPAY -> SourceChannel.ALIPAY
            Institution.ICBC -> SourceChannel.ICBC
            Institution.CMB -> SourceChannel.CMB
            Institution.OTHER -> SourceChannel.MANUAL
        }
    }

    private fun groupValue(match: MatchResult, groupIndex: Int): String? {
        if (groupIndex <= 0 || groupIndex >= match.groupValues.size) return null
        return match.groupValues[groupIndex].takeIf { it.isNotBlank() }
    }

    private fun safeRegex(pattern: String): Regex? {
        return try {
            Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        } catch (_: Exception) {
            null
        }
    }
}
