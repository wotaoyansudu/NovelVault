package com.deepseek.novelvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 上次同步记录：时间 / 成败 / 大小 / 提示，重启后仍可读。 */
class SyncStateStoreTest {

    private val storage = InMemorySyncStore()

    @Test
    fun emptyStoreHasNoRecord() {
        assertNull(PreferencesSyncStateStore(storage).read())
    }

    @Test
    fun writeThenReadKeepsAllFields() {
        val store = PreferencesSyncStateStore(storage)
        val state = SyncState(lastSyncAtMillis = 1_700_000_000_000L, success = true, sizeBytes = 4096, message = "已上传")

        store.write(state)

        assertEquals(state, store.read())
    }

    @Test
    fun recordIsReadableFromAnotherInstance() {
        PreferencesSyncStateStore(storage).write(
            SyncState(lastSyncAtMillis = 42L, success = false, sizeBytes = 0, message = "Token 无效"),
        )

        val reopened = PreferencesSyncStateStore(storage).read()

        assertEquals(42L, reopened!!.lastSyncAtMillis)
        assertFalse(reopened.success)
        assertEquals(0, reopened.sizeBytes)
        assertEquals("Token 无效", reopened.message)
    }

    @Test
    fun clearRemovesRecord() {
        val store = PreferencesSyncStateStore(storage)
        store.write(SyncState(1L, true, 10, "ok"))

        store.clear()

        assertNull(store.read())
        assertTrue(storage.isEmpty())
    }
}
