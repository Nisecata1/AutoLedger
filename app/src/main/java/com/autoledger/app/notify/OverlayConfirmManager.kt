package com.autoledger.app.notify

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.parser.MoneyParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OverlayConfirmManager(
    private val context: Context,
    private val repository: LedgerRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeView: View? = null

    fun tryShow(
        transaction: TransactionEntity,
        accountName: String,
        quickCategories: List<CategoryEntity>
    ) {
        if (!Settings.canDrawOverlays(context)) return
        dismissCurrent()

        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#CCFBF1"))
            }
        }

        val amountStr = MoneyParser.formatMinorUnits(transaction.amountMinor, transaction.currency)
        val header = TextView(context).apply {
            text = "待确认${transaction.type.displayName}  $amountStr"
            setTextColor(Color.parseColor("#0F766E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, 0, 0, dp(4))
        }
        val subtitle = TextView(context).apply {
            val merchant = transaction.merchant.ifBlank { "未识别商户" }
            text = "$merchant  ·  $accountName"
            setTextColor(Color.parseColor("#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, dp(10))
        }
        card.addView(header)
        card.addView(subtitle)

        val buttonScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val buttonRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        quickCategories.forEach { cat ->
            val btn = Button(context).apply {
                text = cat.name
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setOnClickListener {
                    scope.launch {
                        repository.updateTransactionCategoryAndStatus(
                            id = transaction.id,
                            categoryId = cat.id,
                            status = BillStatus.CONFIRMED
                        )
                    }
                    dismissCurrent()
                }
            }
            buttonRow.addView(
                btn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(6)
                }
            )
        }
        buttonScroll.addView(buttonRow)
        card.addView(
            buttonScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val dismissBtn = Button(context).apply {
            text = "稍后处理"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener { dismissCurrent() }
        }
        val ignoreBtn = Button(context).apply {
            text = "忽略"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener {
                scope.launch {
                    repository.updateTransactionCategoryAndStatus(
                        id = transaction.id,
                        categoryId = transaction.categoryId,
                        status = BillStatus.IGNORED
                    )
                }
                dismissCurrent()
            }
        }
        footer.addView(ignoreBtn)
        footer.addView(dismissBtn)
        card.addView(footer)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
            horizontalMargin = 0.04f
        }

        try {
            windowManager.addView(card, params)
            activeView = card
        } catch (_: Exception) {
            activeView = null
        }
    }

    fun dismissCurrent() {
        val view = activeView ?: return
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
            // Already removed.
        }
        activeView = null
    }
}
