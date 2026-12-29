package com.autoledger.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.autoledger.app.AutoLedgerApp
import com.autoledger.app.data.model.BillStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class QuickClassifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CLASSIFY) return
        val txId = intent.getStringExtra(EXTRA_TX_ID) ?: return
        val categoryId = intent.getStringExtra(EXTRA_CATEGORY_ID) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val app = context.applicationContext as? AutoLedgerApp ?: return

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.container.repository.updateTransactionCategoryAndStatus(
                    id = txId,
                    categoryId = categoryId,
                    status = BillStatus.CONFIRMED
                )
                if (notificationId != 0) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_CLASSIFY = "com.autoledger.app.action.QUICK_CLASSIFY"
        const val EXTRA_TX_ID = "extra_tx_id"
        const val EXTRA_CATEGORY_ID = "extra_category_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
