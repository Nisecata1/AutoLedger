package com.autoledger.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.autoledger.app.notify.BillConfirmationNotifier
import com.autoledger.app.ui.bills.BillsScreen
import com.autoledger.app.ui.probe.ProbeScreen
import com.autoledger.app.ui.settings.SettingsScreen
import com.autoledger.app.ui.stats.StatsScreen
import com.autoledger.app.ui.theme.AutoLedgerTheme
import kotlinx.coroutines.flow.MutableStateFlow

private enum class AppTab(val label: String, val icon: ImageVector) {
    BILLS("账单", Icons.AutoMirrored.Filled.ReceiptLong),
    STATS("统计", Icons.Default.BarChart),
    PROBE("探针", Icons.Default.BugReport),
    SETTINGS("设置", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    private val deepLinkTxId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractDeepLink(intent)

        val container = (application as AutoLedgerApp).container

        setContent {
            AutoLedgerTheme {
                var selectedTab by remember { mutableStateOf(AppTab.BILLS) }
                val transactions by container.repository.transactions.collectAsState(initial = emptyList())
                val accounts by container.repository.accounts.collectAsState(initial = emptyList())
                val categories by container.repository.categories.collectAsState(initial = emptyList())
                val rules by container.repository.parsingRules.collectAsState(initial = emptyList())
                val rawEvents by container.repository.rawEvents.collectAsState(initial = emptyList())
                val pendingCount by container.repository.pendingCount.collectAsState(initial = 0)
                val targetTxId by deepLinkTxId.collectAsState()

                LaunchedEffect(targetTxId) {
                    if (!targetTxId.isNullOrBlank()) {
                        selectedTab = AppTab.BILLS
                    }
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            AppTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        if (tab == AppTab.BILLS && pendingCount > 0) {
                                            BadgedBox(badge = { Badge { Text(pendingCount.toString()) } }) {
                                                Icon(tab.icon, contentDescription = tab.label)
                                            }
                                        } else {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            AppTab.BILLS -> BillsScreen(
                                repository = container.repository,
                                transactions = transactions,
                                accounts = accounts,
                                categories = categories,
                                deepLinkTransactionId = targetTxId,
                                onDeepLinkConsumed = { deepLinkTxId.value = null },
                                onDataMutated = { container.localAutoBackupManager.scheduleDebouncedBackup() }
                            )

                            AppTab.STATS -> StatsScreen(
                                transactions = transactions,
                                accounts = accounts,
                                categories = categories
                            )

                            AppTab.PROBE -> ProbeScreen(
                                repository = container.repository,
                                capturePipeline = container.capturePipeline,
                                rawEvents = rawEvents
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                repository = container.repository,
                                preferences = container.preferences,
                                backupManager = container.backupManager,
                                localAutoBackupManager = container.localAutoBackupManager,
                                webDavClient = container.webDavClient,
                                transactions = transactions,
                                accounts = accounts,
                                categories = categories,
                                rules = rules
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLink(intent)
    }

    private fun extractDeepLink(intent: Intent?) {
        val txId = intent?.getStringExtra(BillConfirmationNotifier.EXTRA_OPEN_TRANSACTION_ID)
        if (!txId.isNullOrBlank()) {
            deepLinkTxId.value = txId
        }
    }
}
