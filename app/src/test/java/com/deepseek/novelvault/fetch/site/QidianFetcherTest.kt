package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.webview.FakePageLoader
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.PageResult
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** 起点适配器的「空 DOM 显式重试」行为（t9 遗留问题，t14 修复）。 */
class QidianFetcherTest {

    @Test
    fun `空 DOM 会显式重试一次并返回候选`() = runBlocking {
        val attempts = AtomicInteger()
        val loader = FakePageLoader { url ->
            if (attempts.incrementAndGet() == 1) {
                PageResult(url = url, html = "")
            } else {
                PageResult(url = url, html = Fixtures.read("qidian_search.html"))
            }
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            val candidates = QidianFetcher(queue).search("诡秘之主")

            assertEquals(2, candidates.size)
            assertEquals("应恰好加载两次（首次空 DOM + 显式重试）", 2, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `非空 DOM 不额外重试`() = runBlocking {
        val loader = FakePageLoader { url ->
            PageResult(url = url, html = Fixtures.read("qidian_search.html"))
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            QidianFetcher(queue).search("诡秘之主")
            assertEquals(1, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `两次都空 DOM 抛 Blocked`() = runBlocking {
        val loader = FakePageLoader { url -> PageResult(url = url, html = "") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            try {
                QidianFetcher(queue).search("诡秘之主")
                fail("两次空 DOM 应抛 Blocked")
            } catch (expected: FetchError.Blocked) {
                assertEquals(2, loader.loads.size)
            }
        } finally {
            queue.close()
        }
    }
}
