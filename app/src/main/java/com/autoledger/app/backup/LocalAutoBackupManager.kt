package com.autoledger.app.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.autoledger.app.data.repository.LedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Writes rolling JSON backups into `Download/AutoLedgerBackups/` via MediaStore.
 * Because these files live outside the app sandbox, they survive APK uninstall,
 * app data clearing, or debug keystore re-signing without requiring extra permissions.
 */
class LocalAutoBackupManager(
    private val context: Context,
    private val repository: LedgerRepository,
    private val backupManager: BackupManager,
    private val preferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debounceJob: Job? = null

    fun scheduleDebouncedBackup(delayMillis: Long = 3_000L) {
        if (!preferences.isLocalAutoBackupEnabled()) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(delayMillis)
            backupNow(trigger = "auto")
        }
    }

    suspend fun backupNow(trigger: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val txList = repository.getTransactionsOnce()
            // Avoid overwriting an existing good backup with an empty database after fresh install.
            if (txList.isEmpty() && trigger == "startup") {
                val msg = "启动跳过（当前无账单，避免覆盖已有备份）"
                preferences.setLastLocalBackupStatus(msg)
                return@runCatching msg
            }

            val json = backupManager.exportJson()
            val bytes = json.toByteArray(Charsets.UTF_8)
            val dateStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val timeStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))

            writeOrReplace(LATEST_FILE_NAME, bytes)
            writeOrReplace("autoledger-$dateStr.json", bytes)

            val msg = "已备份 ${txList.size} 笔账单至 Download/AutoLedgerBackups/（$timeStr）"
            preferences.setLastLocalBackupStatus(msg)
            msg
        }.onFailure { err ->
            val msg = "本地自动备份失败：${err.message ?: "未知错误"}"
            preferences.setLastLocalBackupStatus(msg)
        }
    }

    private fun writeOrReplace(displayName: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val existingUri = findExistingUri(displayName)
        if (existingUri != null) {
            try {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(bytes)
                } ?: error("无法写入 $displayName")
                return
            } catch (_: SecurityException) {
                // File may belong to a previously uninstalled install; write a timestamped copy instead.
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                val fallbackName = displayName.removeSuffix(".json") + "-$stamp.json"
                createAndWrite(fallbackName, bytes)
                return
            }
        }
        createAndWrite(displayName, bytes)
    }

    private fun findExistingUri(displayName: String): Uri? {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?"
        val args = arrayOf(displayName, RELATIVE_PATH)
        resolver.query(collection, projection, selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return Uri.withAppendedPath(collection, id.toString())
            }
        }
        return null
    }

    private fun createAndWrite(displayName: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore 无法创建备份文件 $displayName")
        try {
            resolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
            } ?: error("无法打开输出流：$displayName")
            val ready = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, ready, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    companion object {
        private const val LATEST_FILE_NAME = "autoledger-latest.json"
        private val RELATIVE_PATH = "${Environment.DIRECTORY_DOWNLOADS}/AutoLedgerBackups/"
    }
}
