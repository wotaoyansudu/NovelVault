package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus as FetchStatus
import com.deepseek.novelvault.fetch.site.BookFetcherRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 添加页网络编排（纯逻辑）：三站并查、候选降级、番茄链接解析。
 *
 * 全部用假的 [BookFetcher] / [FanqieLinkParser]，不碰 WebView 与真实网络。
 */
class AddBookControllerTest {

    private class FakeFetcher(
        override val siteKey: String,
        var onSearch: suspend (String) -> List<BookCandidate> = { emptyList() },
        var onDetail: suspend (BookCandidate) -> BookDetail = { error("未配置详情") },
    ) : BookFetcher {
        val searchKeywords = mutableListOf<String>()

        override suspend fun search(keyword: String): List<BookCandidate> {
            searchKeywords += keyword
            return onSearch(keyword)
        }

        override suspend fun detail(candidate: BookCandidate): BookDetail = onDetail(candidate)
    }

    private fun candidate(siteKey: String, id: String, title: String = "书" + id) = BookCandidate(
        siteKey = siteKey,
        siteBookId = id,
        url = "https://example.com/" + siteKey + "/" + id,
        title = title,
        author = null,
        wordCount = null,
        status = FetchStatus.SERIALIZING,
        coverUrl = null,
    )

    private fun detail(title: String = "诡秘之主", status: FetchStatus? = FetchStatus.FINISHED) = BookDetail(
        title = title,
        author = "爱潜水的乌贼",
        wordCount = 4_467_700,
        status = status,
        coverUrl = "https://example.com/cover.jpg",
        intro = "简介",
        siteBookId = "1010868264",
        url = "https://m.qidian.com/book/1010868264/",
    )

    private fun registry(vararg fetchers: BookFetcher) = BookFetcherRegistry(fetchers.toSet())

    private val noLinkParser = FanqieLinkParser { error("本用例不该解析链接") }

    @Test
    fun catalogSurvivesSearchFailureAndRanksPartialMatches() = runBlocking {
        val catalog = TitleCatalog {
            "fanqie\t1\t新异兽迷城\nfanqie\t2\t异兽迷城外传\nfanqie\t3\t异兽迷城\t彭湃\n" +
                "fanqie\t4\t无关作品\nqidian\t3\t异兽"
        }
        val site = FakeFetcher("fanqie", onSearch = { throw FetchError.Empty(it) },
            onDetail = { detail("异兽迷城").copy(siteBookId = "3", author = "彭湃") })
        val controller = AddBookController(registry(site), noLinkParser, catalog)
        val choice = AddSourceChoice.Site(2, "fanqie")
        val result = controller.search(choice, "《异兽迷城》")
        assertEquals(listOf("3", "2", "1"), result.candidates.map { it.siteBookId })
        assertTrue(site.searchKeywords.isEmpty())
        assertEquals(4467700, result.candidates.first().wordCount)
        assertEquals("https://fanqienovel.com/page/3", result.candidates.first().url)
        assertEquals(3, controller.search(choice, "兽").candidates.size)
        assertEquals(3, controller.search(choice, "异迷城").candidates.size)
        assertTrue(controller.search(choice, "迷异").candidates.isEmpty())
        assertEquals(4, controller.search(AddSourceChoice.All, "兽").candidates.size)
    }

    @Test
    fun singleCharacterFiltersUnrelatedLiveHits() = runBlocking {
        val site = FakeFetcher("qidian", onSearch = {
            listOf(candidate("qidian", "1", "幻兽"), candidate("qidian", "2", "兽王"), candidate("qidian", "3", "无关"))
        })
        val result = AddBookController(registry(site), noLinkParser).search(AddSourceChoice.All, "兽")
        assertEquals(listOf("2", "1"), result.candidates.map { it.siteBookId })
    }

    @Test
    fun liveResultsAndShortCache() = runBlocking {
        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        val fast = FakeFetcher("qidian", onSearch = { listOf(candidate("qidian", "1")) })
        val slow = FakeFetcher("fanqie", onSearch = {
            kotlinx.coroutines.withTimeout(2000) { ready.await() }
            listOf(candidate("fanqie", "2"))
        })
        val controller = AddBookController(registry(slow, fast), noLinkParser)
        val result = controller.search(AddSourceChoice.All, "《书》") {
            if (it.singleOrNull()?.siteKey == "qidian") ready.complete(Unit)
        }
        assertEquals(2, result.candidates.size)
        controller.search(AddSourceChoice.All, "书")
        assertEquals(listOf("书"), fast.searchKeywords)
        assertEquals(listOf("书"), slow.searchKeywords)
    }

