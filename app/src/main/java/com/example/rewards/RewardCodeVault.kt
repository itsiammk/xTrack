package com.example.rewards

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and stores reward coupon codes / credentials using Android Keystore AES-256-GCM.
 *
 * Ciphertext blobs are written inside [Context.getNoBackupFilesDir] so Android Auto Backup
 * and device-to-device transfers never copy encrypted codes, and only an opaque reference token
 * ("vault_v1:<uuid>") is stored in Room. Plaintext is never written to SQLite or logs.
 */
class RewardCodeVault(context: Context) {

    private val appContext = context.applicationContext
    private val vaultDir: File = File(appContext.noBackupFilesDir, VAULT_DIR_NAME)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "xtrack_reward_codes_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val VAULT_DIR_NAME = "reward_code_vault"
        private const val REF_PREFIX = "vault_v1:"
        private val VALID_UUID_REGEX = Regex("^[a-f0-9-]{36}$")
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

    /**
     * Encrypts [plaintext] with a fresh random IV using Android Keystore AES-GCM,
     * saves ciphertext into [Context.getNoBackupFilesDir], and returns an opaque handle.
     * Returns null if [plaintext] is blank.
     */
    fun storeCode(plaintext: String, existingRef: String? = null): String? {
        val clean = plaintext.trim()
        if (clean.isEmpty()) {
            deleteCode(existingRef)
            return null
        }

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
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)

        if (!vaultDir.exists()) vaultDir.mkdirs()
        val id = extractValidUuid(existingRef) ?: UUID.randomUUID().toString()
        val targetFile = File(vaultDir, "$id.bin")
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        targetFile.writeText(encoded, StandardCharsets.UTF_8)
        combined.fill(0)

        return "$REF_PREFIX$id"
    }

    /** Decrypts and returns the plaintext code for [ref], or null if missing/unreadable. */
    fun decryptCode(ref: String?): String? {
        val id = extractValidUuid(ref) ?: return null
        val file = File(vaultDir, "$id.bin")
        if (!file.exists()) return null

        return runCatching {
            val encoded = file.readText(StandardCharsets.UTF_8).trim()
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 1 + GCM_IV_BYTES) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            try {
                String(plainBytes, StandardCharsets.UTF_8)
            } finally {
                plainBytes.fill(0)
            }
        }.getOrNull()
    }

    /** Deletes the encrypted file associated with [ref], if present. */
    fun deleteCode(ref: String?) {
        val id = extractValidUuid(ref) ?: return
        runCatching {
            val file = File(vaultDir, "$id.bin")
            if (file.exists()) file.delete()
        }
    }

    fun hasCode(ref: String?): Boolean {
        val id = extractValidUuid(ref) ?: return false
        return File(vaultDir, "$id.bin").exists()
    }

    private fun extractValidUuid(ref: String?): String? {
        if (ref.isNullOrBlank() || !ref.startsWith(REF_PREFIX)) return null
        val id = ref.removePrefix(REF_PREFIX)
        return if (VALID_UUID_REGEX.matches(id)) id else null
    }
}
