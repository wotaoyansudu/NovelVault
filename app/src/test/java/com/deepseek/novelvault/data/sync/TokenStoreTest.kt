package com.deepseek.novelvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Token 加密存储：落盘的只有密文、清除时连密钥别名一起删。
 *
 * 用 [JvmKeyStoreBackend]（真 AES）而不是「假加密」，所以这些断言是真的。
 */
class TokenStoreTest {

    private val alias = "test_alias_" + System.nanoTime()
    private val keyStore = JvmKeyStoreBackend()
    private val cipher = AesGcmTokenCipher(keyStore, alias)
    private val storage = InMemorySyncStore()
    private val tokenStore = EncryptedTokenStore(storage, cipher)

    @Test
    fun saveThenReadReturnsSameToken() {
        val token = "ghp_abcdefghijklmnopqrstuvwxyz0123456789"

        tokenStore.saveToken(token)

        assertEquals(token, tokenStore.readToken())
        assertTrue(tokenStore.hasToken())
    }

    @Test
    fun tokenIsTrimmedBeforeSaving() {
        tokenStore.saveToken("  ghp_with_spaces  ")

        assertEquals("ghp_with_spaces", tokenStore.readToken())
    }

    @Test
    fun onlyCiphertextLandsInStorage() {
        val token = "ghp_super_secret_value_1234567890"

        tokenStore.saveToken(token)

        val stored = storage.allStrings()
        assertEquals(setOf(EncryptedTokenStore.KEY_CIPHER), stored.keys)
        val payload = stored.getValue(EncryptedTokenStore.KEY_CIPHER)
        assertNotEquals(token, payload)
        assertFalse("明文不得落盘", payload.contains(token))
        assertFalse("明文不得落盘（去前缀后仍不应命中）", payload.contains("ghp_"))
        assertTrue("格式应为 base64(iv):base64(cipher)", payload.contains(":"))
    }

    @Test
    fun clearRemovesCiphertextAndKeyAlias() {
        tokenStore.saveToken("ghp_to_be_removed")
        assertTrue(keyStore.containsKey(alias))

        tokenStore.clearToken()

        assertFalse(tokenStore.hasToken())
        assertNull(tokenStore.readToken())
        assertTrue(storage.isEmpty())
        assertFalse("密钥别名必须一并删除", keyStore.containsKey(alias))
        assertFalse(cipher.hasKey())
        // 新实例（例如重启 App）同样读不到。
        assertNull(EncryptedTokenStore(storage, cipher).readToken())
    }

    @Test
    fun blankTokenClearsExistingOne() {
        tokenStore.saveToken("ghp_existing")

        tokenStore.saveToken("   ")

        assertFalse(tokenStore.hasToken())
        assertTrue(storage.isEmpty())
        assertFalse(keyStore.containsKey(alias))
    }

    @Test
    fun corruptedCiphertextReadsAsMissingToken() {
        storage.putString(EncryptedTokenStore.KEY_CIPHER, "broken-payload-without-separator")

        assertNull(tokenStore.readToken())
        assertFalse(tokenStore.hasToken())
    }

    @Test
    fun lostKeyReadsAsMissingToken() {
        tokenStore.saveToken("ghp_original")
        // 模拟用户清除应用数据/系统丢了 Keystore 密钥：密文还在，密钥没了。
        cipher.deleteKey()

        assertNull(tokenStore.readToken())
        assertFalse(tokenStore.hasToken())
        assertTrue("密文仍在（但解不开）", storage.allStrings().isNotEmpty())
    }

    @Test
    fun emptyStoreHasNoToken() {
        assertNull(tokenStore.readToken())
        assertFalse(tokenStore.hasToken())
    }
}
