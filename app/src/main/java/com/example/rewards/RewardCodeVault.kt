package com.example.rewards

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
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
 * Ciphertext blobs are written atomically inside [Context.getNoBackupFilesDir] so Android Auto Backup
 * and device-to-device transfers never copy encrypted codes, and only an opaque reference token
 * ("vault_v1:<uuid>" or auth-bound "vault_v2:<uuid>") is stored in Room.
 */
class RewardCodeVault(context: Context) {

    private val appContext = context.applicationContext
    private val vaultDir: File = File(appContext.noBackupFilesDir, VAULT_DIR_NAME)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "xtrack_reward_codes_aes_gcm_v1"
        private const val KEY_ALIAS_AUTH = "xtrack_reward_codes_auth_v2"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val AUTH_VALIDITY_SECONDS = 30
        private const val VAULT_DIR_NAME = "reward_code_vault"
        private const val REF_PREFIX_V1 = "vault_v1:"
        private const val REF_PREFIX_V2 = "vault_v2:"
        private val VALID_UUID_REGEX = Regex("^[a-f0-9-]{36}$")
    }

    private fun isDeviceSecure(): Boolean = runCatching {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        km?.isDeviceSecure == true
    }.getOrDefault(false)

    private fun getOrCreateKey(alias: String, requireAuth: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (requireAuth) {
            builder.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(
                    AUTH_VALIDITY_SECONDS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(AUTH_VALIDITY_SECONDS)
            }
        }
        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    /**
     * Encrypts [plaintext] with a fresh random IV using Android Keystore AES-GCM,
     * saves ciphertext atomically into [Context.getNoBackupFilesDir], and returns an opaque handle.
     * Prefers auth-bound key when the device is secured and authenticated within 30s; falls back cleanly.
     */
    fun storeCode(plaintext: String, existingRef: String? = null): String? {
        val clean = plaintext.trim()
        if (clean.isEmpty()) {
            deleteCode(existingRef)
            return null
        }

        var useAuthKey = false
        val cipher = Cipher.getInstance(TRANSFORMATION)
        if (isDeviceSecure()) {
            val authInitOk = runCatching {
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(KEY_ALIAS_AUTH, requireAuth = true))
                true
            }.getOrDefault(false)
            if (authInitOk) {
                useAuthKey = true
            }
        }
        if (!useAuthKey) {
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(KEY_ALIAS, requireAuth = false))
        }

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
        val id = extractValidUuid(existingRef)?.second ?: UUID.randomUUID().toString()
        val targetFile = File(vaultDir, "$id.bin")
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        writeAtomicUtf8(targetFile, encoded)
        combined.fill(0)

        val prefix = if (useAuthKey) REF_PREFIX_V2 else REF_PREFIX_V1
        return "$prefix$id"
    }

    /**
     * Copies an existing vault entry to a brand-new UUID ref so both the original (e.g. for Undo)
     * and the updated ref can coexist cleanly without overwriting or deleting the old file yet.
     */
    fun storeCodeSeparate(plaintext: String): String? = storeCode(plaintext, existingRef = null)

    /** Decrypts and returns the plaintext code for [ref], or null if missing/unreadable/unauthenticated. */
    fun decryptCode(ref: String?): String? {
        val (isAuthRef, id) = extractValidUuid(ref) ?: return null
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

            val alias = if (isAuthRef) KEY_ALIAS_AUTH else KEY_ALIAS
            val key = getOrCreateKey(alias, requireAuth = isAuthRef)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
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
        val (_, id) = extractValidUuid(ref) ?: return
        runCatching {
            val file = File(vaultDir, "$id.bin")
            if (file.exists()) file.delete()
        }
    }

    fun hasCode(ref: String?): Boolean {
        val (_, id) = extractValidUuid(ref) ?: return false
        return File(vaultDir, "$id.bin").exists()
    }

    private fun writeAtomicUtf8(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(content.toByteArray(StandardCharsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(content, StandardCharsets.UTF_8)
            tmp.delete()
        }
    }

    private fun extractValidUuid(ref: String?): Pair<Boolean, String>? {
        if (ref.isNullOrBlank()) return null
        val (isAuth, id) = when {
            ref.startsWith(REF_PREFIX_V2) -> true to ref.removePrefix(REF_PREFIX_V2)
            ref.startsWith(REF_PREFIX_V1) -> false to ref.removePrefix(REF_PREFIX_V1)
            else -> return null
        }
        return if (VALID_UUID_REGEX.matches(id)) isAuth to id else null
    }
}
