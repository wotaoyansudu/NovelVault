package com.deepseek.novelvault.ui.add

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 添加页状态派生：来源 → 模式 / 可提交性 / 链接本地校验。 */
class AddBookUiStateTest {

    private val qidian = AddSourceOption.of(1L, "起点中文网", "qidian")
    private val fanqie = AddSourceOption.of(2L, "番茄小说", "fanqie")
    private val baoluo = AddSourceOption.of(5L, "菠萝包轻小说", null)
    private val sources = listOf(qidian, fanqie, baoluo)

    private fun state(
        selectedSourceId: Long? = qidian.id,
        keyword: String = "",
        link: String = "",
        searching: Boolean = false,
    ) = AddBookUiState(
        sources = sources,
        loadingSources = false,
        selectedSourceId = selectedSourceId,
        keyword = keyword,
        link = link,
        searching = searching,
    )

    @Test
    fun 三个来源各选一次得到三种模式() {
        assertEquals(AddBookMode.SEARCH, state(qidian.id).mode)
        assertEquals(AddBookMode.SEARCH, state(fanqie.id).mode)
        assertEquals(AddBookMode.MANUAL_ONLY, state(baoluo.id).mode)
    }

    @Test
    fun 全部来源是并查搜索且名字可读() {
        val all = state(selectedSourceId = null)

        assertEquals(AddBookMode.SEARCH, all.mode)
        assertEquals(AddSourceChoice.All, all.choice)
        assertEquals("全部来源", all.sourceName)
        assertNull(all.selectedSource)
    }

    @Test
    fun 具体来源的choice带出处id与站点键() {
        assertEquals(AddSourceChoice.Site(1L, "qidian"), state(qidian.id).choice)
        assertEquals("起点中文网", state(qidian.id).sourceName)
    }

    @Test
    fun 搜索按钮只在有书名且不在搜索中时可用() {
        assertFalse("空关键词", state(keyword = "   ").canSubmitSearch)
        assertTrue(state(keyword = "诡秘").canSubmitSearch)
        assertFalse("搜索中", state(keyword = "诡秘", searching = true).canSubmitSearch)
        assertTrue("番茄支持书名", state(fanqie.id, keyword = "诡秘").canSubmitSearch)
        assertFalse("纯分类来源没有搜索", state(baoluo.id, keyword = "诡秘").canSubmitSearch)
    }

    @Test
    fun 番茄链接本地校验合法才允许解析() {
        val valid = "https://fanqienovel.com/page/7075952796322761739?enter_from=search"
        val invalid = "https://example.com/book/1"

        assertTrue(state(fanqie.id, link = valid).linkLooksValid)
        assertTrue(state(fanqie.id, link = valid).canParseLink)
        assertTrue("夹带追踪参数的链接也应识别", state(fanqie.id, link = valid).linkLooksValid)

        assertFalse(state(fanqie.id, link = invalid).linkLooksValid)
        assertFalse(state(fanqie.id, link = invalid).canParseLink)
        assertFalse("空链接", state(fanqie.id, link = "   ").canParseLink)

        assertFalse("搜索模式不显示解析按钮", state(qidian.id, link = valid).canParseLink)
    }

    @Test
    fun 候选列表只在有结果且不在加载时展示() {
        assertFalse(state(keyword = "书").showResults)

        val withResults = state(keyword = "书").copy(
            candidates = listOf(
                com.deepseek.novelvault.fetch.model.BookCandidate(
                    siteKey = "qidian",
                    siteBookId = "1",
                    url = "https://m.qidian.com/book/1/",
                    title = "书",
                    author = null,
                    wordCount = null,
                    status = null,
                    coverUrl = null,
                ),
            ),
        )
        assertTrue(withResults.showResults)
        assertFalse("解析详情时先藏列表", withResults.copy(searching = true).showResults)
    }
}
