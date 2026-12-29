package com.autoledger.app

import android.app.Application
import com.autoledger.app.backup.AppPreferences
import com.autoledger.app.backup.BackupManager
import com.autoledger.app.backup.LocalAutoBackupManager
import com.autoledger.app.backup.WebDavClient
import com.autoledger.app.backup.WebDavSyncWorker
import com.autoledger.app.data.db.AppDatabase
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.pipeline.CapturePipeline
import com.autoledger.app.notify.BillConfirmationNotifier
import com.autoledger.app.notify.OverlayConfirmManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val repository: LedgerRepository = LedgerRepository(database)
    val preferences: AppPreferences = AppPreferences(app)
    val backupManager: BackupManager = BackupManager(repository)
    val localAutoBackupManager: LocalAutoBackupManager = LocalAutoBackupManager(
        context = app,
        repository = repository,
        backupManager = backupManager,
        preferences = preferences
    )
    val webDavClient: WebDavClient = WebDavClient()
    val overlayConfirmManager: OverlayConfirmManager = OverlayConfirmManager(app, repository)
    val billNotifier: BillConfirmationNotifier = BillConfirmationNotifier(
        context = app,
        repository = repository,
        preferences = preferences,
        overlayConfirmManager = overlayConfirmManager
    )
    val capturePipeline: CapturePipeline = CapturePipeline(
        repository = repository,
        confirmationPresenter = billNotifier,
        onDataChanged = { localAutoBackupManager.scheduleDebouncedBackup() }
    )
}

class AutoLedgerApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureSeeded()
            if (container.preferences.getBuiltInRulesVersion() < com.autoledger.app.data.db.DefaultSeedData.BUILT_IN_RULES_VERSION) {
                container.repository.syncBuiltInRulesPreservingEnabledState()
                container.preferences.setBuiltInRulesVersion(
                    com.autoledger.app.data.db.DefaultSeedData.BUILT_IN_RULES_VERSION
                )
            }
            // Keep raw capture logs bounded to the last 14 days for privacy and storage hygiene.
            val fourteenDaysAgo = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000
            container.repository.pruneRawEventsOlderThan(fourteenDaysAgo)
            if (container.preferences.isLocalAutoBackupEnabled()) {
                container.localAutoBackupManager.backupNow("startup")
            }
        }
        if (container.preferences.isAutoWebDavEnabled()) {
            WebDavSyncWorker.schedule(this)
        }
    }
}
