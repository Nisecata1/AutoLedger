package com.autoledger.app.ui.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.parser.MoneyParser
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val ORPHAN_CATEGORY_LABEL = "未分类（原分类已删）"
private val HOUR_MIN_FORMAT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

private sealed interface BillFilter {
    data object All : BillFilter
    data object Pending : BillFilter
    data object Orphan : BillFilter
    data class Direction(val type: TransactionType) : BillFilter
    data class Category(val id: String, val name: String) : BillFilter
}

@Composable
fun BillsScreen(
    repository: LedgerRepository,
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    deepLinkTransactionId: String?,
    onDeepLinkConsumed: () -> Unit,
    onDataMutated: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }

    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val categoryIds = remember(categories) { categoryMap.keys }

    val quickFilterCategories = remember(categories) {
        BillsDisplayHelper.quickFilterCategories(categories)
    }
    val quickExpenseCategories = remember(categories) {
        BillsDisplayHelper.quickExpenseClassifyCategories(categories)
    }
    val expenseCategories = remember(categories) {
        categories.filter { it.direction == TransactionType.EXPENSE }
    }

    var selectedMonth by remember { mutableStateOf(YearMonth.now(zone)) }
    var viewAllMonths by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<BillFilter>(BillFilter.All) }
    var showCategoryPickerDialog by remember { mutableStateOf(false) }
    var showOrphanRepairDialog by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(deepLinkTransactionId, transactions) {
        if (!deepLinkTransactionId.isNullOrBlank()) {
            val found = transactions.firstOrNull { it.id == deepLinkTransactionId }
            if (found != null) {
                editingTx = found
                onDeepLinkConsumed()
            }
        }
    }

    val orphanTransactions = remember(transactions, categoryIds) {
        BillsDisplayHelper.findOrphanTransactions(transactions, categoryIds)
    }
    val pendingCount = remember(transactions) {
        transactions.count { it.status == BillStatus.PENDING }
    }

    // Clear stale orphan filter if user repaired all orphans
    LaunchedEffect(orphanTransactions.size) {
        if (orphanTransactions.isEmpty() && filter is BillFilter.Orphan) {
            filter = BillFilter.All
        }
    }

    val monthStart = remember(selectedMonth, zone) {
        selectedMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val monthEnd = remember(selectedMonth, zone) {
        selectedMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    val visibleAllTime = remember(transactions) {
        transactions.filter { it.status != BillStatus.IGNORED }
    }
    val scopedTransactions = remember(visibleAllTime, viewAllMonths, monthStart, monthEnd) {
        if (viewAllMonths) visibleAllTime
        else visibleAllTime.filter { it.occurredAtMillis in monthStart until monthEnd }
    }

    val summary = remember(scopedTransactions) {
        BillsDisplayHelper.computeSummary(scopedTransactions)
    }

    fun matchesFilterAndQuery(tx: TransactionEntity): Boolean {
        val filterMatch = when (val f = filter) {
            BillFilter.All -> true
            BillFilter.Pending -> tx.status == BillStatus.PENDING
            BillFilter.Orphan -> tx.categoryId !in categoryIds
            is BillFilter.Direction -> tx.type == f.type
            is BillFilter.Category -> tx.categoryId == f.id
        }
        if (!filterMatch) return false
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) return true
        val catName = categoryMap[tx.categoryId]?.name ?: ORPHAN_CATEGORY_LABEL
        val accName = accountMap[tx.accountId]?.name ?: tx.accountId
        return tx.merchant.lowercase().contains(q) ||
            tx.note.lowercase().contains(q) ||
            catName.lowercase().contains(q) ||
            accName.lowercase().contains(q)
    }

    val filtered = remember(scopedTransactions, filter, searchQuery, categoryMap, accountMap) {
        scopedTransactions.filter(::matchesFilterAndQuery)
    }
    val allTimeFilteredCount = remember(visibleAllTime, filter, searchQuery, categoryMap, accountMap) {
        visibleAllTime.count(::matchesFilterAndQuery)
    }
    val groupedByDate = remember(filtered, zone) {
        BillsDisplayHelper.groupByDate(filtered, zone)
    }
    val categoryCountsInScope = remember(scopedTransactions) {
        scopedTransactions.groupingBy { it.categoryId }.eachCount()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "手动记账")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            // Dolphin-style overview card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!viewAllMonths) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { selectedMonth = selectedMonth.minusMonths(1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "上个月",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    text = "${selectedMonth.year}年${selectedMonth.monthValue}月",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .clickable { selectedMonth = YearMonth.now(zone) }
                                        .padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = { selectedMonth = selectedMonth.plusMonths(1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "下个月",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "全部时间账单",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                modifier = Modifier.clickable { viewAllMonths = !viewAllMonths }
                            ) {
                                Text(
                                    text = if (viewAllMonths) "按月查看" else "全部月份",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchActive = !searchActive
                                    if (!searchActive) searchQuery = ""
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (searchActive) Icons.Default.Close else Icons.Default.Search,
                                    contentDescription = if (searchActive) "关闭搜索" else "搜索账单",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    if (searchActive) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("搜索商户、备注、分类或账户") },
                            singleLine = true,
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "清空搜索")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OverviewMetricColumn(
                            label = "支出",
                            amountByCurrency = summary.expenseByCurrency,
                            signed = false,
                            modifier = Modifier.weight(1f)
                        )
                        OverviewMetricColumn(
                            label = "收入",
                            amountByCurrency = summary.incomeByCurrency,
                            signed = false,
                            modifier = Modifier.weight(1f)
                        )
                        OverviewMetricColumn(
                            label = "结余",
                            amountByCurrency = summary.netByCurrency,
                            signed = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (pendingCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                                .clickable {
                                    viewAllMonths = true
                                    filter = BillFilter.Pending
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "待确认账单：$pendingCount 笔（转账/还款不计入支出）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "去处理",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Orphan warning banner
            if (orphanTransactions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "检测到 ${orphanTransactions.size} 笔账单原分类已删除（孤儿账单）",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Text(
                            text = "误删可到设置从备份恢复，或直接归入现有分类。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = {
                                viewAllMonths = true
                                filter = BillFilter.Orphan
                            }) {
                                Text("查看")
                            }
                            TextButton(onClick = { showOrphanRepairDialog = true }) {
                                Text("一键修复")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Quick category filter strip (reflects ALL categories with isQuickAction = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = filter is BillFilter.All,
                    onClick = { filter = BillFilter.All },
                    label = { Text("全部", maxLines = 1, softWrap = false) }
                )
                if (pendingCount > 0) {
                    FilterChip(
                        selected = filter is BillFilter.Pending,
                        onClick = { filter = BillFilter.Pending },
                        label = { Text("待确认($pendingCount)", maxLines = 1, softWrap = false) }
                    )
                }
                if (orphanTransactions.isNotEmpty()) {
                    FilterChip(
                        selected = filter is BillFilter.Orphan,
                        onClick = {
                            viewAllMonths = true
                            filter = BillFilter.Orphan
                        },
                        label = { Text("孤儿账单(${orphanTransactions.size})", maxLines = 1, softWrap = false) }
                    )
                }
                quickFilterCategories.forEach { cat ->
                    FilterChip(
                        selected = (filter as? BillFilter.Category)?.id == cat.id,
                        onClick = { filter = BillFilter.Category(cat.id, cat.name) },
                        label = { Text(cat.name, maxLines = 1, softWrap = false) }
                    )
                }
                val currentCatFilter = filter as? BillFilter.Category
                if (currentCatFilter != null && quickFilterCategories.none { it.id == currentCatFilter.id }) {
                    FilterChip(
                        selected = true,
                        onClick = { filter = BillFilter.All },
                        label = { Text(currentCatFilter.name, maxLines = 1, softWrap = false) }
                    )
                }
                val currentDirFilter = filter as? BillFilter.Direction
                if (currentDirFilter != null) {
                    FilterChip(
                        selected = true,
                        onClick = { filter = BillFilter.All },
                        label = { Text("仅${currentDirFilter.type.displayName}", maxLines = 1, softWrap = false) }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showCategoryPickerDialog = true },
                    label = { Text("更多分类", maxLines = 1, softWrap = false) },
                    trailingIcon = {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            Spacer(Modifier.height(6.dp))

            if (groupedByDate.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 48.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val emptyText = if (!viewAllMonths && allTimeFilteredCount > 0) {
                        "${selectedMonth.year}年${selectedMonth.monthValue}月暂无匹配账单（全部时间共有 $allTimeFilteredCount 笔）"
                    } else {
                        "当前筛选条件下没有账单记录"
                    }
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    if (!viewAllMonths && allTimeFilteredCount > 0) {
                        OutlinedButton(onClick = { viewAllMonths = true }) {
                            Text("切换为全部月份")
                        }
                    } else {
                        Text(
                            text = "可点击右下角手动录入，或前往「探针」页面运行模拟样本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groupedByDate, key = { it.date.toEpochDay() }) { group ->
                        DayBillGroupSection(
                            group = group,
                            today = today,
                            accountMap = accountMap,
                            categoryMap = categoryMap,
                            quickExpenseCategories = quickExpenseCategories,
                            onTxClick = { editingTx = it },
                            onQuickClassify = { txId, catId ->
                                scope.launch {
                                    repository.updateTransactionCategoryAndStatus(
                                        id = txId,
                                        categoryId = catId,
                                        status = BillStatus.CONFIRMED
                                    )
                                    onDataMutated()
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }

    if (showCategoryPickerDialog) {
        CategoryFilterPickerDialog(
            categories = categories,
            categoryCounts = categoryCountsInScope,
            currentFilter = filter,
            onDismiss = { showCategoryPickerDialog = false },
            onSelectFilter = { chosen ->
                filter = chosen
                showCategoryPickerDialog = false
            }
        )
    }

    if (showOrphanRepairDialog) {
        OrphanRepairDialog(
            orphans = orphanTransactions,
            categories = categories,
            onDismiss = { showOrphanRepairDialog = false },
            onConfirmRepair = { expId, incId, refId, trfId ->
                scope.launch {
                    repository.repairOrphanedTransactions(
                        expenseTargetId = expId,
                        incomeTargetId = incId,
                        refundTargetId = refId,
                        transferTargetId = trfId
                    )
                    onDataMutated()
                    showOrphanRepairDialog = false
                }
            }
        )
    }

    editingTx?.let { tx ->
        TransactionEditorDialog(
            title = "编辑账单",
            initial = tx,
            accounts = accounts,
            categories = categories,
            onDismiss = { editingTx = null },
            onSave = { updated ->
                scope.launch {
                    repository.upsertTransaction(updated.copy(updatedAtMillis = System.currentTimeMillis()))
                    onDataMutated()
                    editingTx = null
                }
            },
            onDelete = {
                scope.launch {
                    repository.deleteTransaction(tx.id)
                    onDataMutated()
                    editingTx = null
                }
            }
        )
    }

    if (showCreateDialog) {
        val now = System.currentTimeMillis()
        val blank = TransactionEntity(
            id = UUID.randomUUID().toString(),
            type = TransactionType.EXPENSE,
            amountMinor = 0L,
            currency = "CNY",
            accountId = accounts.firstOrNull { it.isActive }?.id
                ?: accounts.firstOrNull()?.id
                ?: DefaultSeedData.ACCT_WECHAT,
            categoryId = quickExpenseCategories.firstOrNull()?.id
                ?: expenseCategories.firstOrNull()?.id
                ?: DefaultSeedData.CAT_EXP_UNCATEGORIZED,
            merchant = "",
            note = "",
            sourceChannel = SourceChannel.MANUAL,
            status = BillStatus.CONFIRMED,
            occurredAtMillis = now,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        TransactionEditorDialog(
            title = "手动记账",
            initial = blank,
            accounts = accounts,
            categories = categories,
            onDismiss = { showCreateDialog = false },
            onSave = { created ->
                scope.launch {
                    repository.upsertTransaction(created)
                    onDataMutated()
                    showCreateDialog = false
                }
            },
            onDelete = null
        )
    }
}

@Composable
private fun OverviewMetricColumn(
    label: String,
    amountByCurrency: Map<String, Long>,
    signed: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryCurrency = if (amountByCurrency.containsKey("CNY") || amountByCurrency.isEmpty()) {
        "CNY"
    } else {
        amountByCurrency.keys.first()
    }
    val primaryAmount = amountByCurrency[primaryCurrency] ?: 0L
    val formattedPrimary = formatAmountMinor(primaryAmount, primaryCurrency, signed)
    val extras = amountByCurrency.entries.filter { it.key != primaryCurrency }

    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = formattedPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (extras.isNotEmpty()) {
            Text(
                text = extras.joinToString(" / ") { (cur, v) -> formatAmountMinor(v, cur, signed) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatAmountMinor(amountMinor: Long, currency: String, signed: Boolean): String {
    if (!signed) return MoneyParser.formatMinorUnits(amountMinor, currency)
    return when {
        amountMinor > 0L -> "+${MoneyParser.formatMinorUnits(amountMinor, currency)}"
        amountMinor < 0L -> "-${MoneyParser.formatMinorUnits(-amountMinor, currency)}"
        else -> MoneyParser.formatMinorUnits(0L, currency)
    }
}

@Composable
private fun DayBillGroupSection(
    group: DailyBillGroup,
    today: LocalDate,
    accountMap: Map<String, AccountEntity>,
    categoryMap: Map<String, CategoryEntity>,
    quickExpenseCategories: List<CategoryEntity>,
    onTxClick: (TransactionEntity) -> Unit,
    onQuickClassify: (txId: String, categoryId: String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BillsDisplayHelper.formatDayHeader(group.date, today),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
            val subtotalParts = buildList {
                group.expenseByCurrency.entries.forEach { (cur, sum) ->
                    add("支 ${MoneyParser.formatMinorUnits(sum, cur)}")
                }
                group.incomeByCurrency.entries.forEach { (cur, sum) ->
                    add("收 ${MoneyParser.formatMinorUnits(sum, cur)}")
                }
            }
            if (subtotalParts.isNotEmpty()) {
                Text(
                    text = subtotalParts.joinToString("  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                group.transactions.forEachIndexed { index, tx ->
                    val category = categoryMap[tx.categoryId]
                    val isOrphan = category == null
                    val categoryName = category?.name ?: ORPHAN_CATEGORY_LABEL
                    val accountName = accountMap[tx.accountId]?.name ?: tx.accountId
                    TransactionRow(
                        tx = tx,
                        accountName = accountName,
                        categoryName = categoryName,
                        isOrphan = isOrphan,
                        quickExpenseCategories = quickExpenseCategories,
                        onClick = { onTxClick(tx) },
                        onQuickClassify = { catId -> onQuickClassify(tx.id, catId) }
                    )
                    if (index < group.transactions.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(
    tx: TransactionEntity,
    accountName: String,
    categoryName: String,
    isOrphan: Boolean,
    quickExpenseCategories: List<CategoryEntity>,
    onClick: () -> Unit,
    onQuickClassify: (String) -> Unit
) {
    val visual = categoryVisualFor(categoryName = categoryName, type = tx.type, isOrphan = isOrphan)
    val timeText = HOUR_MIN_FORMAT.format(Instant.ofEpochMilli(tx.occurredAtMillis))
    val detailText = BillsDisplayHelper.buildSubtitleDetail(
        categoryName = categoryName,
        merchant = tx.merchant,
        note = tx.note
    )
    val subtitleText = if (detailText.isNotEmpty()) "$timeText · $detailText" else timeText

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(visual.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = categoryName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isOrphan) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tx.status == BillStatus.PENDING) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = "待确认",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                val sign = when (tx.type) {
                    TransactionType.EXPENSE -> "-"
                    TransactionType.INCOME, TransactionType.REFUND -> "+"
                    TransactionType.TRANSFER -> ""
                }
                val amountColor = when (tx.type) {
                    TransactionType.EXPENSE -> Color(0xFFDC2626)
                    TransactionType.INCOME, TransactionType.REFUND -> Color(0xFF15803D)
                    TransactionType.TRANSFER -> MaterialTheme.colorScheme.secondary
                }
                Text(
                    text = "$sign${MoneyParser.formatMinorUnits(tx.amountMinor, tx.currency)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = accountName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (tx.status == BillStatus.PENDING &&
            tx.type == TransactionType.EXPENSE &&
            quickExpenseCategories.isNotEmpty()
        ) {
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 50.dp)
                    .horizontalScroll(rememberScrollState())
            ) {
                quickExpenseCategories.forEach { cat ->
                    SuggestionChip(
                        onClick = { onQuickClassify(cat.id) },
                        label = { Text(cat.name, maxLines = 1, softWrap = false) },
                        icon = {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterPickerDialog(
    categories: List<CategoryEntity>,
    categoryCounts: Map<String, Int>,
    currentFilter: BillFilter,
    onDismiss: () -> Unit,
    onSelectFilter: (BillFilter) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("按方向或分类筛选") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = currentFilter is BillFilter.All,
                        onClick = { onSelectFilter(BillFilter.All) },
                        label = { Text("全部") }
                    )
                    TransactionType.entries.forEach { dir ->
                        FilterChip(
                            selected = (currentFilter as? BillFilter.Direction)?.type == dir,
                            onClick = { onSelectFilter(BillFilter.Direction(dir)) },
                            label = { Text(dir.displayName) }
                        )
                    }
                }
                TransactionType.entries.forEach { dir ->
                    val list = categories
                        .filter { it.direction == dir }
                        .sortedWith(compareBy<CategoryEntity>({ it.sortOrder }, { it.name }))
                    if (list.isNotEmpty()) {
                        Text(
                            text = "${dir.displayName}分类",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        list.forEach { cat ->
                            val count = categoryCounts[cat.id] ?: 0
                            val selected = (currentFilter as? BillFilter.Category)?.id == cat.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .clickable { onSelectFilter(BillFilter.Category(cat.id, cat.name)) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (cat.isQuickAction) {
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = "已设为快捷",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${count} 笔",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrphanRepairDialog(
    orphans: List<TransactionEntity>,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onConfirmRepair: (
        expenseTargetId: String?,
        incomeTargetId: String?,
        refundTargetId: String?,
        transferTargetId: String?
    ) -> Unit
) {
    val orphanExpenseCount = orphans.count { it.type == TransactionType.EXPENSE }
    val orphanIncomeCount = orphans.count { it.type == TransactionType.INCOME }
    val orphanRefundCount = orphans.count { it.type == TransactionType.REFUND }
    val orphanTransferCount = orphans.count { it.type == TransactionType.TRANSFER }

    val expOptions = remember(categories) {
        categories.filter { it.direction == TransactionType.EXPENSE }.ifEmpty {
            listOfNotNull(DefaultSeedData.categories.firstOrNull { it.id == DefaultSeedData.CAT_EXP_UNCATEGORIZED })
        }
    }
    val incOptions = remember(categories) {
        categories.filter { it.direction == TransactionType.INCOME }.ifEmpty {
            listOfNotNull(DefaultSeedData.categories.firstOrNull { it.id == DefaultSeedData.CAT_INC_OTHER })
        }
    }

    var expenseTarget by remember(expOptions) {
        mutableStateOf(
            expOptions.firstOrNull { it.id == DefaultSeedData.CAT_EXP_UNCATEGORIZED }?.id
                ?: expOptions.firstOrNull()?.id
        )
    }
    var incomeTarget by remember(incOptions) {
        mutableStateOf(
            incOptions.firstOrNull { it.id == DefaultSeedData.CAT_INC_OTHER }?.id
                ?: incOptions.firstOrNull()?.id
        )
    }
    var expExpanded by remember { mutableStateOf(false) }
    var incExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("一键修复孤儿账单") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "共发现 ${orphans.size} 笔原分类已被删除的账单。选择归入的目标分类后将立即修复（原账单金额、日期和备注不会丢失）。",
                    style = MaterialTheme.typography.bodySmall
                )
                if (orphanExpenseCount > 0) {
                    ExposedDropdownMenuBox(
                        expanded = expExpanded,
                        onExpandedChange = { expExpanded = it }
                    ) {
                        val label = expOptions.firstOrNull { it.id == expenseTarget }?.name ?: "未分类"
                        OutlinedTextField(
                            value = label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("支出孤儿账单（$orphanExpenseCount 笔）归入") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = expExpanded,
                            onDismissRequest = { expExpanded = false }
                        ) {
                            expOptions.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.name) },
                                    onClick = {
                                        expenseTarget = cat.id
                                        expExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (orphanIncomeCount > 0) {
                    ExposedDropdownMenuBox(
                        expanded = incExpanded,
                        onExpandedChange = { incExpanded = it }
                    ) {
                        val label = incOptions.firstOrNull { it.id == incomeTarget }?.name ?: "其他收入"
                        OutlinedTextField(
                            value = label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("收入孤儿账单（$orphanIncomeCount 笔）归入") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = incExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = incExpanded,
                            onDismissRequest = { incExpanded = false }
                        ) {
                            incOptions.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.name) },
                                    onClick = {
                                        incomeTarget = cat.id
                                        incExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (orphanRefundCount > 0) {
                    Text(
                        "退款孤儿账单（$orphanRefundCount 笔）将自动归入「退款返现」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (orphanTransferCount > 0) {
                    Text(
                        "转账孤儿账单（$orphanTransferCount 笔）将自动归入「账户互转」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirmRepair(expenseTarget, incomeTarget, null, null)
            }) { Text("确认修复") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionEditorDialog(
    title: String,
    initial: TransactionEntity,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    var type by remember { mutableStateOf(initial.type) }
    var amountText by remember {
        mutableStateOf(if (initial.amountMinor > 0L) MoneyParser.formatPlainDecimal(initial.amountMinor) else "")
    }
    var currency by remember { mutableStateOf(initial.currency) }
    var accountId by remember { mutableStateOf(initial.accountId) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var merchant by remember { mutableStateOf(initial.merchant) }
    var note by remember { mutableStateOf(initial.note) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var accountExpanded by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val availableCategories = remember(categories, type) {
        val matching = categories.filter { it.direction == type }
        matching.ifEmpty { categories }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title)
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "删除")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TransactionType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = {
                                type = t
                                val firstMatch = categories.firstOrNull { it.direction == t }
                                if (firstMatch != null) categoryId = firstMatch.id
                            },
                            label = { Text(t.displayName) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("金额") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { currency = it.uppercase() },
                        label = { Text("币种") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                ExposedDropdownMenuBox(
                    expanded = accountExpanded,
                    onExpandedChange = { accountExpanded = it }
                ) {
                    val selectedName = accounts.firstOrNull { it.id == accountId }?.name ?: accountId
                    OutlinedTextField(
                        value = selectedName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("账户") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = accountExpanded,
                        onDismissRequest = { accountExpanded = false }
                    ) {
                        accounts.filter { it.isActive || it.id == initial.accountId }.forEach { acc ->
                            val label = if (acc.isActive) acc.name else "${acc.name}（已停用）"
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    accountId = acc.id
                                    accountExpanded = false
                                }
                            )
                        }
                    }
                }
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = it }
                ) {
                    val selectedCat = categories.firstOrNull { it.id == categoryId }?.name ?: ORPHAN_CATEGORY_LABEL
                    OutlinedTextField(
                        value = selectedCat,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("消费目的/分类") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        availableCategories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    categoryId = cat.id
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("商户") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val minor = MoneyParser.parseMinorUnits(amountText)
                if (minor == null) {
                    errorMsg = "请输入有效的正数金额"
                    return@Button
                }
                onSave(
                    initial.copy(
                        type = type,
                        amountMinor = minor,
                        currency = MoneyParser.normalizeCurrency(currency, "CNY"),
                        accountId = accountId,
                        categoryId = categoryId,
                        merchant = merchant.trim(),
                        note = note.trim(),
                        status = BillStatus.CONFIRMED
                    )
                )
            }) {
                Text("保存并确认")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null && initial.status == BillStatus.PENDING) {
                    TextButton(onClick = {
                        onSave(initial.copy(status = BillStatus.IGNORED))
                    }) {
                        Text("忽略此笔")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        }
    )
}
