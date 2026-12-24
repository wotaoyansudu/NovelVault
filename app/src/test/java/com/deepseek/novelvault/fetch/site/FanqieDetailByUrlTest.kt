package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus
import com.deepseek.novelvault.fetch.webview.FakePageLoader
import com.deepseek.novelvault.fetch.webview.FetchQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * M5.3：番茄「粘贴链接解析」入口。
 * 详情页面数据来自真实 HTTP 200 页面裁剪（fanqie_page.html），只替换网络层为假实现。
 */
class FanqieDetailByUrlTest {

    private val bookId = "7075952796322761739"
    private val canonicalUrl = "https://fanqienovel.com/page/" + bookId

    private fun fakeHttp(requested: MutableList<String>): FakeHttpPageClient =
        FakeHttpPageClient { url, _ ->
            requested += url
            HttpPage(url, 200, Fixtures.read("fanqie_page.html"))
        }

    private fun <T> withFetcher(block: suspend (FanqieFetcher, MutableList<String>) -> T): T =
        runBlocking {
            val requested = mutableListOf<String>()
            val queue = FetchQueue(
                FakePageLoader { error("链接解析成功时不应回退 WebView") },
                timeoutMillis = 5_000,
            )
            try {
                block(FanqieFetcher(queue, fakeHttp(requested)), requested)
            } finally {
                queue.close()
            }
        }

    @Test
    fun `六种链接变体与纯 id 都解析到同一本书`() = withFetcher { fetcher, requested ->
        val variants = listOf(
            "https://fanqienovel.com/page/" + bookId,
            "https://fanqienovel.com/page/" + bookId + "/",
            "https://fanqienovel.com/page/" + bookId + "?share_token=abc&utm_source=app_share",
            "https://www.fanqienovel.com/page/" + bookId + "/?enter_from=share&from=app",
            "HTTPS://FANQIENOVEL.COM/page/" + bookId + "?foo=bar",
            "https://m.fanqienovel.com/page/" + bookId + "?from=app_share",
            bookId,
            "   https://fanqienovel.com/page/" + bookId + "   ",
            "《高手下山，我有九个无敌师父！》 https://fanqienovel.com/page/" + bookId + "?share=1 复制打开",
        )

        for (variant in variants) {
            requested.clear()
            val detail = fetcher.parseDetailByUrl(variant)

            assertEquals("应解析到同一本书：" + variant, bookId, detail.siteBookId)
            assertEquals("高手下山，我有九个无敌师父！", detail.title)
            assertEquals("小殇殇", detail.author)
            assertEquals(10_916_000, detail.wordCount)
            assertEquals(NovelStatus.SERIALIZING, detail.status)
            assertTrue(detail.intro!!.contains("七年前，家族被灭"))
            assertEquals("每次解析都应请求规范化的详情地址", listOf(canonicalUrl), requested.toList())
        }
    }

    @Test
    fun `非法或非番茄链接给可读 Parse 且不发请求`() = withFetcher { fetcher, requested ->
        val invalidInputs = listOf(
            "",
            "   ",
            "不是链接",
            "https://example.com/page/" + bookId,
            "https://fanqienovel.com/book/" + bookId,
            "https://fanqienovel.com/",
            "https://fanqienovel.com/page/abc",
            "ftp://fanqienovel.com/page/" + bookId,
        )

        for (input in invalidInputs) {
            try {
                fetcher.parseDetailByUrl(input)
                fail("应抛出可读的 FetchError.Parse：" + input)
            } catch (expected: FetchError.Parse) {
                assertTrue(
                    "错误文案应说明这不是番茄书籍链接，实际：" + expected.message,
                    expected.message!!.contains("番茄书籍链接"),
                )
            }
        }
        assertTrue("非法输入不应发起任何网络请求", requested.isEmpty())
    }
}
