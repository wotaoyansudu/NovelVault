package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.webview.FakePageLoader
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.PageResult
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 番茄适配器：详情 HTTP 优先、失败回退 WebView；搜索空结果抛 Empty。 */
class FanqieFetcherTest {

    private val detailUrl = "https://fanqienovel.com/page/7075952796322761739"
    private val candidate = com.deepseek.novelvault.fetch.model.BookCandidate(
        siteKey = "fanqie",
        siteBookId = "7075952796322761739",
        url = "https://fanqienovel.com/page/7075952796322761739",
        title = "高手下山，我有九个无敌师父！",
        author = null,
        wordCount = null,
        status = null,
        coverUrl = null,
    )

    /** 番茄对「不存在的书」返回的 404 页面（t11 实测 /page/1：通用站点首页壳，没有任何书目字段）。 */
    private val notFoundPage =
        "<!doctype html><html><head><title>小说,番茄小说网</title></head><body></body></html>"

    @Test
    fun `HTTP 详情成功时不走 WebView`() = runBlocking {
        val http = FakeHttpPageClient { _, _ ->
            HttpPage(detailUrl, 200, Fixtures.read("fanqie_page.html"))
        }
        val loader = FakePageLoader { error("HTTP 成功时不应调用 WebView") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            val detail = FanqieFetcher(queue, http).detail(candidate)

            assertEquals("高手下山，我有九个无敌师父！", detail.title)
            assertTrue(loader.loads.isEmpty())
            assertEquals(1, http.requestedUrls.size)
            assertTrue(http.requestedUrls.first().contains("/page/7075952796322761739"))
        } finally {
            queue.close()
        }
    }

    @Test
    fun `HTTP 失败时回退 WebView`() = runBlocking {
        val http = FakeHttpPageClient { _, _ -> throw IOException("boom") }
        val loader = FakePageLoader { url ->
            PageResult(url = url, html = Fixtures.read("fanqie_page.html"))
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            val detail = FanqieFetcher(queue, http).detail(candidate)

            assertEquals("小殇殇", detail.author)
            assertEquals(1, http.requestedUrls.size)
            assertEquals(1, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `搜索空结果抛 Empty`() = runBlocking {
        val http = FakeHttpPageClient { _, _ -> HttpPage("", 200, "") }
        val loader = FakePageLoader { url ->
            PageResult(url = url, html = Fixtures.read("fanqie_search.html"))
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            try {
                FanqieFetcher(queue, http).search("诡秘之主")
                fail("空结果应抛 FetchError.Empty")
            } catch (expected: FetchError.Empty) {
                assertTrue(expected.message!!.contains("诡秘之主"))
            }
        } finally {
            queue.close()
        }
    }

    @Test
    fun `HTTP 404 直接判为书不存在且不启动 WebView`() = runBlocking {
        val http = FakeHttpPageClient { _, _ -> HttpPage(detailUrl, 404, notFoundPage) }
        val loader = FakePageLoader { error("404 不应回退 WebView：那正是 t11 卡死路径") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            val startedAt = System.nanoTime()
            try {
                FanqieFetcher(queue, http).detail(candidate)
                fail("404 应抛 FetchError.Parse")
            } catch (expected: FetchError.Parse) {
                assertTrue(
                    "错误文案应说明这本书不存在：${expected.message}",
                    expected.message!!.contains("没有这本书"),
                )
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertTrue("404 应立刻收口，实际 ${elapsedMs}ms", elapsedMs < 3_000)
            assertTrue("404 不允许回退 WebView", loader.loads.isEmpty())
            assertEquals(1, http.requestedUrls.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `粘贴无效链接 404 时收口为 Parse 且不碰 WebView`() = runBlocking {
        val link = "https://fanqienovel.com/page/1"
        val http = FakeHttpPageClient { _, _ -> HttpPage(link, 404, notFoundPage) }
        val loader = FakePageLoader { error("不存在的书不应回退 WebView") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            try {
                FanqieFetcher(queue, http).parseDetailByUrl(link)
                fail("不存在的书应抛 FetchError.Parse")
            } catch (expected: FetchError.Parse) {
                assertTrue(
                    "错误文案应说明这本书不存在：${expected.message}",
                    expected.message!!.contains("没有这本书"),
                )
            }
            assertTrue(loader.loads.isEmpty())
        } finally {
            queue.close()
        }
    }

    @Test
    fun `HTTP 200 但解析不出字段时回退 WebView 仍失败则收口为 Parse`() = runBlocking {
        val http = FakeHttpPageClient { _, _ ->
            HttpPage(detailUrl, 200, "<html><body>站点风控页，没有书目字段</body></html>")
        }
        val loader = FakePageLoader { url ->
            PageResult(url = url, html = "<html><body>仍然拿不到书目字段</body></html>")
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            try {
                FanqieFetcher(queue, http).detail(candidate)
                fail("解析不出字段应抛 FetchError.Parse，而不是挂起")
            } catch (expected: FetchError.Parse) {
                // 预期路径
            }
            assertEquals("应回退 WebView 一次", 1, loader.loads.size)
            assertEquals(1, http.requestedUrls.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `详情总预算耗尽按 Timeout 收口`() = runBlocking {
        val http = FakeHttpPageClient { _, _ ->
            delay(10_000) // 可取消：模拟慢到超过 HTTP 直取上限的响应
            HttpPage(detailUrl, 200, "")
        }
        val loader = FakePageLoader {
            delay(30_000) // WebView 回退也不返回
            PageResult(url = detailUrl, html = "")
        }
        val queue = FetchQueue(loader, timeoutMillis = 30_000)
        val fetcher = FanqieFetcher(
            queue = queue,
            http = http,
            detailBudgetMillis = 3_000,
            directTimeoutMillis = 1_000,
        )
        try {
            val startedAt = System.nanoTime()
            try {
                fetcher.detail(candidate)
                fail("总预算耗尽应抛 FetchError.Timeout")
            } catch (expected: FetchError.Timeout) {
                // 预期路径
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertTrue("应在总预算内收口（≤5s），实际 ${elapsedMs}ms", elapsedMs in 900..5_000)
            assertEquals(1, loader.loads.size)
        } finally {
            queue.close()
        }
    }
}
