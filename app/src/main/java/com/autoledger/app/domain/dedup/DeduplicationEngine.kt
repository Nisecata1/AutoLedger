package com.autoledger.app.domain.dedup

import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.parser.ParsedCandidate
import kotlin.math.abs

sealed interface DeduplicationDecision {
    data object InsertNew : DeduplicationDecision
    data class IgnoreDuplicate(val existingId: String, val reason: String) : DeduplicationDecision
    data class MergeIntoExisting(
        val existing: TransactionEntity,
        val updatedAccountId: String,
        val updatedMerchant: String,
        val updatedNote: String,
        val reason: String
    ) : DeduplicationDecision
}

object DeduplicationEngine {
    const val SAME_SOURCE_WINDOW_MS = 10_000L
    const val CROSS_CHANNEL_WINDOW_MS = 60_000L

    private val GENERIC_BANK_MERCHANTS = setOf(
        "",
        "快捷支付",
        "财付通",
        "微信支付",
        "支付宝",
        "支付宝-快捷支付",
        "网银在线",
        "网上支付"
    )

    private val WALLET_CHANNELS = setOf(SourceChannel.WECHAT_PAY, SourceChannel.ALIPAY)
    private val BANK_CHANNELS = setOf(SourceChannel.ICBC, SourceChannel.CMB)

    fun buildFingerprint(candidate: ParsedCandidate, occurredAtMillis: Long): String {
        val bucket = occurredAtMillis / SAME_SOURCE_WINDOW_MS
        return "${candidate.sourceChannel.name}|${candidate.type.name}|${candidate.currency}|${candidate.amountMinor}|$bucket"
    }

    fun evaluate(
        candidate: ParsedCandidate,
        occurredAtMillis: Long,
        recentTransactions: List<TransactionEntity>
    ): DeduplicationDecision {
        // Pass 1: Same channel within 10s (e.g., Accessibility + Notification or duplicate push).
        val sameChannelMatch = recentTransactions.firstOrNull { existing ->
            existing.sourceChannel == candidate.sourceChannel &&
                existing.type == candidate.type &&
                existing.amountMinor == candidate.amountMinor &&
                existing.currency.equals(candidate.currency, ignoreCase = true) &&
                abs(occurredAtMillis - existing.occurredAtMillis) <= SAME_SOURCE_WINDOW_MS
        }
        if (sameChannelMatch != null) {
            val existingMerchantMissing = sameChannelMatch.merchant.isBlank()
            val candidateHasMerchant = candidate.merchant.isNotBlank()
            return if (existingMerchantMissing && candidateHasMerchant) {
                DeduplicationDecision.MergeIntoExisting(
                    existing = sameChannelMatch,
                    updatedAccountId = sameChannelMatch.accountId,
                    updatedMerchant = candidate.merchant,
                    updatedNote = mergeNotes(sameChannelMatch.note, candidate.note),
                    reason = "同渠道10秒内补全商户名"
                )
            } else {
                DeduplicationDecision.IgnoreDuplicate(
                    existingId = sameChannelMatch.id,
                    reason = "同渠道10秒内重复事件"
                )
            }
        }

        // Pass 2: Cross-channel wallet + bank pair within 60s.
        val crossMatch = recentTransactions.firstOrNull { existing ->
            typesCompatible(existing.type, candidate.type) &&
                existing.amountMinor == candidate.amountMinor &&
                existing.currency.equals(candidate.currency, ignoreCase = true) &&
                isWalletBankPair(existing.sourceChannel, candidate.sourceChannel) &&
                abs(occurredAtMillis - existing.occurredAtMillis) <= CROSS_CHANNEL_WINDOW_MS
        }
        if (crossMatch != null) {
            val existingIsBank = crossMatch.sourceChannel in BANK_CHANNELS
            val bankAccountId = if (existingIsBank) crossMatch.accountId else candidate.accountId
            val preferredMerchant = pickBestMerchant(
                existingMerchant = crossMatch.merchant,
                existingIsBank = existingIsBank,
                candidateMerchant = candidate.merchant,
                candidateIsBank = candidate.sourceChannel in BANK_CHANNELS
            )
            val pairLabel = "已合并:${crossMatch.sourceChannel.displayName}+${candidate.sourceChannel.displayName}"
            val updatedNote = mergeNotes(mergeNotes(crossMatch.note, candidate.note), pairLabel)
            return DeduplicationDecision.MergeIntoExisting(
                existing = crossMatch,
                updatedAccountId = bankAccountId,
                updatedMerchant = preferredMerchant,
                updatedNote = updatedNote,
                reason = "跨渠道60秒内合并(${crossMatch.sourceChannel.displayName}+${candidate.sourceChannel.displayName})"
            )
        }

        return DeduplicationDecision.InsertNew
    }

    private fun isWalletBankPair(first: SourceChannel, second: SourceChannel): Boolean {
        return (first in WALLET_CHANNELS && second in BANK_CHANNELS) ||
            (first in BANK_CHANNELS && second in WALLET_CHANNELS)
    }

    private fun typesCompatible(first: TransactionType, second: TransactionType): Boolean {
        return first == second
    }

    private fun pickBestMerchant(
        existingMerchant: String,
        existingIsBank: Boolean,
        candidateMerchant: String,
        candidateIsBank: Boolean
    ): String {
        val existingSpecific = existingMerchant.trim() !in GENERIC_BANK_MERCHANTS
        val candidateSpecific = candidateMerchant.trim() !in GENERIC_BANK_MERCHANTS
        return when {
            !existingIsBank && existingSpecific -> existingMerchant
            !candidateIsBank && candidateSpecific -> candidateMerchant
            candidateSpecific -> candidateMerchant
            existingSpecific -> existingMerchant
            existingMerchant.isNotBlank() -> existingMerchant
            else -> candidateMerchant
        }
    }

    private fun mergeNotes(base: String, extra: String): String {
        val parts = mutableListOf<String>()
        base.split("|").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            if (it !in parts) parts.add(it)
        }
        extra.split("|").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            if (it !in parts) parts.add(it)
        }
        return parts.joinToString(" | ")
    }
}
