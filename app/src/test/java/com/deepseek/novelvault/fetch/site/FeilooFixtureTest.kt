package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 飞卢 fixture 回归：GBK 页面经 HttpPageClient 解码后裁剪为 UTF-8 存盘。 */
class FeilooFixtureTest {

    private val detailUrl = "https://b.faloo.com/1482619.html"

    @Test
    fun `搜索页解析出候选字段`() {
        val candidates = FeilooParser.parseSearch(Fixtures.read("feiloo_search.html"))

        assertEquals(3, candidates.size)
        val first = candidates.first()
        assertEquals("盘点老蒋：我单挑开国战神殿？", first.title)
        assertEquals("铁板金针菇", first.author)
        assertTrue(first.coverUrl!!.startsWith("http://img.faloo.com/Novel/332x470/"))
        // 站点不提供状态：候选也显式标记未知，不默认成连载。
        assertEquals(NovelStatus.UNKNOWN, first.status)
        assertEquals("1545334", first.siteBookId)
        assertEquals("https://b.faloo.com/1545334.html", first.url)
    }

    @Test
    fun `详情页解析出书名作者字数简介封面`() {
        val detail = FeilooParser.parseDetail(Fixtures.read("feiloo_page.html"), detailUrl)

        assertEquals("综漫：我和万界天之骄女五感互通", detail.title)
        assertEquals("八云一家", detail.author)
        assertEquals(4_657_543, detail.wordCount)
        assertTrue(detail.intro!!.contains("江敛秋穿越到"))
        assertTrue(!detail.intro!!.contains("飞卢小说网提醒您"))
        assertTrue(detail.coverUrl!!.startsWith("http://img.faloo.com/Novel/498x705/"))
        assertEquals("1482619", detail.siteBookId)
        // 站点详情页不暴露连载/完结状态：显式 UNKNOWN（落库 2），不臆测。
        assertEquals(NovelStatus.UNKNOWN, detail.status)
    }

    @Test
    fun `详情页缺少书名时报 Parse`() {
        try {
            FeilooParser.parseDetail("<html><body>空页</body></html>", detailUrl)
            fail("应当抛出 FetchError.Parse")
        } catch (expected: FetchError.Parse) {
            assertTrue(expected.message!!.isNotEmpty())
        }
    }

    @Test
    fun 简介逐段保留且过滤免责声明() {
        val detail = FeilooParser.parseDetail(Fixtures.read("feiloo_page.html"), detailUrl)
        val intro = detail.intro!!
        val lines = intro.lines().filter { it.isNotBlank() }

        assertTrue("飞卢简介有多个 <p>，段落数应 >= 5，实际 " + lines.size, lines.size >= 5)
        assertTrue(intro.contains("江敛秋穿越到一个看似正常但实则克系元素拉满的日常漫世界"))
        assertTrue("另一段应独立成行", intro.contains("虽然身体倒退回婴儿状态"))
        assertFalse("免责声明应被过滤", intro.contains("飞卢小说网提醒您"))
        assertFalse("不得有 HTML 标签残留", intro.contains("<"))
        assertEquals(intro.trim(), intro)
    }

    @Test
    fun 段内br也转成换行() {
        val html = "<html><body><h1 id=\"novelName\">测试书</h1>" +
            "<div class=\"T-L-T-C-Box1\"><p>第一段<br>第二行</p><p>第二段</p></div></body></html>"

        val detail = FeilooParser.parseDetail(html, "https://b.faloo.com/123456.html")

        assertEquals(
            listOf("第一段", "第二行", "第二段"),
            detail.intro!!.lines().filter { it.isNotBlank() },
        )
    }
}
