package com.diary.lite

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 敏感配置加密存取（WebDAV 密码等）。
 * 密文 = Base64(iv):Base64(AES-GCM(明文))，密钥在 Android Keystore 里不可导出。
 * 旧明文值读取时会自动识别（非 "iv:ct" 形式）并原样返回。
 */
object CryptoPrefs {
    private const val ALIAS = "diary_lite_prefs_key"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val FAMILY = "diary_lite_enc_v1"

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            gen.generateKey()
        }
    }.getOrNull()

    /** 加密：返回 "v1:iv:ct"；明文为空返回 ""；失败返回 null */
    fun encrypt(plain: String): String? = runCatching {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = Base64.encodeToString(c.iv, Base64.NO_WRAP)
        val ct = Base64.encodeToString(c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        "$FAMILY:$iv:$ct"
    }.getOrNull()

    /** 解密：输入非密文格式（旧明文）直接返回原值；解密失败返回空串 */
    fun decrypt(stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (!stored.startsWith("$FAMILY:")) return stored // 旧明文兼容
        return runCatching {
            val parts = stored.split(":", limit = 3)
            if (parts.size != 3) return ""
            val c = Cipher.getInstance(TRANSFORM)
            c.init(
                Cipher.DECRYPT_MODE, key(),
                GCMParameterSpec(TAG_BITS, Base64.decode(parts[1], Base64.NO_WRAP))
            )
            String(c.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrElse { e -> lastError = e.message ?: e.javaClass.simpleName; "" }
    }

    /** 写加密值；加密不可用时退回明文（加明文前缀便于区分） */
    fun putEncrypted(p: SharedPreferences, key: String, value: String) {
        val enc = encrypt(value)
        val stored = enc ?: PLAIN_PREFIX + value
        p.edit().putString(key, stored).apply()
    }

    /** 读解密值，并顺手把旧明文迁移成密文 */
    fun getDecrypted(p: SharedPreferences, key: String): String {
        val raw = p.getString(key, null) ?: return ""
        if (raw.startsWith(PLAIN_PREFIX)) {
            val plain = raw.removePrefix(PLAIN_PREFIX)
            encrypt(plain)?.let { p.edit().putString(key, it).apply() }
            return plain
        }
        val plain = decrypt(raw)
        if (!raw.startsWith("$FAMILY:")) {
            // 旧版明文：迁移成密文（加密不可用就保持原样）
            encrypt(plain)?.let { p.edit().putString(key, it).apply() }
        }
        return plain
    }

    private const val PLAIN_PREFIX = "\u0000plain\u0000"

    /** 最近一次解密失败原因（空 = 正常） */
    @Volatile var lastError: String? = null
        private set
}
