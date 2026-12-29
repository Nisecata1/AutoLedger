package com.autoledger.app.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.autoledger.app.AutoLedgerApp
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.domain.parser.RawCaptureInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LedgerNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        // Skip Android group summary container notifications such as "3 new messages".
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val body = buildString {
            append(if (bigText.isNotEmpty()) bigText else normalText)
            if (subText.isNotEmpty() && !this.contains(subText)) {
                if (isNotEmpty()) append(" | ")
                append(subText)
            }
        }.trim()

        if (title.isEmpty() && body.isEmpty()) return

        val app = applicationContext as? AutoLedgerApp ?: return
        val postedAt = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()

        serviceScope.launch {
            val rules = app.container.repository.getEnabledRulesOnce()
            val monitoredPackages = DEFAULT_PACKAGES + rules
                .filter { it.captureSource == CaptureSource.NOTIFICATION }
                .map { it.sourceMatcher.lowercase() }
            if (pkg.lowercase() !in monitoredPackages) return@launch

            app.container.capturePipeline.process(
                RawCaptureInput(
                    captureSource = CaptureSource.NOTIFICATION,
                    sourceAppOrSender = pkg,
                    title = title,
                    body = body,
                    capturedAtMillis = postedAt
                ),
                persistRawEvent = true
            )
        }
    }

    override fun onDestroy() {
        _isConnected.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private val DEFAULT_PACKAGES = setOf(
            "com.tencent.mm",
            "com.eg.android.alipaygphone",
            "com.icbc",
            "cmb.pb"
        )

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
