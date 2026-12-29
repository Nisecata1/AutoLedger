package com.autoledger.app.capture

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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

class LedgerAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastEventTimeMs = 0L
    private var lastSnippetHash = 0
    private var lastSnippetTimeMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in TARGET_PACKAGES) return

        val now = System.currentTimeMillis()
        if (now - lastEventTimeMs < DEBOUNCE_MS) return
        lastEventTimeMs = now

        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return

        val texts = mutableListOf<String>()
        collectVisibleTexts(root, texts, depth = 0)
        if (texts.isEmpty()) return

        val combined = texts.joinToString(" | ")
        if (!PAYMENT_MARKER_REGEX.containsMatchIn(combined)) return

        val hash = combined.hashCode()
        if (hash == lastSnippetHash && now - lastSnippetTimeMs < DUPLICATE_TEXT_TTL_MS) return
        lastSnippetHash = hash
        lastSnippetTimeMs = now

        val app = applicationContext as? AutoLedgerApp ?: return
        serviceScope.launch {
            app.container.capturePipeline.process(
                RawCaptureInput(
                    captureSource = CaptureSource.ACCESSIBILITY,
                    sourceAppOrSender = pkg,
                    title = if (pkg == "com.tencent.mm") "微信支付页面" else "支付宝支付页面",
                    body = combined.take(600),
                    capturedAtMillis = now
                ),
                persistRawEvent = true
            )
        }
    }

    override fun onInterrupt() {
        // No continuous feedback held.
    }

    override fun onDestroy() {
        _isRunning.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun collectVisibleTexts(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int
    ) {
        if (node == null || depth > MAX_DEPTH || out.size >= MAX_NODES) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty() && text !in out) {
            out.add(text)
        }
        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (out.size >= MAX_NODES) break
            collectVisibleTexts(node.getChild(i), out, depth + 1)
        }
    }

    companion object {
        private val TARGET_PACKAGES = setOf("com.tencent.mm", "com.eg.android.AlipayGphone")
        private val PAYMENT_MARKER_REGEX = Regex("(支付成功|付款成功|交易成功|转账成功)")
        private const val DEBOUNCE_MS = 500L
        private const val DUPLICATE_TEXT_TTL_MS = 10_000L
        private const val MAX_DEPTH = 16
        private const val MAX_NODES = 200

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
