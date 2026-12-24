package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.ui.components.PaperMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首启引导双条件（M7.2 / docs/03 §3）与「曾经有过数据」持久化标记。
 *
 * 纯 JVM：条件判定是纯函数，标记用内存 [ShelfKeyValueStore] 覆盖，
 * 不依赖 SharedPreferences / Robolectric。
 */
class ShelfFirstLaunchTest {

    private class InMemoryStore : ShelfKeyValueStore {
        val values = mutableMapOf<String, String>()

        override fun getString(key: String): String? = values[key]

        override fun putString(key: String, value: String) {
            values[key] = value
        }
    }

    private fun row(id: Long = 1L) = ShelfRow(
        id = id,
        title = "惊鸿",
        author = "某某某",
        sourceName = "番茄小说",
        status = NovelStatus.SERIALIZING,
        rating = 8.5,
        wordCount = 320_000,
        coverFile = null,
        coverUrl = null,
        intro = null,
        review = null,
        createdAt = 0L,
        finishedAt = null,
    )

    // ---- 双条件判定 ----

    @Test
    fun `从未有数据且当前空库时显示首启引导`() {
        assertTrue(
            shouldShowFirstLaunchGuide(
                hasEverHadData = false,
                libraryEmpty = true,
                loading = false,
            ),
        )
    }

    @Test
    fun `有过数据后即使删光也不再显示`() {
        assertFalse(
            shouldShowFirstLaunchGuide(
                hasEverHadData = true,
                libraryEmpty = true,
                loading = false,
            ),
        )
    }

    @Test
    fun `书库非空时不显示`() {
        assertFalse(
            shouldShowFirstLaunchGuide(
                hasEverHadData = false,
                libraryEmpty = false,
                loading = false,
            ),
        )
    }

    @Test
    fun `加载中不显示避免闪一下引导`() {
        assertFalse(
            shouldShowFirstLaunchGuide(
                hasEverHadData = false,
                libraryEmpty = true,
                loading = true,
            ),
        )
    }

    @Test
    fun `有条件筛选时不是首启且不显示`() {
        val state = ShelfUiState(
            loading = false,
            novels = emptyList(),
            filter = NovelFilter(status = NovelStatus.COMPLETED),
            hasEverHadData = false,
        )
        assertFalse(state.libraryEmpty)
        assertFalse(state.showFirstLaunchGuide)
    }

    @Test
    fun `ShelfUiState 把两个条件合成一个开关`() {
        val freshEmpty = ShelfUiState(loading = false, hasEverHadData = false)
        assertTrue(freshEmpty.libraryEmpty)
        assertTrue(freshEmpty.showFirstLaunchGuide)

        val freshWithBook = freshEmpty.copy(novels = listOf(row()))
        assertFalse(freshWithBook.showFirstLaunchGuide)

        val everHadData = freshEmpty.copy(hasEverHadData = true)
        assertTrue(everHadData.libraryEmpty)
        assertFalse(everHadData.showFirstLaunchGuide)
    }

    // ---- 持久化标记 ----

    @Test
    fun `默认从未有过数据`() {
        val store = DefaultShelfFirstLaunchStore(InMemoryStore())
        assertFalse(store.hasEverHadData())
    }

    @Test
    fun `标记写入后重新读仍为真`() {
        val backing = InMemoryStore()
        DefaultShelfFirstLaunchStore(backing).markHasEverHadData()

        // 模拟进程重启：新实例读同一个底层存储。
        val reopened = DefaultShelfFirstLaunchStore(backing)
        assertTrue(reopened.hasEverHadData())
        assertEquals(
            ShelfFirstLaunchCodec.VALUE_TRUE,
            backing.values[ShelfFirstLaunchCodec.KEY_HAS_EVER_HAD_DATA],
        )
    }

    @Test
    fun `重复标记保持为真`() {
        val store = DefaultShelfFirstLaunchStore(InMemoryStore())
        store.markHasEverHadData()
        store.markHasEverHadData()
        assertTrue(store.hasEverHadData())
    }
}

/**
 * 动效常量（spec §6 / docs/03 §1.4）：全项目只允许 240ms 页面淡入 + 8dp 位移、180ms 删除淡出。
 *
 * 「减少动画」不在这里断言：实际行为由 Compose 的 MotionDurationScale 跟随系统
 * animator_duration_scale 保证，由 t5 做真机负向验证（见 t6 复审 N3）。
 */
class PaperMotionTest {

    @Test
    fun `页面切换只有 240ms 与 8dp`() {
        assertEquals(240, PaperMotion.PAGE_TRANSITION_MILLIS)
        assertEquals(8, PaperMotion.PAGE_TRANSITION_OFFSET_DP)
    }

    @Test
    fun `删除淡出只有 180ms`() {
        assertEquals(180, PaperMotion.DELETE_FADE_MILLIS)
    }
}
