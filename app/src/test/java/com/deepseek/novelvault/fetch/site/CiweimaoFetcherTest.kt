package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.webview.FakePageLoader
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.PageResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 刺猬猫适配器：HTTP 搜索/详情；站点拦截（403/429/503）映射为 Blocked。 */
class CiweimaoFetcherTest {
    @Test
    fun verificationPageIsNotAnEmptySearch() {
        val html = "<html><title>验证码 - 刺猬猫</title></html>"
        org.junit.Assert.assertThrows(FetchError.Blocked::class.java) { CiweimaoParser.parseSearch(html) }
        org.junit.Assert.assertThrows(FetchError.Blocked::class.java) {
            CiweimaoParser.parseDetail(html, "https://www.ciweimao.com/book/100509717")
        }
    }


    @Test
    fun `搜索与详情都走 HTTP 并解析成功`() = runBlocking {
        val http = FakeHttpPageClient { url, _ ->
            when {
                url.contains("get-search-book-list") -> HttpPage(url, 200, Fixtures.read("ciweimao_search.html"))
                url.contains("/book/100509717") -> HttpPage(url, 200, Fixtures.read("ciweimao_page.html"))
                else -> HttpPage(url, 404, "")
            }
        }
        val fetcher = CiweimaoFetcher(http)
        val candidates = fetcher.search("格斗仪")
        assertEquals(1, candidates.size)
        assertTrue(http.requestedUrls.single().endsWith("/全部/%E6%A0%BC%E6%96%97%E4%BB%AA/1"))
        assertEquals("100509717", candidates.single().siteBookId)

        val detail = fetcher.detail(candidates.first())
        assertEquals("我的格斗仪怎么有点奇怪？", detail.title)
        assertEquals(161_052, detail.wordCount)
    }

    @Test
    fun `HTTP 403 映射为 Blocked`() = runBlocking {
        val http = FakeHttpPageClient { url, _ -> HttpPage(url, 403, "") }
        try {
            CiweimaoFetcher(http).search("诡秘之主")
            fail("403 应抛 FetchError.Blocked")
        } catch (expected: FetchError.Blocked) {
            assertTrue(expected.message!!.isNotEmpty())
        }
    }

    @Test
    fun `detail 对候选使用站点 id 拼详情地址`() = runBlocking {
        var requested: String? = null
        val http = FakeHttpPageClient { url, _ ->
            requested = url
            HttpPage(url, 200, Fixtures.read("ciweimao_page.html"))
        }
        val candidate = BookCandidate(
            siteKey = "ciweimao",
            siteBookId = "100509717",
            url = "https://www.ciweimao.com/book/100509717",
            title = "x", author = null, wordCount = null, status = null, coverUrl = null,
        )
        CiweimaoFetcher(http).detail(candidate)
        assertEquals("https://www.ciweimao.com/book/100509717", requested)
    }
}
