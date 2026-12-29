package com.autoledger.app.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class WebDavConfig(
    val serverUrl: String = "",
    val remoteFolder: String = "AutoLedger",
    val remoteFileName: String = "autoledger-backup.json",
    val username: String = "",
    val password: String = ""
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
}

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val credentialCipher = KeyStoreAesGcmCipher()

    fun isOverlayEnabled(): Boolean = prefs.getBoolean(KEY_OVERLAY_ENABLED, false)
    fun setOverlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
    }

    fun isAutoWebDavEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_WEBDAV_ENABLED, false)
    fun setAutoWebDavEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_WEBDAV_ENABLED, enabled).apply()
    }

    fun isLocalAutoBackupEnabled(): Boolean = prefs.getBoolean(KEY_LOCAL_AUTO_BACKUP_ENABLED, true)
    fun setLocalAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_AUTO_BACKUP_ENABLED, enabled).apply()
    }

    fun getLastLocalBackupStatus(): String =
        prefs.getString(KEY_LAST_LOCAL_BACKUP_STATUS, "尚未生成本地自动备份").orEmpty()
    fun setLastLocalBackupStatus(status: String) {
        prefs.edit().putString(KEY_LAST_LOCAL_BACKUP_STATUS, status).apply()
    }

    fun getLastBackupStatus(): String = prefs.getString(KEY_LAST_BACKUP_STATUS, "尚未备份").orEmpty()
    fun setLastBackupStatus(status: String) {
        prefs.edit().putString(KEY_LAST_BACKUP_STATUS, status).apply()
    }

    fun getBuiltInRulesVersion(): Int = prefs.getInt(KEY_BUILTIN_RULES_VERSION, 0)
    fun setBuiltInRulesVersion(version: Int) {
        prefs.edit().putInt(KEY_BUILTIN_RULES_VERSION, version).apply()
    }

    fun getWebDavConfig(): WebDavConfig {
        val encryptedPwd = prefs.getString(KEY_WEBDAV_PASSWORD_ENC, "").orEmpty()
        val pwd = if (encryptedPwd.isNotBlank()) {
            credentialCipher.decrypt(encryptedPwd).orEmpty()
        } else {
            ""
        }
        return WebDavConfig(
            serverUrl = prefs.getString(KEY_WEBDAV_URL, "").orEmpty(),
            remoteFolder = prefs.getString(KEY_WEBDAV_FOLDER, "AutoLedger").orEmpty().ifBlank { "AutoLedger" },
            remoteFileName = prefs.getString(KEY_WEBDAV_FILE, "autoledger-backup.json").orEmpty()
                .ifBlank { "autoledger-backup.json" },
            username = prefs.getString(KEY_WEBDAV_USER, "").orEmpty(),
            password = pwd
        )
    }

    fun saveWebDavConfig(config: WebDavConfig) {
        val encryptedPwd = if (config.password.isNotEmpty()) {
            credentialCipher.encrypt(config.password).orEmpty()
        } else {
            ""
        }
        prefs.edit()
            .putString(KEY_WEBDAV_URL, config.serverUrl.trim())
            .putString(KEY_WEBDAV_FOLDER, config.remoteFolder.trim().trim('/'))
            .putString(KEY_WEBDAV_FILE, config.remoteFileName.trim().ifBlank { "autoledger-backup.json" })
            .putString(KEY_WEBDAV_USER, config.username.trim())
            .putString(KEY_WEBDAV_PASSWORD_ENC, encryptedPwd)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "auto_ledger_prefs"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_AUTO_WEBDAV_ENABLED = "auto_webdav_enabled"
        private const val KEY_LOCAL_AUTO_BACKUP_ENABLED = "local_auto_backup_enabled"
        private const val KEY_LAST_LOCAL_BACKUP_STATUS = "last_local_backup_status"
        private const val KEY_LAST_BACKUP_STATUS = "last_backup_status"
        private const val KEY_BUILTIN_RULES_VERSION = "builtin_rules_version"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_FOLDER = "webdav_folder"
        private const val KEY_WEBDAV_FILE = "webdav_file"
        private const val KEY_WEBDAV_USER = "webdav_user"
        private const val KEY_WEBDAV_PASSWORD_ENC = "webdav_password_enc"
    }
}

private class KeyStoreAesGcmCipher {
    private val keyStore: KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        keyGen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return keyGen.generateKey()
    }

    fun encrypt(plainText: String): String? {
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    fun decrypt(encoded: String): String? {
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "auto_ledger_webdav_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
