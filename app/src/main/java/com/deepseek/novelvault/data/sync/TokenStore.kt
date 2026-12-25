package com.deepseek.novelvault.data.sync

/**
 * GitHub Token 存储（用户决策 2026-11-25：Android Keystore 加密后存 SharedPreferences）。
 *
 * 约束：
 * - 明文只存在于内存；落盘的永远是 [TokenCipher.encrypt] 的结果。
 * - 不打印任何日志、异常文本里也不带 Token。
 * - [clearToken] 同时删掉密钥别名，避免留下可解的密文。
 */
interface TokenStore {
    /** 是否有一个能真正解开的 Token（密文损坏/密钥丢失时为 false，提示用户重填）。 */
    fun hasToken(): Boolean

    /** 读取明文 Token；没有或解不开返回 null。 */
    fun readToken(): String?

    fun saveToken(token: String)

    /** 清空密文并删除 Keystore 里的密钥别名。 */
    fun clearToken()
}

/** 加密实现：密文写进 [SyncKeyValueStore]，密钥在 [TokenCipher]（生产即 Android Keystore）。 */
class EncryptedTokenStore(
    private val storage: SyncKeyValueStore,
    private val cipher: TokenCipher,
) : TokenStore {

    override fun hasToken(): Boolean = readToken() != null

    override fun readToken(): String? {
        val payload = storage.getString(KEY_CIPHER)
        if (payload.isNullOrBlank()) return null
        return cipher.decrypt(payload)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override fun saveToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            // 空输入等价于清除：不留下「空 Token」这种半截状态。
            clearToken()
            return
        }
        storage.putString(KEY_CIPHER, cipher.encrypt(trimmed))
    }

    override fun clearToken() {
        storage.remove(KEY_CIPHER)
        cipher.deleteKey()
    }

    companion object {
        /** SharedPreferences 里只有这一项，值是 "base64(iv):base64(ciphertext)"。 */
        const val KEY_CIPHER: String = "sync_github_token_cipher"
    }
}
