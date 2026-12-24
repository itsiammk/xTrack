package com.example.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and stores an optional user-supplied Gemini API key using Android Keystore AES-256-GCM.
 *
 * Ciphertext is written inside [Context.getNoBackupFilesDir] so Android Auto Backup and JSON
 * backups never copy the API key, and plaintext is never persisted to DataStore or logs.
 */
class AiKeyVault(context: Context) {

    private val vaultFile: File = File(File(context.applicationContext.noBackupFilesDir, VAULT_DIR_NAME), KEY_FILE_NAME)

    @Volatile
    private var cachedHasKey: Boolean? = null

    @Volatile
    private var cachedPlainKey: String? = null

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "xtrack_custom_gemini_key_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val VAULT_DIR_NAME = "ai_key_vault"
        private const val KEY_FILE_NAME = "custom_gemini_key.bin"
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun storeApiKey(plaintext: String): Boolean {
        val clean = plaintext.trim()
        if (clean.isEmpty()) {
            deleteApiKey()
            return false
        }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val plainBytes = clean.toByteArray(StandardCharsets.UTF_8)
            val encrypted = try {
                cipher.doFinal(plainBytes)
            } finally {
                plainBytes.fill(0)
            }
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByteArray().let { it[0] }
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)

            vaultFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            val tmpFile = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
            java.io.FileOutputStream(tmpFile).use { fos ->
                fos.write(encoded.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (vaultFile.exists()) vaultFile.delete()
            if (!tmpFile.renameTo(vaultFile)) {
                vaultFile.writeText(encoded, StandardCharsets.UTF_8)
                tmpFile.delete()
            }
            combined.fill(0)
            cachedHasKey = true
            cachedPlainKey = clean
            true
        }.getOrDefault(false)
    }

    fun readApiKey(): String {
        cachedPlainKey?.let { return it }
        if (!hasApiKey()) return ""
        val decrypted = runCatching {
            val encoded = vaultFile.readText(StandardCharsets.UTF_8).trim()
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 1 + GCM_IV_BYTES) return ""
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return ""
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            try {
                String(plainBytes, StandardCharsets.UTF_8).trim()
            } finally {
                plainBytes.fill(0)
            }
        }.getOrDefault("")
        if (decrypted.isNotEmpty()) {
            cachedPlainKey = decrypted
            cachedHasKey = true
        }
        return decrypted
    }

    fun deleteApiKey() {
        cachedPlainKey = null
        cachedHasKey = false
        runCatching {
            if (vaultFile.exists()) vaultFile.delete()
        }
    }

    fun clearMemoryCache() {
        cachedPlainKey = null
    }

    fun hasApiKey(): Boolean {
        cachedHasKey?.let { return it }
        val exists = vaultFile.exists() && vaultFile.length() > 0L
        cachedHasKey = exists
        return exists
    }

    private fun Int.toByteArray(): ByteArray = byteArrayOf(this.toByte())
}
