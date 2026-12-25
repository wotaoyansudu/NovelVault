package com.deepseek.novelvault.data.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 密钥仓抽象。
 *
 * 生产实现是 [AndroidKeyStoreBackend]（密钥由系统 Keystore 保管，永不导出）；
 * JVM 单测用 java.security.KeyStore 做一个能做「真加解密、真删别名」的实现，
 * 这样不必为了测 Token 存储引入 Robolectric 或 androidx.security-crypto（离线缓存里也没有）。
 */
interface KeyStoreBackend {
    /** 取出别名对应的 AES 密钥；不存在则创建（AES-256 / GCM / 不可导出）。 */
    fun getOrCreateSecretKey(alias: String): SecretKey

    /** 删除密钥别名（不只是删密文）。 */
    fun deleteKey(alias: String)

    fun containsKey(alias: String): Boolean
}

/** Android Keystore 实现（API 23+ 支持 AES/GCM）。 */
class AndroidKeyStoreBackend : KeyStoreBackend {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(PROVIDER).apply { load(null) }
    }

    override fun getOrCreateSecretKey(alias: String): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    override fun deleteKey(alias: String) {
        if (containsKey(alias)) keyStore.deleteEntry(alias)
    }

    override fun containsKey(alias: String): Boolean = keyStore.containsAlias(alias)

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val KEY_SIZE_BITS = 256
    }
}

/** Token 的加解密与密钥生命周期。 */
interface TokenCipher {
    /** 加密；返回可直接落盘的字符串（不含明文）。 */
    fun encrypt(plaintext: String): String

    /** 解密；密文损坏或密钥已被删除时返回 null（当作「没有 Token」）。 */
    fun decrypt(payload: String): String?

    fun deleteKey()

    fun hasKey(): Boolean
}

/**
 * AES/GCM 实现。
 *
 * 密文格式：[base64(iv)] + ":" + [base64(ciphertext + tag)]。
 * IV 每次加密都由 Keystore 随机生成（Android 要求 randomized encryption，
 * 因此不能自己传 IV，否则 init 会抛 InvalidAlgorithmParameterException）。
 */
class AesGcmTokenCipher(
    private val keyStore: KeyStoreBackend,
    private val alias: String = DEFAULT_ALIAS,
) : TokenCipher {

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyStore.getOrCreateSecretKey(alias))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv) +
            SEPARATOR +
            Base64.getEncoder().encodeToString(encrypted)
    }

    override fun decrypt(payload: String): String? {
        val parts = payload.split(SEPARATOR)
        if (parts.size != 2) return null
        // 密钥被清除后不要再「顺手创建」一把：那把新密钥解不开旧密文。
        if (!keyStore.containsKey(alias)) return null
        return try {
            val iv = Base64.getDecoder().decode(parts[0])
            val data = Base64.getDecoder().decode(parts[1])
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                keyStore.getOrCreateSecretKey(alias),
                GCMParameterSpec(TAG_BITS, iv),
            )
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (error: Exception) {
            // 密钥被清除、密文被篡改、备份从别的设备复制过来都会走到这里。
            null
        }
    }

    override fun deleteKey() {
        keyStore.deleteKey(alias)
    }

    override fun hasKey(): Boolean = keyStore.containsKey(alias)

    companion object {
        /** 与 TokenStore 生命周期绑定的固定别名（清除 Token 时一并删除）。 */
        const val DEFAULT_ALIAS: String = "novelvault_github_token"

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val SEPARATOR = ":"
        private const val TAG_BITS = 128
    }
}
