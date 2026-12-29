package com.autoledger.app.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.autoledger.app.AutoLedgerApp
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.domain.parser.RawCaptureInput
import com.autoledger.app.domain.parser.RuleParserEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BankSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Group and concatenate multi-part SMS PDUs by originating sender address.
        val grouped = linkedMapOf<String, Pair<StringBuilder, Long>>()
        for (sms in messages) {
            val sender = sms.originatingAddress?.trim().orEmpty()
            val bodyPart = sms.messageBody.orEmpty()
            val ts = if (sms.timestampMillis > 0L) sms.timestampMillis else System.currentTimeMillis()
            val entry = grouped.getOrPut(sender) { StringBuilder() to ts }
            entry.first.append(bodyPart)
        }

        val app = context.applicationContext as? AutoLedgerApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val rules = app.container.repository.getEnabledRulesOnce()
                val smsMatchers = DEFAULT_SENDERS + rules
                    .filter { it.captureSource == CaptureSource.SMS }
                    .map { it.sourceMatcher }

                for ((sender, pair) in grouped) {
                    val isWhitelisted = smsMatchers.any { matcher ->
                        RuleParserEngine.sourceMatches(CaptureSource.SMS, matcher, sender)
                    }
                    if (!isWhitelisted) continue

                    val body = pair.first.toString().trim()
                    if (body.isEmpty()) continue

                    app.container.capturePipeline.process(
                        RawCaptureInput(
                            captureSource = CaptureSource.SMS,
                            sourceAppOrSender = sender,
                            title = sender,
                            body = body,
                            capturedAtMillis = pair.second
                        ),
                        persistRawEvent = true
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val DEFAULT_SENDERS = listOf("95588", "95555")
    }
}
