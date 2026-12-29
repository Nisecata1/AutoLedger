package com.autoledger.app.ui.probe

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.autoledger.app.capture.LedgerAccessibilityService
import com.autoledger.app.capture.LedgerNotificationListenerService
import com.autoledger.app.data.db.RawEventEntity
import com.autoledger.app.data.model.RawEventStatus
import com.autoledger.app.data.repository.LedgerRepository
import com.autoledger.app.domain.pipeline.CapturePipeline
import com.autoledger.app.domain.pipeline.SimulationSample
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RAW_TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProbeScreen(
    repository: LedgerRepository,
    capturePipeline: CapturePipeline,
    rawEvents: List<RawEventEntity>
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val notifListenerConnected by LedgerNotificationListenerService.isConnected.collectAsState()
    val a11yRunning by LedgerAccessibilityService.isRunning.collectAsState()
    var refreshTick by remember { mutableIntStateOf(0) }
    var probeMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
    }

    val notifAccessEnabled = remember(refreshTick) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val smsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val postNotifGranted = remember(refreshTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val overlayGranted = remember(refreshTick) { Settings.canDrawOverlays(context) }
    val batteryUnrestricted = remember(refreshTick) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("非 Root 采集权限状态", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row {
                            if (notifAccessEnabled && !notifListenerConnected) {
                                TextButton(onClick = {
                                    runCatching {
                                        NotificationListenerService.requestRebind(
                                            ComponentName(context, LedgerNotificationListenerService::class.java)
                                        )
                                    }
                                    probeMessage = "已请求系统重新绑定通知监听服务"
                                    refreshTick++
                                }) { Text("重连监听") }
                            }
                            TextButton(onClick = { refreshTick++ }) { Text("刷新") }
                        }
                    }
                    PermissionStatusRow(
                        label = "通知使用权（主力通路）",
                        statusText = when {
                            notifListenerConnected -> "已授权且已绑定"
                            notifAccessEnabled -> "已授权（等待系统绑定）"
                            else -> "未授权"
                        },
                        ok = notifAccessEnabled,
                        actionLabel = "去设置",
                        onAction = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    )
                    PermissionStatusRow(
                        label = "银行短信接收（95588/95555）",
                        statusText = if (smsGranted) "已授权" else "未授权",
                        ok = smsGranted,
                        actionLabel = "申请",
                        onAction = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS))
                        }
                    )
                    PermissionStatusRow(
                        label = "发送账单通知（Android 13+）",
                        statusText = if (postNotifGranted) "已授权" else "未授权",
                        ok = postNotifGranted,
                        actionLabel = "申请",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            }
                        }
                    )
                    PermissionStatusRow(
                        label = "无障碍辅助（补充通路）",
                        statusText = if (a11yRunning) "运行中" else "未开启",
                        ok = a11yRunning,
                        actionLabel = "去设置",
                        onAction = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                    PermissionStatusRow(
                        label = "悬浮确认窗（可选）",
                        statusText = if (overlayGranted) "已授权" else "未授权",
                        ok = overlayGranted,
                        actionLabel = "去设置",
                        onAction = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    )
                    PermissionStatusRow(
                        label = "电池优化白名单",
                        statusText = if (batteryUnrestricted) "已不受限制" else "可能被休眠",
                        ok = batteryUnrestricted,
                        actionLabel = "申请",
                        onAction = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("规则与去重模拟器", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = {
                            scope.launch {
                                val deleted = capturePipeline.clearSimulationData()
                                NotificationManagerCompat.from(context).cancelAll()
                                probeMessage = "已清理 $deleted 笔模拟账单及模拟日志"
                            }
                        }) { Text("清理模拟数据") }
                    }
                    Text(
                        "无需等待真实消费即可验证解析规则、多币种识别、噪声过滤以及跨渠道 60 秒合并去重逻辑。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SimulationSample.entries.forEach { sample ->
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        capturePipeline.runSimulation(sample)
                                        probeMessage = "已注入模拟样本：${sample.label}"
                                    }
                                },
                                label = { Text(sample.label) }
                            )
                        }
                    }
                    probeMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "原始捕获日志（${rawEvents.size} 条，14 天自动清理）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.padding(start = 8.dp))
                OutlinedButton(onClick = {
                    scope.launch {
                        repository.clearRawEvents()
                        probeMessage = "已清空捕获日志"
                    }
                }) {
                    Text("清空", maxLines = 1, softWrap = false)
                }
            }
        }

        if (rawEvents.isEmpty()) {
            item {
                Text(
                    "暂无捕获日志。授权通知或短信权限后，或者点击上方模拟按钮后，真实样本与诊断状态会显示在这里。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(rawEvents, key = { it.id }) { event ->
                RawEventCard(
                    event = event,
                    onReparse = {
                        scope.launch {
                            val result = capturePipeline.reparseRawEvent(event.id)
                            probeMessage = "已重新解析：${result?.status?.displayName ?: "失败"}"
                        }
                    }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    statusText: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        Button(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun RawEventCard(
    event: RawEventEntity,
    onReparse: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "[${event.captureSource.displayName}] ${event.sourceAppOrSender}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = event.status.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (event.status) {
                        RawEventStatus.PARSED, RawEventStatus.MERGED -> MaterialTheme.colorScheme.primary
                        RawEventStatus.UNMATCHED -> MaterialTheme.colorScheme.error
                        RawEventStatus.IGNORED_NOISE, RawEventStatus.DUPLICATE ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Text(
                text = "${RAW_TIME_FORMAT.format(Instant.ofEpochMilli(event.capturedAtMillis))}  标题：${event.title}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(text = event.body, style = MaterialTheme.typography.bodySmall)
            if (event.diagnosticMessage.isNotBlank()) {
                Text(
                    text = "诊断：${event.diagnosticMessage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onReparse) {
                    Text("重新解析")
                }
            }
        }
    }
}
