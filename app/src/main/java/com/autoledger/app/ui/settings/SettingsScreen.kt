package com.autoledger.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.autoledger.app.backup.AppPreferences
import com.autoledger.app.backup.BackupManager
import com.autoledger.app.backup.LocalAutoBackupManager
import com.autoledger.app.backup.WebDavClient
import com.autoledger.app.backup.WebDavConfig
import com.autoledger.app.backup.WebDavSyncWorker
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.ParsingRuleEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.data.repository.LedgerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

@Composable
fun SettingsScreen(
    repository: LedgerRepository,
    preferences: AppPreferences,
    backupManager: BackupManager,
    localAutoBackupManager: LocalAutoBackupManager,
    webDavClient: WebDavClient,
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    rules: List<ParsingRuleEntity>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var statusBanner by remember { mutableStateOf<String?>(null) }
    var overlayEnabled by remember { mutableStateOf(preferences.isOverlayEnabled()) }
    var autoWebDav by remember { mutableStateOf(preferences.isAutoWebDavEnabled()) }
    var localAutoBackup by remember { mutableStateOf(preferences.isLocalAutoBackupEnabled()) }
    var lastLocalBackupStatus by remember { mutableStateOf(preferences.getLastLocalBackupStatus()) }
    var lastBackupStatus by remember { mutableStateOf(preferences.getLastBackupStatus()) }

    val initialDav = remember { preferences.getWebDavConfig() }
    var davUrl by remember { mutableStateOf(initialDav.serverUrl) }
    var davFolder by remember { mutableStateOf(initialDav.remoteFolder) }
    var davFile by remember { mutableStateOf(initialDav.remoteFileName) }
    var davUser by remember { mutableStateOf(initialDav.username) }
    var davPass by remember { mutableStateOf(initialDav.password) }

    var rulesExpanded by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showCreateAccountDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<ParsingRuleEntity?>(null) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var pendingDolphinUri by remember { mutableStateOf<Uri?>(null) }
    var categoryDirectionFilter by remember { mutableStateOf(TransactionType.EXPENSE) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var pendingDeleteCategory by remember { mutableStateOf<Pair<CategoryEntity, Int>?>(null) }
    var showAddRuleDialog by remember { mutableStateOf(false) }

    val txCountByCategory = remember(transactions) {
        transactions.groupingBy { it.categoryId }.eachCount()
    }
    val orphanTxCount = remember(transactions, categories) {
        val categoryIds = categories.map { it.id }.toSet()
        transactions.count { it.categoryId !in categoryIds }
    }
    val top3NotificationIds = remember(categories) {
        categories.filter { it.direction == TransactionType.EXPENSE && it.isQuickAction }
            .sortedWith(compareBy<CategoryEntity>({ it.sortOrder }, { it.name }))
            .take(3)
            .map { it.id }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val csv = backupManager.exportCsv()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开目标文件")
                }
            }
            statusBanner = if (result.isSuccess) "CSV 账单导出成功" else "CSV 导出失败：${result.exceptionOrNull()?.message}"
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val json = backupManager.exportJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开目标文件")
                }
            }
            statusBanner = if (result.isSuccess) "JSON 全量备份导出成功" else "JSON 导出失败：${result.exceptionOrNull()?.message}"
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("无法读取备份文件")
                }
            }
            result.fold(
                onSuccess = { raw -> pendingRestoreJson = raw },
                onFailure = { statusBanner = "读取备份失败：${it.message}" }
            )
        }
    }

    val importDolphinLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingDolphinUri = uri
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            statusBanner?.let { msg ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = msg,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Interaction settings
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("确认交互设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用悬浮确认窗口", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "开启后除了高优先级通知按钮，还会弹出悬浮卡片（需授予悬浮窗权限）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = overlayEnabled,
                            onCheckedChange = { checked ->
                                overlayEnabled = checked
                                preferences.setOverlayEnabled(checked)
                                if (checked && !Settings.canDrawOverlays(context)) {
                                    statusBanner = "请先前往「探针」页面授予悬浮窗权限"
                                }
                            }
                        )
                    }
                }
            }
        }

        // Accounts management (full CRUD; card last-4 shown only for bank cards)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("账户管理（${accounts.size} 个）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { showCreateAccountDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "新增账户")
                        }
                    }
                    Text(
                        "点击任意账户可编辑名称、类型、机构或停用；仅储蓄卡与信用卡需填写卡号后四位用于银行短信分流。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    accounts.forEach { acc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingAccount = acc }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val title = if (acc.isActive) acc.name else "${acc.name}（已停用）"
                                Text(title, style = MaterialTheme.typography.bodyMedium)
                                val detail = if (acc.accountType == AccountType.WALLET) {
                                    "${acc.accountType.displayName} · ${acc.institution.displayName}"
                                } else {
                                    val last4Text = if (acc.cardLast4.isNotBlank()) "尾号 ${acc.cardLast4}" else "未设置尾号"
                                    "${acc.accountType.displayName} · $last4Text"
                                }
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { editingAccount = acc }) { Text("编辑") }
                        }
                    }
                }
            }
        }

        // Categories
        item {
            val filteredCategories = categories
                .filter { it.direction == categoryDirectionFilter }
                .sortedWith(compareBy<CategoryEntity>({ it.sortOrder }, { it.name }))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "分类管理（${filteredCategories.size} 个）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = { showAddCategoryDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "新增分类")
                        }
                    }
                    Text(
                        "开启「快捷」的分类会直接显示在账单页顶部快捷筛选栏与待确认一键分类中；其中排序前 3 的快捷支出分类同步到通知栏按钮。点击分类可改名或调整排序。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TransactionType.entries.forEach { dir ->
                            FilterChip(
                                selected = categoryDirectionFilter == dir,
                                onClick = { categoryDirectionFilter = dir },
                                label = { Text(dir.displayName) }
                            )
                        }
                    }
                    if (orphanTxCount > 0) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "检测到 $orphanTxCount 笔孤儿账单（所属分类已删）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    scope.launch {
                                        val repaired = repository.repairOrphanedTransactions()
                                        localAutoBackupManager.scheduleDebouncedBackup()
                                        statusBanner = "已将 $repaired 笔孤儿账单归入对应方向的系统兜底分类"
                                    }
                                }) {
                                    Text("一键归入兜底分类")
                                }
                            }
                        }
                    }
                    if (filteredCategories.isEmpty()) {
                        Text(
                            text = "当前方向下暂无分类，点击右上角「+」添加。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        filteredCategories.forEach { cat ->
                            val txCount = txCountByCategory[cat.id] ?: 0
                            val notifRank = top3NotificationIds.indexOf(cat.id).takeIf { it >= 0 }?.plus(1)
                            val isProtected = DefaultSeedData.isProtectedFallbackCategory(cat.id)
                            val badgeParts = buildList {
                                add("$txCount 笔账单")
                                if (notifRank != null) {
                                    add("通知快捷 #$notifRank")
                                } else if (cat.isQuickAction) {
                                    add("账单快捷")
                                }
                                if (isProtected) {
                                    add("系统兜底")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingCategory = cat }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = badgeParts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("快捷", style = MaterialTheme.typography.labelSmall)
                                    Switch(
                                        checked = cat.isQuickAction,
                                        onCheckedChange = { checked ->
                                            scope.launch {
                                                repository.upsertCategory(cat.copy(isQuickAction = checked))
                                                localAutoBackupManager.scheduleDebouncedBackup()
                                                statusBanner = if (checked) {
                                                    "已将「${cat.name}」设为快捷分类，已同步到账单页顶部筛选栏"
                                                } else {
                                                    "已取消「${cat.name}」的快捷显示"
                                                }
                                            }
                                        }
                                    )
                                    if (!isProtected) {
                                        IconButton(onClick = {
                                            scope.launch {
                                                val linkedCount = repository.countTransactionsByCategory(cat.id)
                                                pendingDeleteCategory = cat to linkedCount
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "删除分类")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Rules
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("解析规则（${rules.size} 条）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row {
                            TextButton(onClick = {
                                scope.launch {
                                    repository.resetBuiltInRules()
                                    statusBanner = "已重置内置解析规则"
                                }
                            }) { Text("重置内置") }
                            IconButton(onClick = { showAddRuleDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = "新增规则")
                            }
                        }
                    }
                    val displayedRules = if (rulesExpanded) rules else rules.take(6)
                    displayedRules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingRule = rule }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "[${rule.captureSource.displayName}] ${rule.sourceMatcher} · 优先级 ${rule.priority}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { checked ->
                                        scope.launch { repository.upsertRule(rule.copy(enabled = checked)) }
                                    }
                                )
                                if (!rule.isBuiltIn) {
                                    IconButton(onClick = {
                                        scope.launch { repository.deleteRule(rule.id) }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "删除规则")
                                    }
                                }
                            }
                        }
                    }
                    if (rules.size > 6) {
                        TextButton(
                            onClick = { rulesExpanded = !rulesExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (rulesExpanded) "收起规则列表" else "展开全部 ${rules.size} 条规则")
                        }
                    }
                }
            }
        }

        // Local export & WebDAV
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("本地导出、容灾备份与恢复", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("本地自动容灾备份", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "写入 Download/AutoLedgerBackups/，重装或卸载 App 后仍保留",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = localAutoBackup,
                            onCheckedChange = { checked ->
                                localAutoBackup = checked
                                preferences.setLocalAutoBackupEnabled(checked)
                            }
                        )
                    }
                    Text(
                        "最近状态：$lastLocalBackupStatus",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val res = localAutoBackupManager.backupNow("manual")
                                val msg = res.fold({ it }, { "本地备份失败：${it.message}" })
                                lastLocalBackupStatus = msg
                                statusBanner = msg
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("立即备份到下载目录") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { exportCsvLauncher.launch("autoledger-${LocalDate.now()}.csv") },
                            modifier = Modifier.weight(1f)
                        ) { Text("导出 CSV") }
                        OutlinedButton(
                            onClick = { exportJsonLauncher.launch("autoledger-backup-${LocalDate.now()}.json") },
                            modifier = Modifier.weight(1f)
                        ) { Text("导出 JSON") }
                    }
                    OutlinedButton(
                        onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("从 JSON 备份合并恢复") }
                    Button(
                        onClick = {
                            importDolphinLauncher.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "*/*"
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("导入海豚账务 Excel (.xlsx)") }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("WebDAV 备份同步（密码经 AndroidKeyStore 加密）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("最近状态：$lastBackupStatus", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = davUrl,
                        onValueChange = { davUrl = it },
                        label = { Text("服务器地址（如 https://dav.jianguoyun.com/dav/）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = davFolder,
                            onValueChange = { davFolder = it },
                            label = { Text("远端目录") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = davFile,
                            onValueChange = { davFile = it },
                            label = { Text("备份文件名") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = davUser,
                        onValueChange = { davUser = it },
                        label = { Text("用户名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = davPass,
                        onValueChange = { davPass = it },
                        label = { Text("应用专用密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("每日自动上传备份", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = autoWebDav,
                            onCheckedChange = { checked ->
                                autoWebDav = checked
                                preferences.setAutoWebDavEnabled(checked)
                                if (checked) WebDavSyncWorker.schedule(context) else WebDavSyncWorker.cancel(context)
                            }
                        )
                    }
                    fun currentConfig() = WebDavConfig(davUrl, davFolder, davFile, davUser, davPass)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cfg = currentConfig()
                                preferences.saveWebDavConfig(cfg)
                                scope.launch {
                                    val res = webDavClient.testConnection(cfg)
                                    statusBanner = res.fold({ it }, { "测试失败：${it.message}" })
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("保存并测试") }
                        Button(
                            onClick = {
                                val cfg = currentConfig()
                                preferences.saveWebDavConfig(cfg)
                                scope.launch {
                                    val payload = backupManager.exportJson()
                                    val res = webDavClient.uploadBackup(cfg, payload)
                                    val msg = res.fold({ it }, { "上传失败：${it.message}" })
                                    statusBanner = msg
                                    lastBackupStatus = msg
                                    preferences.setLastBackupStatus(msg)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("立即上传") }
                    }
                    OutlinedButton(
                        onClick = {
                            val cfg = currentConfig()
                            preferences.saveWebDavConfig(cfg)
                            scope.launch {
                                val downloaded = webDavClient.downloadBackup(cfg)
                                statusBanner = downloaded.fold(
                                    onSuccess = { raw ->
                                        pendingRestoreJson = raw
                                        "已下载 WebDAV 备份，请选择恢复模式"
                                    },
                                    onFailure = { "下载恢复失败：${it.message}" }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("从 WebDAV 下载并合并恢复") }
                }
            }
        }

        // Moto X40 non-root setup guide
        item {
            val adbCmd = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Moto X40 免 Root 配置说明", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "1. 如果通过 APK 文件管理器直接安装被系统拦截“受限设置”，请进入系统设置 -> 应用信息 -> AutoLedger -> 右上角菜单 -> 允许受限设置。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "2. 在系统电池设置中将 AutoLedger 设为“不受限制”，并在多任务界面锁定应用。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "3. 建议先在电脑使用 ADB 安装并执行可选授权命令（便于后续扩展自恢复无障碍权限）：",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = adbCmd,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("adb", adbCmd))
                            statusBanner = "已复制 ADB 命令"
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "复制命令")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showCreateAccountDialog) {
        AccountEditorDialog(
            initial = null,
            repository = repository,
            onDismiss = { showCreateAccountDialog = false },
            onSaved = { saved ->
                scope.launch {
                    repository.upsertAccount(saved)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    showCreateAccountDialog = false
                    statusBanner = "已新增账户「${saved.name}」"
                }
            },
            onDeleted = null
        )
    }

    editingAccount?.let { account ->
        AccountEditorDialog(
            initial = account,
            repository = repository,
            onDismiss = { editingAccount = null },
            onSaved = { updated ->
                scope.launch {
                    repository.upsertAccount(updated)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    editingAccount = null
                    statusBanner = "已更新账户「${updated.name}」"
                }
            },
            onDeleted = { deletedId, deletedName ->
                scope.launch {
                    repository.deleteAccount(deletedId)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    editingAccount = null
                    statusBanner = "已删除账户「$deletedName」"
                }
            }
        )
    }

    if (showAddCategoryDialog) {
        CategoryEditorDialog(
            initial = null,
            defaultDirection = categoryDirectionFilter,
            onDismiss = { showAddCategoryDialog = false },
            onSaved = { created ->
                scope.launch {
                    repository.upsertCategory(created)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    showAddCategoryDialog = false
                    statusBanner = "已新增分类「${created.name}」"
                }
            }
        )
    }

    editingCategory?.let { cat ->
        CategoryEditorDialog(
            initial = cat,
            defaultDirection = cat.direction,
            onDismiss = { editingCategory = null },
            onSaved = { updated ->
                scope.launch {
                    repository.upsertCategory(updated)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    editingCategory = null
                    statusBanner = "已更新分类「${updated.name}」"
                }
            }
        )
    }

    pendingDeleteCategory?.let { (cat, linkedCount) ->
        val sameDirection = categories.filter { it.direction == cat.direction }
        CategoryDeleteConfirmDialog(
            category = cat,
            linkedTxCount = linkedCount,
            sameDirectionCandidates = sameDirection,
            onDismiss = { pendingDeleteCategory = null },
            onConfirm = { targetId ->
                val targetName = sameDirection.firstOrNull { it.id == targetId }?.name
                    ?: DefaultSeedData.categories.firstOrNull { it.id == targetId }?.name
                    ?: "系统兜底分类"
                scope.launch {
                    val migrated = repository.deleteCategorySafely(cat.id, targetId)
                    localAutoBackupManager.scheduleDebouncedBackup()
                    pendingDeleteCategory = null
                    statusBanner = if (migrated > 0) {
                        "已将 $migrated 笔账单迁移至「$targetName」并删除分类「${cat.name}」"
                    } else {
                        "已删除分类「${cat.name}」"
                    }
                }
            }
        )
    }

    editingRule?.let { rule ->
        var name by remember(rule.id) { mutableStateOf(rule.name) }
        var sourceMatcher by remember(rule.id) { mutableStateOf(rule.sourceMatcher) }
        var titleRegex by remember(rule.id) { mutableStateOf(rule.titleRegex) }
        var bodyRegex by remember(rule.id) { mutableStateOf(rule.bodyRegex) }
        var amountGroup by remember(rule.id) { mutableStateOf(rule.amountGroup.toString()) }
        var currencyGroup by remember(rule.id) { mutableStateOf(rule.currencyGroup.toString()) }
        var merchantGroup by remember(rule.id) { mutableStateOf(rule.merchantGroup.toString()) }
        var cardLast4Group by remember(rule.id) { mutableStateOf(rule.cardLast4Group.toString()) }
        var priority by remember(rule.id) { mutableStateOf(rule.priority.toString()) }
        AlertDialog(
            onDismissRequest = { editingRule = null },
            title = { Text("编辑规则：${rule.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称") }, singleLine = true)
                    OutlinedTextField(value = sourceMatcher, onValueChange = { sourceMatcher = it }, label = { Text("包名或短信号码") }, singleLine = true)
                    OutlinedTextField(value = titleRegex, onValueChange = { titleRegex = it }, label = { Text("标题正则（可留空）") }, singleLine = true)
                    OutlinedTextField(value = bodyRegex, onValueChange = { bodyRegex = it }, label = { Text("正文正则") }, maxLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = amountGroup, onValueChange = { amountGroup = it.filter(Char::isDigit) }, label = { Text("金额组") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = currencyGroup, onValueChange = { currencyGroup = it.filter(Char::isDigit) }, label = { Text("币种组") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = merchantGroup, onValueChange = { merchantGroup = it.filter(Char::isDigit) }, label = { Text("商户组") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = cardLast4Group, onValueChange = { cardLast4Group = it.filter(Char::isDigit) }, label = { Text("尾号组") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = priority, onValueChange = { priority = it.filter(Char::isDigit) }, label = { Text("优先级") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        repository.upsertRule(
                            rule.copy(
                                name = name.trim().ifBlank { rule.name },
                                sourceMatcher = sourceMatcher.trim().ifBlank { rule.sourceMatcher },
                                titleRegex = titleRegex.trim(),
                                bodyRegex = bodyRegex.trim().ifBlank { rule.bodyRegex },
                                amountGroup = amountGroup.toIntOrNull() ?: rule.amountGroup,
                                currencyGroup = currencyGroup.toIntOrNull() ?: rule.currencyGroup,
                                merchantGroup = merchantGroup.toIntOrNull() ?: rule.merchantGroup,
                                cardLast4Group = cardLast4Group.toIntOrNull() ?: rule.cardLast4Group,
                                priority = priority.toIntOrNull() ?: rule.priority,
                                isBuiltIn = false
                            )
                        )
                        localAutoBackupManager.scheduleDebouncedBackup()
                        editingRule = null
                        statusBanner = "已保存规则修改（后续内置规则升级不会覆盖此规则）"
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingRule = null }) { Text("取消") }
            }
        )
    }

    pendingDolphinUri?.let { uri ->
        fun executeDolphinImport(replaceOld: Boolean) {
            pendingDolphinUri = null
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            backupManager.importDolphinXlsx(
                                inputStream = input,
                                replacePreviousDolphinHistory = replaceOld
                            )
                        } ?: error("无法打开所选 Excel 文件")
                    }
                }
                statusBanner = result.fold(
                    onSuccess = { s ->
                        localAutoBackupManager.scheduleDebouncedBackup()
                        val modeLabel = if (replaceOld) "替换旧海豚历史" else "增量合并"
                        "海豚账务导入成功（$modeLabel）：${s.transactionsCount} 笔账单、${s.newCategoriesCount} 个分类（跳过 ${s.skippedRows} 行）"
                    },
                    onFailure = { "海豚账务导入失败：${it.message}" }
                )
            }
        }
        AlertDialog(
            onDismissRequest = { pendingDolphinUri = null },
            title = { Text("选择海豚账务导入模式") },
            text = { Text("「替换旧海豚历史」仅替换此前导入到“海豚账务历史导入”账户下的旧账单并清理失效旧分类，不会影响微信、支付宝和银行卡的真实账单。") },
            confirmButton = {
                Button(onClick = { executeDolphinImport(replaceOld = true) }) {
                    Text("替换旧海豚历史（推荐）")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { executeDolphinImport(replaceOld = false) }) {
                        Text("仅增量合并")
                    }
                    TextButton(onClick = { pendingDolphinUri = null }) {
                        Text("取消")
                    }
                }
            }
        )
    }

    pendingRestoreJson?.let { raw ->
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text("选择备份恢复模式") },
            text = { Text("「合并恢复」会保留现有账单并按 ID 合并；「覆盖恢复」会先清空当前账单、账户、分类和规则再导入。") },
            confirmButton = {
                Button(onClick = {
                    pendingRestoreJson = null
                    scope.launch {
                        val res = runCatching { backupManager.restoreJson(raw, replaceExisting = false) }
                        statusBanner = res.fold(
                            onSuccess = { "合并恢复成功：${it.transactionsCount} 笔账单、${it.rulesCount} 条规则" },
                            onFailure = { "恢复失败：${it.message}" }
                        )
                    }
                }) { Text("合并恢复") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        pendingRestoreJson = null
                        scope.launch {
                            val res = runCatching { backupManager.restoreJson(raw, replaceExisting = true) }
                            statusBanner = res.fold(
                                onSuccess = { "覆盖恢复成功：${it.transactionsCount} 笔账单、${it.rulesCount} 条规则" },
                                onFailure = { "恢复失败：${it.message}" }
                            )
                        }
                    }) { Text("覆盖恢复") }
                    TextButton(onClick = { pendingRestoreJson = null }) { Text("取消") }
                }
            }
        )
    }

    if (showAddRuleDialog) {
        var name by remember { mutableStateOf("") }
        var captureSource by remember { mutableStateOf(CaptureSource.SMS) }
        var sourceMatcher by remember { mutableStateOf("95588") }
        var bodyRegex by remember { mutableStateOf("([0-9]+\\.[0-9]{2})") }
        var amountGroup by remember { mutableStateOf("1") }
        var txType by remember { mutableStateOf(TransactionType.EXPENSE) }
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text("新增自定义解析规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称") }, singleLine = true)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(CaptureSource.SMS, CaptureSource.NOTIFICATION, CaptureSource.ACCESSIBILITY).forEach { src ->
                            FilterChip(
                                selected = captureSource == src,
                                onClick = { captureSource = src },
                                label = { Text(src.displayName) }
                            )
                        }
                    }
                    OutlinedTextField(value = sourceMatcher, onValueChange = { sourceMatcher = it }, label = { Text("包名或短信号码") }, singleLine = true)
                    OutlinedTextField(value = bodyRegex, onValueChange = { bodyRegex = it }, label = { Text("正文正则表达式") })
                    OutlinedTextField(value = amountGroup, onValueChange = { amountGroup = it.filter { c -> c.isDigit() } }, label = { Text("金额捕获组序号") }, singleLine = true)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TransactionType.entries.forEach { t ->
                            FilterChip(selected = txType == t, onClick = { txType = t }, label = { Text(t.displayName) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val grp = amountGroup.toIntOrNull() ?: 1
                    if (name.isNotBlank() && sourceMatcher.isNotBlank() && bodyRegex.isNotBlank()) {
                        scope.launch {
                            repository.upsertRule(
                                ParsingRuleEntity(
                                    id = "rule_custom_${UUID.randomUUID().toString().take(8)}",
                                    name = name.trim(),
                                    enabled = true,
                                    priority = 5,
                                    captureSource = captureSource,
                                    sourceMatcher = sourceMatcher.trim(),
                                    bodyRegex = bodyRegex,
                                    amountGroup = grp,
                                    transactionType = txType,
                                    defaultAccountId = accounts.firstOrNull()?.id ?: DefaultSeedData.ACCT_WECHAT,
                                    defaultInstitution = when {
                                        sourceMatcher.contains("95588") || sourceMatcher.contains("icbc") -> Institution.ICBC
                                        sourceMatcher.contains("95555") || sourceMatcher.contains("cmb") -> Institution.CMB
                                        sourceMatcher.contains("Alipay", true) -> Institution.ALIPAY
                                        sourceMatcher.contains("tencent.mm") -> Institution.WECHAT
                                        else -> Institution.OTHER
                                    },
                                    defaultCategoryId = when (txType) {
                                        TransactionType.INCOME -> DefaultSeedData.CAT_INC_OTHER
                                        TransactionType.REFUND -> DefaultSeedData.CAT_INC_REFUND
                                        TransactionType.TRANSFER -> DefaultSeedData.CAT_TRF_INTERNAL
                                        TransactionType.EXPENSE -> DefaultSeedData.CAT_EXP_UNCATEGORIZED
                                    },
                                    isBuiltIn = false
                                )
                            )
                            showAddRuleDialog = false
                            statusBanner = "已保存自定义规则"
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text("取消") }
            }
        )
    }
}
