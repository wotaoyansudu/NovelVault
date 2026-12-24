package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.repo.NovelSortKey
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 排序持久化单测（docs/01 FR-BROWSE-05「选择持久化」）。
 *
 * 用内存 [ShelfKeyValueStore] 覆盖默认值、读回、覆盖写与坏数据回落，
 * 不依赖 Android 运行时（离线缓存里没有 Robolectric）。
 */
class ShelfPreferencesTest {

    private class InMemoryStore : ShelfKeyValueStore {
        private val values = mutableMapOf<String, String>()

        override fun getString(key: String): String? = values[key]

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        fun raw(key: String): String? = values[key]
    }

    @Test
    fun emptyStoreFallsBackToCreatedDesc() {
        val store = DefaultShelfSortStore(InMemoryStore())
        assertEquals(NovelSortKey.CREATED_DESC, store.read())
        assertEquals(NovelSortKey.CREATED_DESC, ShelfSortCodec.default)
    }

    @Test
    fun saveThenReadRoundTripsEverySortKey() {
        val backing = InMemoryStore()
        val store = DefaultShelfSortStore(backing)
        NovelSortKey.entries.forEach { sort ->
            store.save(sort)
            assertEquals(sort, store.read())
            assertEquals(sort.name, backing.raw(ShelfSortCodec.KEY_SORT))
        }
    }

    @Test
    fun laterSaveOverwritesEarlierValue() {
        val store = DefaultShelfSortStore(InMemoryStore())
        store.save(NovelSortKey.RATING_DESC)
        store.save(NovelSortKey.TITLE_ASC)
        assertEquals(NovelSortKey.TITLE_ASC, store.read())
    }

    @Test
    fun unknownOrCorruptValueFallsBackToDefault() {
        val backing = InMemoryStore()
        val store = DefaultShelfSortStore(backing)
        backing.putString(ShelfSortCodec.KEY_SORT, "NOT_A_SORT")
        assertEquals(NovelSortKey.CREATED_DESC, store.read())
        backing.putString(ShelfSortCodec.KEY_SORT, "")
        assertEquals(NovelSortKey.CREATED_DESC, store.read())
    }

    @Test
    fun codecDecodesByEnumNameOnly() {
        assertEquals(NovelSortKey.FINISHED_DESC, ShelfSortCodec.decode("FINISHED_DESC"))
        assertEquals(NovelSortKey.CREATED_DESC, ShelfSortCodec.decode(null))
        assertEquals("TITLE_ASC", ShelfSortCodec.encode(NovelSortKey.TITLE_ASC))
    }
}