    @Test
    fun rejectWrongTitle() = runBlocking {
        val site = FakeFetcher("ciweimao", onDetail = { detail() })
        val result = AddBookController(registry(site), noLinkParser)
            .prefillFromCandidate(1, candidate("ciweimao", "1010868264", "战国魅魔"))
        assertTrue(result.failure != null)
        assertEquals("战国魅魔", result.draft.title)
    }

    @Test
    fun partialDetailDoesNotDiscardSearchFields() = runBlocking {
        val item = candidate("qidian", "1010868264").copy(author = "搜索作者", wordCount = 123, intro = "摘要")
        val fetcher = FakeFetcher("qidian", onDetail = { detail().copy(author = null, wordCount = null) })
        val outcome = AddBookController(registry(fetcher), noLinkParser).prefillFromCandidate(5, item)
        assertEquals("搜索作者", outcome.draft.author)
        assertEquals(123, outcome.draft.wordCount)
        assertEquals("简介", outcome.draft.introOfficial)
    }

    @Test
    fun 单站搜索返回候选并只查该站() = runBlocking {
        val qidian = FakeFetcher("qidian", onSearch = { listOf(candidate("qidian", "1", "诡秘之主"), candidate("qidian", "2", "诡秘续篇")) })
        val faloo = FakeFetcher("faloo", onSearch = { error("不该查飞卢") })
        val controller = AddBookController(registry(qidian, faloo), noLinkParser)

        val outcome = controller.search(AddSourceChoice.Site(1L, "qidian"), "  诡秘  ")

        assertEquals(listOf("1", "2"), outcome.candidates.map { it.siteBookId })
        assertNull(outcome.failure)
        assertEquals(listOf("诡秘"), qidian.searchKeywords)
        assertTrue(faloo.searchKeywords.isEmpty())
    }

    @Test
    fun 全部来源按起点刺猬猫飞卢顺序并查并跨站保留同id() = runBlocking {
        val calls = mutableListOf<String>()
        val qidian = FakeFetcher("qidian", onSearch = { calls += "qidian"; listOf(candidate("qidian", "1")) })
        val ciweimao = FakeFetcher("ciweimao", onSearch = { calls += "ciweimao"; listOf(candidate("ciweimao", "1")) })
        val faloo = FakeFetcher("faloo", onSearch = { calls += "faloo"; listOf(candidate("faloo", "2")) })
        val controller = AddBookController(registry(qidian, ciweimao, faloo), noLinkParser)

        val outcome = controller.search(AddSourceChoice.All, "书")

        assertEquals(listOf("qidian", "ciweimao", "faloo"), calls)
        assertEquals(
            listOf("qidian/1", "ciweimao/1", "faloo/2"),
            outcome.candidates.map { it.siteKey + "/" + it.siteBookId },
        )
        assertNull(outcome.failure)
    }

    @Test
    fun 某站没搜到不影响其它站结果() = runBlocking {
        val qidian = FakeFetcher("qidian", onSearch = { throw FetchError.Empty("书") })
        val ciweimao = FakeFetcher("ciweimao", onSearch = { listOf(candidate("ciweimao", "9")) })
        val faloo = FakeFetcher("faloo", onSearch = { throw FetchError.Empty("书") })
        val controller = AddBookController(registry(qidian, ciweimao, faloo), noLinkParser)

        val outcome = controller.search(AddSourceChoice.All, "书")

        assertEquals(listOf("9"), outcome.candidates.map { it.siteBookId })
        assertNull("有结果就不算失败", outcome.failure)
    }

