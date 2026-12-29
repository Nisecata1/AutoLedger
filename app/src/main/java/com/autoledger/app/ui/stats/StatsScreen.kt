package com.autoledger.app.ui.stats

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.parser.MoneyParser
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

@Composable
fun StatsScreen(
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>
) {
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedCurrency by remember { mutableStateOf("CNY") }

    val zone = remember { ZoneId.systemDefault() }
    val monthStart = remember(selectedMonth) { selectedMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() }
    val monthEnd = remember(selectedMonth) { selectedMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() }

    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val categoryMap = remember(categories) { categories.associateBy { it.id } }

    val monthTx = remember(transactions, monthStart, monthEnd) {
        transactions.filter { it.status != BillStatus.IGNORED && it.occurredAtMillis in monthStart until monthEnd }
    }
    val currencies = remember(monthTx) {
        val list = monthTx.map { it.currency }.distinct().sorted()
        if (list.isEmpty()) listOf("CNY") else list
    }
    val activeCurrency = if (selectedCurrency in currencies) selectedCurrency else currencies.first()

    val currencyTx = remember(monthTx, activeCurrency) {
        monthTx.filter { it.currency == activeCurrency }
    }
    val expenseTx = remember(currencyTx) { currencyTx.filter { it.type == TransactionType.EXPENSE } }
    val incomeTx = remember(currencyTx) {
        currencyTx.filter { it.type == TransactionType.INCOME || it.type == TransactionType.REFUND }
    }
    val transferTx = remember(currencyTx) { currencyTx.filter { it.type == TransactionType.TRANSFER } }

    val totalExpense = expenseTx.sumOf { it.amountMinor }
    val totalIncome = incomeTx.sumOf { it.amountMinor }
    val totalTransfer = transferTx.sumOf { it.amountMinor }

    val byCategory = remember(expenseTx) {
        expenseTx.groupBy { it.categoryId }
            .map { (id, list) -> Triple(id, list.sumOf { it.amountMinor }, list.size) }
            .sortedByDescending { it.second }
    }
    val byAccount = remember(expenseTx) {
        expenseTx.groupBy { it.accountId }
            .map { (id, list) -> Triple(id, list.sumOf { it.amountMinor }, list.size) }
            .sortedByDescending { it.second }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedMonth = selectedMonth.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上个月")
                }
                Text(
                    text = "${selectedMonth.year}年${selectedMonth.monthValue}月",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { selectedMonth = selectedMonth.plusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下个月")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                currencies.forEach { cur ->
                    FilterChip(
                        selected = cur == activeCurrency,
                        onClick = { selectedCurrency = cur },
                        label = { Text(cur) }
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SummaryRow("消费支出", MoneyParser.formatMinorUnits(totalExpense, activeCurrency))
                    SummaryRow("收入与退款", MoneyParser.formatMinorUnits(totalIncome, activeCurrency))
                    SummaryRow("内部转账/还款（不计入支出）", MoneyParser.formatMinorUnits(totalTransfer, activeCurrency))
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("按消费目的统计", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (byCategory.isEmpty()) {
                        Text("本月暂无该币种支出", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        byCategory.forEach { (catId, sum, count) ->
                            val ratio = if (totalExpense > 0L) sum.toFloat() / totalExpense.toFloat() else 0f
                            val pct = String.format(Locale.US, "%.1f%%", ratio * 100f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${categoryMap[catId]?.name ?: "未分类（原分类已删）"}（${count}笔）",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${MoneyParser.formatMinorUnits(sum, activeCurrency)}  $pct",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("按支付账户统计", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (byAccount.isEmpty()) {
                        Text("本月暂无该币种支出", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        byAccount.forEach { (accId, sum, count) ->
                            val ratio = if (totalExpense > 0L) sum.toFloat() / totalExpense.toFloat() else 0f
                            val pct = String.format(Locale.US, "%.1f%%", ratio * 100f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${accountMap[accId]?.name ?: accId}（${count}笔）",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.padding(start = 8.dp))
                                    Text(
                                        text = "${MoneyParser.formatMinorUnits(sum, activeCurrency)}  $pct",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}
