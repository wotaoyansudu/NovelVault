package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 起点 fixture 回归：搜索页是 WebView 放行探针后的真实 DOM，详情页是 m.qidian.com 的真实 DOM。 */
class QidianFixtureTest {

    @Test
    fun jsonOnlyPageUsesMatchingBookInsteadOfBreadcrumbOrOtherBook() {
        val html = """<script type="application/ld+json">{"@graph":[
            {"@type":"BreadcrumbList","name":"首页"},
            {"@type":"Book","name":"推荐作品","url":"https://m.qidian.com/book/111111/"},
            {"@type":"Book","name":"目标作品","url":"https://m.qidian.com/book/1010868264/",
             "author":{"name":"作者甲"},"description":"简介"}
        ]}</script>"""
        val book = QidianParser.parseDetail(html, detailUrl)
        assertEquals("目标作品", book.title)
        assertEquals("作者甲", book.author)
        assertEquals("简介", book.intro)
    }

    private val detailUrl = "https://m.qidian.com/book/1010868264/"

    @Test
    fun `搜索结果解析出候选字段`() {
        val candidates = QidianParser.parseSearch(Fixtures.read("qidian_search.html"))

        assertEquals(2, candidates.size)
        val first = candidates.first()
        assertEquals("诡秘之主", first.title)
        assertEquals("爱潜水的乌贼", first.author)
        assertEquals(NovelStatus.FINISHED, first.status)
        assertEquals(4_467_700, first.wordCount)
        assertTrue(first.coverUrl!!.startsWith("https://bookcover.yuewen.com/qdbimg/349573/1010868264/"))
        assertEquals("1010868264", first.siteBookId)
        assertEquals("https://m.qidian.com/book/1010868264/", first.url)
    }

    @Test
    fun `详情页从 DOM 与 ld+json 解析出元数据`() {
        val html = Fixtures.read("qidian_page.html")
        val detail = QidianParser.parseDetail(html, detailUrl)

        assertTrue("详情页应被识别为已放行", QidianParser.looksLikeDetail(html))
        assertEquals("诡秘之主", detail.title)
        assertEquals("爱潜水的乌贼", detail.author)
        assertEquals(NovelStatus.FINISHED, detail.status)
        assertEquals(4_467_700, detail.wordCount)
        assertTrue(detail.intro!!.startsWith("诡秘之主动画特别篇"))
        assertTrue(detail.coverUrl!!.contains("bookcover.yuewen.com/qdbimg/349573/1010868264"))
        assertEquals("1010868264", detail.siteBookId)
        assertEquals(detailUrl, detail.url)
    }

    @Test
    fun 简介无标签残留且起点该页本身一段() {
        val detail = QidianParser.parseDetail(Fixtures.read("qidian_page.html"), detailUrl)
        val intro = detail.intro!!

        assertTrue(intro.startsWith("诡秘之主动画特别篇"))
        assertTrue("应以句末标点收尾", intro.endsWith("。"))
        assertFalse("不得有 HTML 标签残留", intro.contains("<"))
        assertFalse("不得有实体残留", intro.contains("&amp;") || intro.contains("&nbsp;") || intro.contains("&quot;"))
        assertEquals("起点该页简介本身是一整段，规范化后不应凭空切段", 1, intro.lines().count { it.isNotBlank() })
    }

    @Test
    fun 长JSON描述无换行时按句补段落() {
        val sentence = "蒸汽与机械的浪潮中，谁能触及非凡。"
        val longDescription = sentence.repeat(12) // 240 字，超过兜底阈值
        val html = "<html><head><script type=\"application/ld+json\">" +
            "{\"@type\":\"Book\",\"name\":\"长简介测试\",\"description\":\"" + longDescription + "\"}" +
            "</script></head><body>" +
            "<h1 class=\"detail__header-detail__title\">长简介测试</h1>" +
            "<p class=\"detail__header-detail__line\">连载</p>" +
            "</body></html>"

        val detail = QidianParser.parseDetail(html, "https://m.qidian.com/book/1010868264/")

        val intro = detail.intro!!
        assertTrue("长段应按句切出多段", intro.lines().count { it.isNotBlank() } >= 2)
        assertFalse(intro.contains("<"))
    }

    @Test
    fun `探针空页不会被误判为详情页`() {
        assertEquals(false, QidianParser.looksLikeDetail("<html><script src=\"/probe.js\"></script></html>"))
        assertEquals(emptyList<Any>(), QidianParser.parseSearch(""))
    }

    @Test
    fun JSON描述里的换行保留为段落() {
        // 站点把多段简介塞进 JSON 字符串时，\\n 是转义序列；反转义后段落边界必须还在。
        val html = "<html><head><script type=\"application/ld+json\">" +
            "{\"@type\":\"Book\",\"name\":\"多段简介\",\"description\":\"第一段在第一行。\\n第二段在第二行。\\n第三段。\"}" +
            "</script></head><body>" +
            "<h1 class=\"detail__header-detail__title\">多段简介</h1>" +
            "</body></html>"

        val detail = QidianParser.parseDetail(html, "https://m.qidian.com/book/1010868264/")

        assertEquals(
            listOf("第一段在第一行。", "第二段在第二行。", "第三段。"),
            detail.intro!!.lines().filter { it.isNotBlank() },
        )
    }
}
