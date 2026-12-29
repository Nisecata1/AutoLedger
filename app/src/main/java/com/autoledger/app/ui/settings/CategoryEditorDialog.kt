package com.autoledger.app.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.model.TransactionType
import java.util.UUID

@Composable
fun CategoryEditorDialog(
    initial: CategoryEntity?,
    defaultDirection: TransactionType = TransactionType.EXPENSE,
    onDismiss: () -> Unit,
    onSaved: (CategoryEntity) -> Unit
) {
    val isEditing = initial != null
    var direction by remember(initial?.id) { mutableStateOf(initial?.direction ?: defaultDirection) }
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var isQuick by remember(initial?.id) { mutableStateOf(initial?.isQuickAction ?: false) }
    var sortOrderText by remember(initial?.id) { mutableStateOf((initial?.sortOrder ?: 50).toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "编辑分类" else "新增分类") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isEditing) "分类方向（编辑已有分类时不可更改）" else "分类方向",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TransactionType.entries.forEach { t ->
                        FilterChip(
                            selected = direction == t,
                            onClick = { if (!isEditing) direction = t },
                            enabled = !isEditing || direction == t,
                            label = { Text(t.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMsg = null
                    },
                    label = { Text("分类名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("快捷显示", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "开启后显示在账单页顶部筛选栏与待确认一键打标中",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isQuick, onCheckedChange = { isQuick = it })
                }
                OutlinedTextField(
                    value = sortOrderText,
                    onValueChange = { sortOrderText = it.filter(Char::isDigit).take(4) },
                    label = { Text("排序权重（数字越小越靠前，前 3 个快捷支出同步到通知栏）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = sortOrderText == "5",
                        onClick = { sortOrderText = "5" },
                        label = { Text("置顶 (5)") }
                    )
                    FilterChip(
                        selected = sortOrderText == "50",
                        onClick = { sortOrderText = "50" },
                        label = { Text("默认 (50)") }
                    )
                }
                errorMsg?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    errorMsg = "请填写分类名称"
                    return@Button
                }
                val sortOrder = sortOrderText.toIntOrNull() ?: 50
                val saved = CategoryEntity(
                    id = initial?.id ?: "cat_custom_${UUID.randomUUID().toString().take(8)}",
                    name = trimmed,
                    direction = direction,
                    isQuickAction = isQuick,
                    sortOrder = sortOrder
                )
                onSaved(saved)
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDeleteConfirmDialog(
    category: CategoryEntity,
    linkedTxCount: Int,
    sameDirectionCandidates: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onConfirm: (targetCategoryId: String) -> Unit
) {
    val fallbackId = DefaultSeedData.fallbackCategoryIdFor(category.direction)
    val selectableTargets = remember(category.id, sameDirectionCandidates) {
        sameDirectionCandidates.filter { it.id != category.id }
    }
    var targetId by remember(category.id, selectableTargets) {
        mutableStateOf(
            selectableTargets.firstOrNull { it.id == fallbackId }?.id
                ?: selectableTargets.firstOrNull()?.id
                ?: fallbackId
        )
    }
    var dropdownExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (linkedTxCount > 0) "迁移账单并删除分类" else "确认删除分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (linkedTxCount == 0) {
                    Text("确定删除分类「${category.name}」吗？当前无关联账单，删除后不可撤销。")
                } else {
                    Text(
                        "分类「${category.name}」下已有 $linkedTxCount 笔账单。为避免账单变成孤儿，删除前必须选择迁移的目标分类：",
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    ExposedDropdownMenuBox(
                        expanded = dropdownExpanded,
                        onExpandedChange = { dropdownExpanded = it }
                    ) {
                        val targetName = selectableTargets.firstOrNull { it.id == targetId }?.name
                            ?: DefaultSeedData.categories.firstOrNull { it.id == targetId }?.name
                            ?: "未分类"
                        OutlinedTextField(
                            value = targetName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("迁移目标分类") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false }
                        ) {
                            selectableTargets.forEach { candidate ->
                                DropdownMenuItem(
                                    text = { Text(candidate.name) },
                                    onClick = {
                                        targetId = candidate.id
                                        dropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        "若该分类也是某条解析规则的默认分类，规则将同步迁移到目标分类。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(targetId) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(if (linkedTxCount > 0) "迁移 $linkedTxCount 笔并删除" else "确认删除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
