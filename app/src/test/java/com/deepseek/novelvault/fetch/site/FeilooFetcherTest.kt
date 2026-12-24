package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.NovelStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 飞卢适配器：GBK 页面解码后由 HTTP 搜索/详情解析（假 HTTP 提供已解码的真实页面裁剪）。 */
class FeilooFetcherTest {

    @Test
    fun `搜索与详情解析成功`() = runBlocking {
        val http = FakeHttpPageClient { url, _ ->
            when {
                url.contains("/l/0/1.html") -> HttpPage(url, 200, Fixtures.read("feiloo_search.html"))
                url.contains("/1482619.html") -> HttpPage(url, 200, Fixtures.read("feiloo_page.html"))
                else -> HttpPage(url, 404, "")
            }
        }
        val fetcher = FeilooFetcher(http)
        val candidates = fetcher.search("盘点老蒋")
        assertEquals(1, candidates.size)
        assertEquals("盘点老蒋：我单挑开国战神殿？", candidates.first().title)

        val detail = fetcher.detail(
            BookCandidate(
                siteKey = "faloo",
                siteBookId = "1482619",
                url = "https://b.faloo.com/1482619.html",
                title = "综漫：我和万界天之骄女五感互通",
                author = null,
                wordCount = null,
                status = null,
                coverUrl = null,
            ),
        )
        assertEquals("综漫：我和万界天之骄女五感互通", detail.title)
        assertEquals(4_657_543, detail.wordCount)
        // 站点不暴露状态 → 显式 UNKNOWN，而不是 null 让上层猜。
        assertEquals(NovelStatus.UNKNOWN, detail.status)
        assertTrue(detail.intro!!.contains("江敛秋穿越到"))
    }
}
