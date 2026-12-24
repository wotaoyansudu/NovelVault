package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 刺猬猫 fixture 回归：搜索页与详情页都来自 2026-11 的真实 HTTP 200 响应裁剪。 */
class CiweimaoFixtureTest {

    private val detailUrl = "https://www.ciweimao.com/book/100509717"

    @Test
    fun `搜索页解析出候选字段`() {
        val candidates = CiweimaoParser.parseSearch(Fixtures.read("ciweimao_search.html"))

        assertEquals(3, candidates.size)
        val first = candidates.first()
        assertEquals("我的格斗仪怎么有点奇怪？", first.title)
        assertEquals("蓝夜", first.author)
        assertEquals(161_052, first.wordCount)
        assertTrue(first.coverUrl!!.startsWith("https://e1.kuangxiangit.com/"))
        assertEquals("100509717", first.siteBookId)
        assertEquals("https://www.ciweimao.com/book/100509717", first.url)
    }

    @Test
    fun `详情页解析出书名作者状态字数简介封面`() {
        val detail = CiweimaoParser.parseDetail(Fixtures.read("ciweimao_page.html"), detailUrl)

        assertEquals("我的格斗仪怎么有点奇怪？", detail.title)
        assertEquals("蓝夜", detail.author)
        assertEquals(NovelStatus.SERIALIZING, detail.status)
        assertEquals(161_052, detail.wordCount)
        assertTrue(detail.intro!!.contains("南翔因为意外被卷入了雷奥尼克斯格斗中"))
        assertTrue(detail.coverUrl!!.startsWith("https://e1.kuangxiangit.com/"))
        assertEquals("100509717", detail.siteBookId)
        assertEquals(detailUrl, detail.url)
    }

    @Test
    fun `搜索页没有结果时返回空列表`() {
        assertEquals(emptyList<Any>(), CiweimaoParser.parseSearch("<html><body>无结果</body></html>"))
    }

    @Test
    fun 简介的p与br混排都保留换行() {
        val detail = CiweimaoParser.parseDetail(Fixtures.read("ciweimao_page.html"), detailUrl)
        val intro = detail.intro!!
        val lines = intro.lines().filter { it.isNotBlank() }

        assertTrue("刺猬猫简介原有多行，实际 " + lines.size, lines.size >= 2)
        assertTrue(intro.contains("南翔因为意外被卷入了雷奥尼克斯格斗中"))
        assertTrue("actual=[" + intro + "]", intro.contains("其他的雷奥尼克斯们纷纷晒出了自己的初始怪兽"))
        assertTrue("首行应是征文活动段落", lines.first().contains("2026征文活动"))
        assertFalse(intro.contains("<"))
        assertFalse(intro.contains("&nbsp;") || intro.contains("&amp;"))
    }

    @Test
    fun 简介实体反转义且标签清干净() {
        val html = "<html><body><h1 class=\"title\">测试书</h1>" +
            "<div class=\"book-desc\">甲&amp;乙&nbsp;丙<span>丁</span><br>戊</div></body></html>"

        val detail = CiweimaoParser.parseDetail(html, detailUrl)

        val intro = detail.intro!!
        assertTrue(intro.contains("甲&乙 丙丁"))
        assertTrue(intro.contains("戊"))
        assertFalse(intro.contains("<span>"))
        assertEquals(listOf("甲&乙 丙丁", "戊"), intro.lines().filter { it.isNotBlank() })
    }
}
