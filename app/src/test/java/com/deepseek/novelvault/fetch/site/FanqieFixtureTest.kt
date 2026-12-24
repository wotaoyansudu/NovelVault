package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 番茄 fixture 回归：fixture 来自 2026-11 真实响应裁剪
 * （搜索页为 WebView 渲染后的空结果 DOM，详情页为 HTTP 200 的服务端渲染 HTML）。
 */
class FanqieFixtureTest {

    @Test
    fun desktopAndMobileLayoutShareTheSameFields() {
        val html = """<div class="page-header-info"><img class="book-cover-img" src="//img.test/a.jpg"></div>
            <div class="info-name"><h1>新布局</h1></div>
            <div class="author-info"><span class="author-name-text">作者乙</span></div>
            <span class="info-label-yellow">连载中</span>
            <div class="info-count-word"><span>12.5</span><span>万字</span></div>
            <div class="page-abstract-content"><p>第一段</p><p>第二段</p></div>"""
        val detail = FanqieParser.parseDetail(html, detailUrl)
        assertEquals("新布局", detail.title)
        assertEquals("作者乙", detail.author)
        assertEquals("https://img.test/a.jpg", detail.coverUrl)
        assertEquals(125000, detail.wordCount)
        assertEquals(NovelStatus.SERIALIZING, detail.status)
        assertEquals(listOf("第一段", "第二段"), detail.intro!!.lines().filter { it.isNotBlank() })
    }

    private val detailUrl = "https://fanqienovel.com/page/7075952796322761739"

    @Test
    fun `详情页解析出书名作者字数状态封面简介与书籍 id`() {
        val detail = FanqieParser.parseDetail(Fixtures.read("fanqie_page.html"), detailUrl)

        assertEquals("高手下山，我有九个无敌师父！", detail.title)
        assertEquals("小殇殇", detail.author)
        assertEquals(10_916_000, detail.wordCount)
        assertEquals(NovelStatus.SERIALIZING, detail.status)
        assertTrue(detail.intro!!.contains("七年前，家族被灭"))
        assertTrue(
            detail.coverUrl!!.startsWith(
                "https://p9-novel-sign.byteimg.com/novel-pic/p2o4c69cd63f89f92a8c9a8bc32c4da0d9b",
            ),
        )
        assertEquals("7075952796322761739", detail.siteBookId)
        assertEquals(detailUrl, detail.url)
    }

    @Test
    fun `搜索页空结果不误判为候选`() {
        val html = Fixtures.read("fanqie_search.html")
        assertTrue(html.contains("没有搜索到相关结果"))
        assertEquals(emptyList<Any>(), FanqieParser.parseSearch(html))
    }

    @Test
    fun `空 HTML 视作没有候选而不是崩溃`() {
        assertEquals(emptyList<Any>(), FanqieParser.parseSearch(""))
        assertEquals(emptyList<Any>(), FanqieParser.parseSearch("   "))
    }

    @Test
    fun `详情页缺少标题时报 Parse`() {
        try {
            FanqieParser.parseDetail("<html><body>没有书名</body></html>", detailUrl)
            fail("应当抛出 FetchError.Parse")
        } catch (expected: FetchError.Parse) {
            assertTrue(expected.message!!.isNotEmpty())
        }
    }

    @Test
    fun 简介保留原文换行而不是压成一段() {
        val detail = FanqieParser.parseDetail(Fixtures.read("fanqie_page.html"), detailUrl)
        val intro = detail.intro!!

        assertTrue("番茄简介原文有多行，应保留换行", intro.lines().count { it.isNotBlank() } >= 2)
        assertTrue("actual=[" + intro + "]", intro.contains("七年前，家族被灭"))
        assertTrue("actual=[" + intro + "]", intro.contains("新书《师弟，求求你饶了我吧！》"))
        assertFalse("不得有 HTML 标签残留，actual=[" + intro + "]", intro.contains("<"))
        assertFalse("不得有实体残留", intro.contains("&nbsp;") || intro.contains("&amp;"))
        assertEquals("首尾不应有空白", intro.trim(), intro)
    }

    @Test
    fun 简介里的br标签转成换行() {
        val html = "<html><body><h1 class=\"info-name\">测试书</h1>" +
            "<div class=\"abstract-content-text\">第一行<br>第二行<br/>第三行</div></body></html>"

        val detail = FanqieParser.parseDetail(html, detailUrl)

        assertEquals(
            listOf("第一行", "第二行", "第三行"),
            detail.intro!!.lines().filter { it.isNotBlank() },
        )
    }
}
