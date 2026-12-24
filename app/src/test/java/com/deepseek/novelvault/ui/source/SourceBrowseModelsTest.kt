package com.deepseek.novelvault.ui.source

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelSortKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FR-BROWSE-06 纯逻辑：每来源计数（含 0 本）、排序、仅手动标记、最近封面、
 * 点进来源的状态机、返回后筛选不残留。
 */
class SourceBrowseModelsTest {

    private fun source(
        id: Long,
        name: String,
        siteKey: String? = "qidian",
        sortOrder: Int,
    ) = SourceEntity(id = id, name = name, siteKey = siteKey, sortOrder = sortOrder, builtIn = true)

    private fun novel(
        id: Long,
        sourceId: Long,
        createdAt: Long,
        coverFile: String? = null,
        coverUrl: String? = null,
    ) = NovelEntity(
        id = id,
        title = "书 " + id,
        titleNorm = "书" + id,
        sourceId = sourceId,
        coverFile = coverFile,
        coverUrl = coverUrl,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    @Test
    fun `每个来源一行且 0 本来源也保留`() {
        val rows = sourceRows(
            sources = listOf(
                source(1, "起点中文网", "qidian", 10),
                source(2, "番茄小说", "fanqie", 20),
                source(7, "其它（手动录入）", null, 999),
            ),
            novels = listOf(
                novel(1, sourceId = 1, createdAt = 100),
                novel(2, sourceId = 1, createdAt = 200),
                novel(3, sourceId = 2, createdAt = 300),
            ),
        )

        assertEquals(3, rows.size)
        assertEquals(listOf(2, 1, 0), rows.map { it.bookCount })
        assertEquals(listOf("起点中文网", "番茄小说", "其它（手动录入）"), rows.map { it.name })
    }

    @Test
    fun `按 sort_order 排序而不是按 id 或名称`() {
        val rows = sourceRows(
            sources = listOf(
                source(9, "次元姬", "ciweimao", 70),
                source(2, "起点中文网", "qidian", 10),
                source(5, "其它", null, 999),
            ),
            novels = emptyList(),
        )

        assertEquals(listOf("起点中文网", "次元姬", "其它"), rows.map { it.name })
    }

    @Test
    fun `site_key 为空标仅手动`() {
        val rows = sourceRows(
            sources = listOf(
                source(1, "起点中文网", "qidian", 10),
                source(7, "其它（手动录入）", null, 999),
            ),
            novels = emptyList(),
        )

        assertFalse(rows.first { it.id == 1L }.manualOnly)
        assertTrue(rows.first { it.id == 7L }.manualOnly)
    }

    @Test
    fun `最近一本封面优先本地文件再外链`() {
        val rows = sourceRows(
            sources = listOf(source(1, "起点中文网", "qidian", 10)),
            novels = listOf(
                novel(1, sourceId = 1, createdAt = 100, coverFile = "old.jpg"),
                novel(2, sourceId = 1, createdAt = 300, coverUrl = "https://example.com/new.jpg"),
                novel(3, sourceId = 1, createdAt = 200, coverFile = "middle.jpg"),
            ),
        )

        assertEquals(null, rows.single().coverFile)
        assertEquals("https://example.com/new.jpg", rows.single().coverUrl)

        val withFile = sourceRows(
            sources = listOf(source(1, "起点中文网", "qidian", 10)),
            novels = listOf(
                novel(1, sourceId = 1, createdAt = 100, coverUrl = "https://example.com/old.jpg"),
                novel(2, sourceId = 1, createdAt = 300, coverFile = "new.jpg"),
            ),
        ).single()
        assertEquals("new.jpg", withFile.coverFile)
        assertNull(withFile.coverUrl)
    }

    @Test
    fun `点来源回传 id 且返回清空选择`() {
        val state = SourceBrowseState()
        assertFalse(state.showingBooks)

        val selected = state.select(42L)
        assertEquals(42L, selected.selectedSourceId)
        assertTrue(selected.showingBooks)

        val back = selected.backToList()
        assertNull(back.selectedSourceId)
        assertFalse(back.showingBooks)
    }

    @Test
    fun `进入来源即重置筛选 返回后不残留`() {
        var state = SourceBooksState().open(1L)
        state = state.setStatus(NovelStatus.COMPLETED)
        state = state.toggleTag(7L)
        state = state.setSort(NovelSortKey.RATING_DESC)
        assertEquals(NovelStatus.COMPLETED, state.filter!!.status)
        assertEquals(setOf(7L), state.filter!!.tagIds)
        assertEquals(NovelSortKey.RATING_DESC, state.filter!!.sort)

        val reopened = state.close().open(1L)
        assertEquals(SourceBooksFilter(sourceId = 1L), reopened.filter)

        val filter = reopened.filter!!.toNovelFilter()
        assertEquals(setOf(1L), filter.sourceIds)
        assertNull(filter.status)
        assertTrue(filter.tagIds.isEmpty())
    }

    @Test
    fun `从详情返回不重置筛选 但重新进入来源会重置`() {
        val filtered = SourceBooksState().open(1L)
            .setStatus(NovelStatus.COMPLETED)
            .toggleTag(7L)

        // 进详情再返回：sourceId 未变，ensureOpen 必须原样保留。
        val returned = filtered.ensureOpen(1L)
        assertEquals(filtered, returned)
        assertEquals(NovelStatus.COMPLETED, returned.filter!!.status)
        assertEquals(setOf(7L), returned.filter!!.tagIds)

        // 回来源列表（close）后再进同一来源：全新条件。
        val reopened = filtered.close().ensureOpen(1L)
        assertEquals(SourceBooksFilter(sourceId = 1L), reopened.filter)

        // 切换到另一个来源：也不带旧条件。
        val other = filtered.ensureOpen(2L)
        assertEquals(SourceBooksFilter(sourceId = 2L), other.filter)
    }

    @Test
    fun `关闭来源视图后不保留任何筛选`() {
        val closed = SourceBooksState().open(1L)
            .setStatus(NovelStatus.UNKNOWN)
            .toggleTag(3L)
            .close()

        assertNull(closed.filter)
        assertFalse(closed.showingBooks)
    }

    @Test
    fun `状态与标签可叠加并回传给仓库过滤条件`() {
        val state = SourceBooksState().open(2L)
            .setStatus(NovelStatus.COMPLETED)
            .toggleTag(5L)
            .toggleTag(6L)

        val filter = state.filter!!.toNovelFilter()
        assertEquals(setOf(2L), filter.sourceIds)
        assertEquals(NovelStatus.COMPLETED, filter.status)
        assertEquals(setOf(5L, 6L), filter.tagIds)

        val removed = state.toggleTag(5L).filter!!.toNovelFilter()
        assertEquals(setOf(6L), removed.tagIds)
    }
}