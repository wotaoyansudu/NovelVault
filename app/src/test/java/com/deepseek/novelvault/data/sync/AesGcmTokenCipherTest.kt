package com.deepseek.novelvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AES/GCM 加解密（真值对：JVM 的 JCEKS KeyStore + 真 AES 运算）。
 *
 * 生产环境把 [JvmKeyStoreBackend] 换成 [AndroidKeyStoreBackend]，
 * 加解密代码路径完全相同。
 */
class AesGcmTokenCipherTest {

    private val alias = "test_alias_${System.nanoTime()}"
    private val keyStore = JvmKeyStoreBackend()
    private val cipher = AesGcmTokenCipher(keyStore, alias)

    @Test
    fun encryptThenDecryptReturnsPlaintext() {
        val token = "ghp_1234567890abcdefghijklmnopqrstuvwxyz"

        assertEquals(token, cipher.decrypt(cipher.encrypt(token)))
    }

    @Test
    fun ciphertextNeverContainsPlaintext() {
        val token = "ghp_plain_text_token"

        val payload = cipher.encrypt(token)

        assertNotEquals(token, payload)
        assertFalse(payload.contains(token))
        assertTrue(cipher.hasKey())
    }

    @Test
    fun everyEncryptionUsesFreshIv() {
        val token = "ghp_same_token"

        assertNotEquals(cipher.encrypt(token), cipher.encrypt(token))
    }

    @Test
    fun sameKeyDecryptsAcrossCipherInstances() {
        val token = "ghp_shared"
        val payload = cipher.encrypt(token)

        val another = AesGcmTokenCipher(keyStore, alias)

        assertEquals(token, another.decrypt(payload))
    }

    @Test
    fun tamperedCiphertextDecryptsToNull() {
        val payload = cipher.encrypt("ghp_original")
        val parts = payload.split(":")
        val tampered = parts[0] + ":" + parts[1].dropLast(4) + "AAAA"

        assertNull(cipher.decrypt(tampered))
    }

    @Test
    fun malformedPayloadDecryptsToNull() {
        assertNull(cipher.decrypt("not-a-valid-payload"))
        assertNull(cipher.decrypt("a:b:c"))
    }

    @Test
    fun deleteKeyMakesOldCiphertextUndecryptable() {
        val payload = cipher.encrypt("ghp_before_delete")

        cipher.deleteKey()

        assertFalse(cipher.hasKey())
        assertFalse(keyStore.containsKey(alias))
        assertNull(cipher.decrypt(payload))
    }

    @Test
    fun decryptDoesNotResurrectDeletedKey() {
        val payload = cipher.encrypt("ghp_token")
        cipher.deleteKey()

        assertNull(cipher.decrypt(payload))
        // 解密失败不应顺手创建一把新密钥。
        assertFalse(keyStore.containsKey(alias))
    }
}
