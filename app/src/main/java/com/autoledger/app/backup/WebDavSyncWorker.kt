package com.autoledger.app.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.autoledger.app.AutoLedgerApp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class WebDavSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AutoLedgerApp ?: return Result.failure()
        val config = app.container.preferences.getWebDavConfig()
        if (!config.isConfigured) {
            return Result.success()
        }
        val payload = app.container.backupManager.exportJson()
        val uploadResult = app.container.webDavClient.uploadBackup(config, payload)
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
        return if (uploadResult.isSuccess) {
            app.container.preferences.setLastBackupStatus("自动备份成功（$ts）")
            Result.success()
        } else {
            val msg = uploadResult.exceptionOrNull()?.message ?: "未知错误"
            app.container.preferences.setLastBackupStatus("自动备份失败（$ts）：$msg")
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "auto_ledger_webdav_backup"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<WebDavSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
