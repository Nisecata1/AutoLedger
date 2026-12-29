package com.autoledger.app.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.repository.LedgerRepository
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun AccountEditorDialog(
    initial: AccountEntity?,
    repository: LedgerRepository,
    onDismiss: () -> Unit,
    onSaved: (AccountEntity) -> Unit,
    onDeleted: ((id: String, name: String) -> Unit)?
) {
    val scope = rememberCoroutineScope()
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var accountType by remember(initial?.id) { mutableStateOf(initial?.accountType ?: AccountType.DEBIT_CARD) }
    var institution by remember(initial?.id) { mutableStateOf(initial?.institution ?: Institution.OTHER) }
    var cardLast4 by remember(initial?.id) { mutableStateOf(initial?.cardLast4.orEmpty()) }
    var currency by remember(initial?.id) { mutableStateOf(initial?.defaultCurrency ?: "CNY") }
    var isActive by remember(initial?.id) { mutableStateOf(initial?.isActive ?: true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (initial == null) "新增账户" else "编辑账户")
                if (initial != null && onDeleted != null) {
                    IconButton(onClick = {
                        scope.launch {
                            val txCount = repository.countTransactionsByAccount(initial.id)
                            if (txCount > 0) {
                                errorMsg = "该账户下已有 $txCount 笔账单，不能直接删除；请改为关闭「启用状态」以保留历史账单。"
                            } else {
                                onDeleted(initial.id, initial.name)
                            }
                        }
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除账户")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("账户类型", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AccountType.entries.forEach { t ->
                        FilterChip(
                            selected = accountType == t,
                            onClick = { accountType = t },
                            label = { Text(t.displayName) }
                        )
                    }
                }
                Text("所属机构", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Institution.entries.forEach { inst ->
                        FilterChip(
                            selected = institution == inst,
                            onClick = { institution = inst },
                            label = { Text(inst.displayName) }
                        )
                    }
                }
                if (accountType != AccountType.WALLET) {
                    OutlinedTextField(
                        value = cardLast4,
                        onValueChange = { if (it.length <= 4) cardLast4 = it.filter(Char::isDigit) },
                        label = { Text("卡号后四位（用于银行短信分流，可留空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it.uppercase().take(6) },
                    label = { Text("默认币种") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("启用状态", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val trimmedName = name.trim()
                if (trimmedName.isEmpty()) {
                    errorMsg = "请填写账户名称"
                    return@Button
                }
                val saved = AccountEntity(
                    id = initial?.id ?: "acct_custom_${UUID.randomUUID().toString().take(8)}",
                    name = trimmedName,
                    accountType = accountType,
                    institution = institution,
                    cardLast4 = if (accountType == AccountType.WALLET) "" else cardLast4.trim(),
                    defaultCurrency = currency.trim().ifBlank { "CNY" },
                    isActive = isActive,
                    sortOrder = initial?.sortOrder ?: 70
                )
                onSaved(saved)
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
