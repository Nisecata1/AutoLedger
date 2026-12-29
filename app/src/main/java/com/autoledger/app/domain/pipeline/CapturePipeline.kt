package com.autoledger.app.domain.pipeline

import com.autoledger.app.data.db.RawEventEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.RawEventStatus
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.dedup.DeduplicationDecision
import com.autoledger.app.domain.dedup.DeduplicationEngine
import com.autoledger.app.domain.parser.ParseResult
import com.autoledger.app.domain.parser.RawCaptureInput
import com.autoledger.app.domain.parser.RuleParserEngine
import java.util.UUID

interface ConfirmationPresenter {
    suspend fun onBillCaptured(transaction: TransactionEntity, accountName: String)
}

class CapturePipeline(
    private val repository: LedgerRepository,
    private val confirmationPresenter: ConfirmationPresenter,
    private val onDataChanged: () -> Unit = {}
) {
    suspend fun process(input: RawCaptureInput, persistRawEvent: Boolean = true): RawEventEntity {
        repository.ensureSeeded()
        val rawId = UUID.randomUUID().toString()
        val initialEvent = RawEventEntity(
            id = rawId,
            captureSource = input.captureSource,
            sourceAppOrSender = input.sourceAppOrSender,
            title = input.title,
            body = input.body,
            capturedAtMillis = input.capturedAtMillis
        )
        if (persistRawEvent) {
            repository.insertRawEvent(initialEvent)
        }
        return evaluateAndPersist(initialEvent, input)
    }

    suspend fun reparseRawEvent(eventId: String): RawEventEntity? {
        val existing = repository.getRawEventById(eventId) ?: return null
        val input = RawCaptureInput(
            captureSource = existing.captureSource,
            sourceAppOrSender = existing.sourceAppOrSender,
            title = existing.title,
            body = existing.body,
            capturedAtMillis = existing.capturedAtMillis
        )
        return evaluateAndPersist(existing, input)
    }

    private suspend fun evaluateAndPersist(
        rawEvent: RawEventEntity,
        input: RawCaptureInput
    ): RawEventEntity {
        val rules = repository.getEnabledRulesOnce()
        val accounts = repository.getAccountsOnce()
        val accountMap = accounts.associateBy { it.id }

        val parseResult = RuleParserEngine.parse(input, rules, accounts)
        val updatedEvent = when (parseResult) {
            is ParseResult.IgnoredNoise -> rawEvent.copy(
                status = RawEventStatus.IGNORED_NOISE,
                matchedRuleId = null,
                linkedTransactionId = null,
                diagnosticMessage = parseResult.reason
            )

            is ParseResult.Unmatched -> rawEvent.copy(
                status = RawEventStatus.UNMATCHED,
                matchedRuleId = null,
                linkedTransactionId = null,
                diagnosticMessage = parseResult.reason
            )

            is ParseResult.Matched -> {
                val candidate = parseResult.candidate
                val recent = repository.findRecentCandidates(
                    fromMillis = input.capturedAtMillis - DeduplicationEngine.CROSS_CHANNEL_WINDOW_MS,
                    toMillis = input.capturedAtMillis + DeduplicationEngine.CROSS_CHANNEL_WINDOW_MS,
                    amountMinor = candidate.amountMinor,
                    currency = candidate.currency
                )
                val decision = DeduplicationEngine.evaluate(
                    candidate = candidate,
                    occurredAtMillis = input.capturedAtMillis,
                    recentTransactions = recent
                )
                when (decision) {
                    is DeduplicationDecision.InsertNew -> {
                        val now = System.currentTimeMillis()
                        val tx = TransactionEntity(
                            id = UUID.randomUUID().toString(),
                            type = candidate.type,
                            amountMinor = candidate.amountMinor,
                            currency = candidate.currency,
                            accountId = candidate.accountId,
                            targetAccountId = candidate.targetAccountId,
                            categoryId = candidate.categoryId,
                            merchant = candidate.merchant,
                            note = candidate.note,
                            sourceChannel = candidate.sourceChannel,
                            status = BillStatus.PENDING,
                            dedupFingerprint = DeduplicationEngine.buildFingerprint(
                                candidate,
                                input.capturedAtMillis
                            ),
                            occurredAtMillis = input.capturedAtMillis,
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                        repository.upsertTransaction(tx)
                        onDataChanged()
                        val accountName = accountMap[tx.accountId]?.name ?: tx.accountId
                        confirmationPresenter.onBillCaptured(tx, accountName)
                        rawEvent.copy(
                            status = RawEventStatus.PARSED,
                            matchedRuleId = candidate.ruleId,
                            linkedTransactionId = tx.id,
                            diagnosticMessage = "命中[${candidate.ruleName}]并创建待确认账单"
                        )
                    }

                    is DeduplicationDecision.MergeIntoExisting -> {
                        val merged = decision.existing.copy(
                            accountId = decision.updatedAccountId,
                            merchant = decision.updatedMerchant,
                            note = decision.updatedNote,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                        repository.upsertTransaction(merged)
                        onDataChanged()
                        if (merged.status == BillStatus.PENDING) {
                            val accountName = accountMap[merged.accountId]?.name ?: merged.accountId
                            confirmationPresenter.onBillCaptured(merged, accountName)
                        }
                        rawEvent.copy(
                            status = RawEventStatus.MERGED,
                            matchedRuleId = candidate.ruleId,
                            linkedTransactionId = merged.id,
                            diagnosticMessage = decision.reason
                        )
                    }

                    is DeduplicationDecision.IgnoreDuplicate -> {
                        rawEvent.copy(
                            status = RawEventStatus.DUPLICATE,
                            matchedRuleId = candidate.ruleId,
                            linkedTransactionId = decision.existingId,
                            diagnosticMessage = decision.reason
                        )
                    }
                }
            }
        }

        repository.updateRawEventResult(
            id = updatedEvent.id,
            status = updatedEvent.status,
            matchedRuleId = updatedEvent.matchedRuleId,
            linkedTransactionId = updatedEvent.linkedTransactionId,
            diagnosticMessage = updatedEvent.diagnosticMessage
        )
        return updatedEvent
    }

    suspend fun runSimulation(sample: SimulationSample) {
        val baseTime = System.currentTimeMillis()
        sample.inputs(baseTime).forEach { input ->
            process(input, persistRawEvent = true)
        }
    }

    suspend fun clearSimulationData(): Int = repository.clearSimulationRecords()
}

enum class SimulationSample(val label: String) {
    WECHAT_EXPENSE("微信支付支出"),
    ALIPAY_EXPENSE("支付宝支出"),
    ICBC_VISA_USD("工行Visa美元消费"),
    ICBC_DEBIT_EXPENSE("工行储蓄卡支出"),
    ICBC_WX_OFFICIAL("工行微信服务号"),
    CMB_MC_EUR("招行万事达欧元"),
    CMB_APP_NOTIF("招行App动账通知"),
    CROSS_CHANNEL_PAIR("微信+招行跨渠道去重"),
    WECHAT_CHAT_NOISE("微信群聊噪声过滤");

    fun inputs(baseTimeMillis: Long): List<RawCaptureInput> = when (this) {
        WECHAT_EXPENSE -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "com.tencent.mm",
                title = "微信支付",
                body = "已支付¥32.50，收款方：全家便利店",
                capturedAtMillis = baseTimeMillis
            )
        )

        ALIPAY_EXPENSE -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "com.eg.android.AlipayGphone",
                title = "支付宝",
                body = "您已向星巴克成功付款¥41.00",
                capturedAtMillis = baseTimeMillis
            )
        )

        ICBC_VISA_USD -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "95588",
                title = "95588",
                body = "您尾号6789的Visa信用卡12月23日18:20消费USD 19.99，商户OpenAI。",
                capturedAtMillis = baseTimeMillis
            )
        )

        ICBC_DEBIT_EXPENSE -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "95588",
                title = "95588",
                body = "您尾号1234卡12月23日18:21快捷支付支出(美团外卖)人民币45.80元。",
                capturedAtMillis = baseTimeMillis
            )
        )

        ICBC_WX_OFFICIAL -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "com.tencent.mm",
                title = "中国工商银行客户服务",
                body = "您尾号1234卡支出(京东商城)人民币128.00元。",
                capturedAtMillis = baseTimeMillis
            )
        )

        CMB_MC_EUR -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "95555",
                title = "95555",
                body = "您账户4321于12月23日18:22消费EUR 12.50，商户Steam。",
                capturedAtMillis = baseTimeMillis
            )
        )

        CMB_APP_NOTIF -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "cmb.pb",
                title = "招商银行",
                body = "您账户4321快捷支付人民币52.00元，付给瑞幸咖啡",
                capturedAtMillis = baseTimeMillis
            )
        )

        CROSS_CHANNEL_PAIR -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "com.tencent.mm",
                title = "微信支付",
                body = "已支付¥68.00，收款方：喜茶",
                capturedAtMillis = baseTimeMillis
            ),
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "95555",
                title = "95555",
                body = "您账户4321于12月23日快捷支付人民币68.00元，付给财付通。",
                capturedAtMillis = baseTimeMillis + 4_000L
            )
        )

        WECHAT_CHAT_NOISE -> listOf(
            RawCaptureInput(
                captureSource = CaptureSource.SIMULATION,
                sourceAppOrSender = "com.tencent.mm",
                title = "张三",
                body = "今天午饭已支付¥100元，记得转我",
                capturedAtMillis = baseTimeMillis
            )
        )
    }
}
