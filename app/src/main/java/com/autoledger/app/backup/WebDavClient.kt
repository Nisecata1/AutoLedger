package com.autoledger.app.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class WebDavClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("请先填写完整的 WebDAV 地址、用户名和密码"))
        }
        runCatching {
            val baseUrl = normalizeBaseUrl(config.serverUrl)
            val request = Request.Builder()
                .url(baseUrl)
                .header("Authorization", Credentials.basic(config.username, config.password))
                .header("Depth", "0")
                .method("PROPFIND", "".toRequestBody(null))
                .build()
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> "连接成功（HTTP ${response.code}）"
                    401 -> error("认证失败（HTTP 401），请检查用户名或应用专用密码")
                    403 -> error("无权访问（HTTP 403）")
                    else -> error("服务器返回异常状态 HTTP ${response.code}")
                }
            }
        }
    }

    suspend fun uploadBackup(config: WebDavConfig, jsonContent: String): Result<String> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext Result.failure(IllegalArgumentException("WebDAV 参数未配置完整"))
            }
            runCatching {
                val auth = Credentials.basic(config.username, config.password)
                val folderUrl = buildFolderUrl(config)
                if (folderUrl != null) {
                    ensureFolder(folderUrl, auth)
                }
                val targetUrl = buildFileUrl(config)
                val body = jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("Authorization", auth)
                    .put(body)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        "已上传至 $targetUrl（HTTP ${response.code}）"
                    } else {
                        error("上传失败（HTTP ${response.code}）")
                    }
                }
            }
        }

    suspend fun downloadBackup(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("WebDAV 参数未配置完整"))
        }
        runCatching {
            val auth = Credentials.basic(config.username, config.password)
            val targetUrl = buildFileUrl(config)
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", auth)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> response.body?.string() ?: error("远端备份内容为空")
                    404 -> error("远端未找到备份文件：$targetUrl")
                    401 -> error("认证失败（HTTP 401）")
                    else -> error("下载失败（HTTP ${response.code}）")
                }
            }
        }
    }

    private fun ensureFolder(folderUrl: String, authHeader: String) {
        val mkcol = Request.Builder()
            .url(folderUrl)
            .header("Authorization", authHeader)
            .method("MKCOL", null)
            .build()
        httpClient.newCall(mkcol).execute().use { response ->
            // 201 Created, 405 Method Not Allowed (already exists), 301/302/409 tolerated.
            if (response.code !in setOf(200, 201, 204, 301, 302, 405)) {
                // Verify existence via PROPFIND before failing hard.
                val propfind = Request.Builder()
                    .url(folderUrl)
                    .header("Authorization", authHeader)
                    .header("Depth", "0")
                    .method("PROPFIND", "".toRequestBody(null))
                    .build()
                httpClient.newCall(propfind).execute().use { checkResp ->
                    if (!checkResp.isSuccessful) {
                        error("创建远端目录失败（MKCOL ${response.code} / PROPFIND ${checkResp.code}）")
                    }
                }
            }
        }
    }

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun buildFolderUrl(config: WebDavConfig): String? {
        val base = normalizeBaseUrl(config.serverUrl)
        val folder = config.remoteFolder.trim().trim('/')
        return if (folder.isEmpty()) null else "$base$folder/"
    }

    private fun buildFileUrl(config: WebDavConfig): String {
        val folder = buildFolderUrl(config) ?: normalizeBaseUrl(config.serverUrl)
        val fileName = config.remoteFileName.trim().trim('/').ifBlank { "autoledger-backup.json" }
        return "$folder$fileName"
    }
}