    @Test
    fun 全部都没搜到给可读的无结果失败态() = runBlocking {
        val qidian = FakeFetcher("qidian", onSearch = { throw FetchError.Empty("斗罗") })
        val ciweimao = FakeFetcher("ciweimao", onSearch = { throw FetchError.Empty("斗罗") })
        val faloo = FakeFetcher("faloo", onSearch = { throw FetchError.Empty("斗罗") })
        val controller = AddBookController(registry(qidian, ciweimao, faloo), noLinkParser)

        val outcome = controller.search(AddSourceChoice.All, "斗罗")

        assertTrue(outcome.candidates.isEmpty())
        val failure = outcome.failure!!
        assertEquals(AddFailureKind.EMPTY, failure.kind)
        assertTrue(failure.message.contains("斗罗"))
        assertTrue("全部来源模式应说「全部来源」而不是「该站点」", failure.message.contains("全部来源"))
        assertFalse(failure.canRetry)
        assertTrue(failure.canChangeKeyword)
        assertTrue(failure.canFillManually)
    }

    @Test
    fun 单站超时映射成带站点名的可重试失败态() {
        val qidian = FakeFetcher("qidian", onSearch = { throw FetchError.Timeout() })
        val controller = AddBookController(registry(qidian), noLinkParser)

        val outcome = runBlocking { controller.search(AddSourceChoice.Site(1L, "qidian"), "书") }

        val failure = outcome.failure!!
        assertEquals(AddFailureKind.TIMEOUT, failure.kind)
        assertTrue(failure.message.contains("起点中文网"))
        assertTrue(failure.canRetry)
        assertTrue(failure.canFillManually)
    }

    @Test
    fun 候选详情成功时按详情预填() = runBlocking {
        val qidian = FakeFetcher("qidian", onDetail = { detail() })
        val controller = AddBookController(registry(qidian), noLinkParser)

        val outcome = controller.prefillFromCandidate(7L, candidate("qidian", "1010868264"))

        assertNull(outcome.failure)
        val draft = outcome.draft
        assertEquals("诡秘之主", draft.title)
        assertEquals("爱潜水的乌贼", draft.author)
        assertEquals("完成状态必须落成 COMPLETED", NovelStatus.COMPLETED, draft.status)
        assertEquals(4_467_700, draft.wordCount)
        assertEquals("简介", draft.introOfficial)
        assertEquals("1010868264", draft.sourceBookId)
        assertEquals(7L, draft.sourceId)
        assertFalse(draft.manualEntry)
    }

    @Test
    fun 详情失败时降级用候选字段并给出失败态() = runBlocking {
        val qidian = FakeFetcher("qidian", onDetail = { throw FetchError.Network() })
        val controller = AddBookController(registry(qidian), noLinkParser)

        val outcome = controller.prefillFromCandidate(7L, candidate("qidian", "42", title = "候选书名"))

        val failure = outcome.failure!!
        assertEquals(AddFailureKind.NETWORK, failure.kind)
        assertTrue(failure.canFillManually)
        assertEquals("候选书名", outcome.draft.title)
        assertEquals("42", outcome.draft.sourceBookId)
        assertEquals(NovelStatus.SERIALIZING, outcome.draft.status)
    }

    @Test
    fun 番茄链接解析成功时按详情预填() = runBlocking {
        val parser = FanqieLinkParser { raw ->
            assertEquals("https://fanqienovel.com/page/7075952796322761739", raw)
            detail(title = "高手下山", status = FetchStatus.SERIALIZING)
        }
        val controller = AddBookController(registry(), parser)

        val draft = controller.prefillFromLink(2L, " https://fanqienovel.com/page/7075952796322761739 ")

        assertEquals("高手下山", draft.title)
        assertEquals(NovelStatus.SERIALIZING, draft.status)
        assertEquals(2L, draft.sourceId)
        assertFalse(draft.manualEntry)
    }

    @Test
    fun 番茄链接解析失败抛出可读Parse由UI翻译() {
        val parser = FanqieLinkParser { throw FetchError.Parse("不是番茄书籍链接") }
        val controller = AddBookController(registry(), parser)

        try {
            runBlocking { controller.prefillFromLink(2L, "x") }
            fail("应当抛出 FetchError")
        } catch (expected: FetchError.Parse) {
            assertTrue(expected.message!!.isNotBlank())
        }
    }

    @Test
    fun 注册表没有该站适配器时搜索返回空且不崩() = runBlocking {
        val controller = AddBookController(registry(), noLinkParser)

        val outcome = controller.search(AddSourceChoice.Site(1L, "qidian"), "书")

        assertTrue(outcome.candidates.isEmpty())
        assertEquals(AddFailureKind.EMPTY, outcome.failure!!.kind)
    }
}
