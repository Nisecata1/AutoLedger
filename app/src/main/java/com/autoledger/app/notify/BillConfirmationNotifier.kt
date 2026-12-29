package com.autoledger.app.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.autoledger.app.MainActivity
import com.autoledger.app.R
import com.autoledger.app.backup.AppPreferences
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.parser.MoneyParser
import com.autoledger.app.domain.pipeline.ConfirmationPresenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BillConfirmationNotifier(
    private val context: Context,
    private val repository: LedgerRepository,
    private val preferences: AppPreferences,
    private val overlayConfirmManager: OverlayConfirmManager
) : ConfirmationPresenter {

    init {
        ensureNotificationChannel()
    }

    private fun ensureNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_bills_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_bills_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    override suspend fun onBillCaptured(transaction: TransactionEntity, accountName: String) {
        val quickCategories = repository.getQuickActionExpenseCategoriesOnce()
        if (preferences.isOverlayEnabled()) {
            withContext(Dispatchers.Main) {
                overlayConfirmManager.tryShow(transaction, accountName, quickCategories)
            }
        }
        postNotification(transaction, accountName, quickCategories.map { it.id to it.name })
    }

    private fun postNotification(
        transaction: TransactionEntity,
        accountName: String,
        quickCategories: List<Pair<String, String>>
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val amountText = MoneyParser.formatMinorUnits(transaction.amountMinor, transaction.currency)
        val title = "${transaction.type.displayName} $amountText"
        val merchantPart = if (transaction.merchant.isNotBlank()) "${transaction.merchant} | " else ""
        val content = "$merchantPart$accountName"
        val notificationId = (transaction.id.hashCode() and 0x00FFFFFF).coerceAtLeast(1)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TRANSACTION_ID, transaction.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)

        if (transaction.type == TransactionType.EXPENSE) {
            quickCategories.take(3).forEachIndexed { index, (catId, catName) ->
                val actionIntent = Intent(context, QuickClassifyReceiver::class.java).apply {
                    action = QuickClassifyReceiver.ACTION_CLASSIFY
                    putExtra(QuickClassifyReceiver.EXTRA_TX_ID, transaction.id)
                    putExtra(QuickClassifyReceiver.EXTRA_CATEGORY_ID, catId)
                    putExtra(QuickClassifyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                }
                val actionPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationId * 10 + index + 1,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, catName, actionPendingIntent)
            }
        } else {
            val confirmIntent = Intent(context, QuickClassifyReceiver::class.java).apply {
                action = QuickClassifyReceiver.ACTION_CLASSIFY
                putExtra(QuickClassifyReceiver.EXTRA_TX_ID, transaction.id)
                putExtra(QuickClassifyReceiver.EXTRA_CATEGORY_ID, transaction.categoryId)
                putExtra(QuickClassifyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val confirmPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 1,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "确认入账", confirmPendingIntent)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore cleanly.
        }
    }

    fun cancelNotification(transactionId: String) {
        val notificationId = (transactionId.hashCode() and 0x00FFFFFF).coerceAtLeast(1)
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    companion object {
        const val CHANNEL_ID = "auto_ledger_bills"
        const val EXTRA_OPEN_TRANSACTION_ID = "extra_open_transaction_id"
    }
}
