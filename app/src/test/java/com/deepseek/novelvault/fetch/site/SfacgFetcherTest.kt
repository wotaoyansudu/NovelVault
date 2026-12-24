package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.http.HttpPageClient
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SfacgFetcherTest {
    @Test
    fun publicBookLinksAreNormalizedAndChapterUrlsRejected() {
        val urls = mapOf(
            "https://m.qidian.com/book/123/" to "qidian",
            "https://www.ciweimao.com/book/123" to "ciweimao",
            "https://fanqienovel.com/page/123" to "fanqie",
            "https://b.faloo.com/123.html" to "faloo",
            "https://book.sfacg.com/Novel/123/" to "sfacg",
            "https://m.sfacg.com/b/123/" to "sfacg",
        )
        for ((url, key) in urls) {
            val book = requireNotNull(BookLinks.parse("分享 $url?share=abc 打开"))
            assertEquals(key, book.siteKey)
            assertEquals("123", book.siteBookId)
            assertEquals(false, book.url.contains('?'))
        }
        assertNull(BookLinks.parse("https://book.sfacg.com.example.org/Novel/123/"))
        assertNull(BookLinks.parse("https://www.qidian.com/book/123/chapter/456"))
        assertNull(BookLinks.parse("https://book.sfacg.com/Novel/123/MainIndex/"))
    }

    @Test
    fun searchAndDetailRetainAuthorCoverParagraphsAndCorrectCount() = runBlocking {
        val card = """<ul><li><img id="x_ResultList_Cover_0" src="//rs.sfacg.com/cover.jpg"></li>
            <li><strong><a id="x_ResultList_LinkInfo_0" href="/Novel/10">测试书</a></strong>
            <br>综合信息： 作者甲/2026/1/1 8:20:00<br>搜索摘要</li></ul>"""
        val details = """<h1 class="title"><span class="text">测试书<span>VIP</span></span></h1>
            <div class="text-row"><span class="text">人气：32万</span>
            <span class="text">字数：31234字[已完结]</span></div>
            <p class="introduce">第一段<br>第二段</p>"""
        val http = object : HttpPageClient {
            override suspend fun get(url: String, userAgent: String): HttpPage {
                val html = when (url) {
                    "https://s.sfacg.com/?Key=A%20B&S=1&SS=0" -> card + card
                    "https://book.sfacg.com/Novel/10/" -> details
                    else -> error(url)
                }
                return HttpPage(url, 200, html)
            }
        }
        val fetcher = SfacgFetcher(http)
        val candidate = fetcher.search("A B").single()
        assertEquals("搜索摘要", candidate.intro)
        val result = fetcher.detail(candidate)
        assertEquals("测试书", result.title)
        assertEquals("作者甲", result.author)
        assertEquals("https://rs.sfacg.com/cover.jpg", result.coverUrl)
        assertEquals("第一段\n第二段", result.intro)
        assertEquals(31234, result.wordCount)
        assertEquals(NovelStatus.FINISHED, result.status)
    }

    @Test
    fun missingPageDoesNotBecomeBook() {
        val book = requireNotNull(BookLinks.parse("https://book.sfacg.com/Novel/100/"))
        assertThrows(FetchError.Parse::class.java) { SfacgParser.detail("<h1>无法访问</h1>", book) }
    }
}
