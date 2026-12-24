package com.example.domain.export

import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-based encryption for reward voucher codes inside exported JSON backups.
 * Uses PBKDF2WithHmacSHA256 (120,000 iterations) + AES-256-GCM (12-byte IV, 128-bit tag).
 */
object BackupCrypto {

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()
    private val B64_REV = IntArray(128) { -1 }.apply {
        B64_CHARS.forEachIndexed { idx, c -> this[c.code] = idx }
        this['-'.code] = 62
        this['_'.code] = 63
    }

    fun encryptMap(codesByKey: Map<String, String>, passphrase: String): JSONObject {
        val cleanPass = passphrase.toCharArray()
        require(passphrase.isNotEmpty()) { "Passphrase cannot be empty" }

        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }

        val key = deriveKey(cleanPass, salt)
        cleanPass.fill('\u0000')

        val payloadJson = JSONObject().apply {
            codesByKey.forEach { (k, v) -> put(k, v) }
        }.toString()
        val plainBytes = payloadJson.toByteArray(StandardCharsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = try {
            cipher.doFinal(plainBytes)
        } finally {
            plainBytes.fill(0)
        }

        return JSONObject().apply {
            put("v", 1)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iter", ITERATIONS)
            put("salt", base64Encode(salt))
            put("iv", base64Encode(iv))
            put("ct", base64Encode(cipherBytes))
        }
    }

    fun decryptMap(obj: JSONObject, passphrase: String): Map<String, String> {
        if (passphrase.isEmpty()) {
            throw IllegalArgumentException("This backup contains password-protected reward codes. Enter the backup passphrase to decrypt them.")
        }
        val saltB64 = obj.optString("salt", "")
        val ivB64 = obj.optString("iv", "")
        val ctB64 = obj.optString("ct", "")
        val iter = obj.optInt("iter", ITERATIONS).coerceIn(10_000, 1_000_000)

        val salt = base64Decode(saltB64) ?: throw IllegalArgumentException("Corrupted encrypted reward block (salt)")
        val iv = base64Decode(ivB64) ?: throw IllegalArgumentException("Corrupted encrypted reward block (iv)")
        val ct = base64Decode(ctB64) ?: throw IllegalArgumentException("Corrupted encrypted reward block (ciphertext)")

        val passChars = passphrase.toCharArray()
        val key = deriveKey(passChars, salt, iter)
        passChars.fill('\u0000')

        val plainBytes = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ct)
        } catch (_: Exception) {
            throw IllegalArgumentException("Incorrect backup passphrase for encrypted reward codes.")
        }

        val jsonStr = try {
            String(plainBytes, StandardCharsets.UTF_8)
        } finally {
            plainBytes.fill(0)
        }
        val parsed = JSONObject(jsonStr)
        val result = linkedMapOf<String, String>()
        val keys = parsed.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = parsed.optString(k, "")
            if (v.isNotBlank()) result[k] = v
        }
        return result
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        val derived = factory.generateSecret(spec)
        val encoded = derived.encoded
        return SecretKeySpec(encoded, "AES")
    }

    private fun base64Encode(data: ByteArray): String {
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            out.append(B64_CHARS[b0 ushr 2])
            out.append(B64_CHARS[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            out.append(if (hasB1) B64_CHARS[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            out.append(if (hasB2) B64_CHARS[b2 and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun base64Decode(text: String): ByteArray? {
        val clean = text.trim().replace("\n", "").replace("\r", "").trimEnd('=')
        if (clean.isEmpty()) return null
        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = clean[i].code.takeIf { it < 128 }?.let { B64_REV[it] } ?: -1
            val c1 = if (i + 1 < clean.length) clean[i + 1].code.takeIf { it < 128 }?.let { B64_REV[it] } ?: -1 else -1
            if (c0 < 0 || c1 < 0) return null
            out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (i + 2 < clean.length) {
                val c2 = clean[i + 2].code.takeIf { it < 128 }?.let { B64_REV[it] } ?: -1
                if (c2 < 0) return null
                out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
                if (i + 3 < clean.length) {
                    val c3 = clean[i + 3].code.takeIf { it < 128 }?.let { B64_REV[it] } ?: -1
                    if (c3 < 0) return null
                    out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
                }
            }
            i += 4
        }
        return out.copyOf(outIdx)
    }
}
