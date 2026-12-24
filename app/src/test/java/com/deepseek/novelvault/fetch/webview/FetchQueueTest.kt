package com.deepseek.novelvault.fetch.webview

import com.deepseek.novelvault.fetch.model.FetchError
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * FetchQueue 的纯 JVM 单测（不启动 WebView）：
 * 顺序、并发上限、取消、超时、反爬重试、错误归一化、关闭行为。
 */
class FetchQueueTest {

    private fun normal(url: String): PageResult =
        PageResult(url = url, html = "<html><body>page:$url</body></html>")

    /** 起点式 202 空壳：PageProbe 会判为挑战页。 */
    private fun challengeShell(url: String): PageResult =
        PageResult(url = url, html = "", statusCode = 202)

    private suspend fun awaitTrue(timeoutMillis: Long = 3_000, condition: () -> Boolean): Boolean =
        withTimeoutOrNull(timeoutMillis) {
            while (!condition()) delay(5)
            true
        } ?: false

    @Test
    fun `依次提交的请求按先进先出执行`() = runBlocking {
        val loader = FakePageLoader { url ->
            delay(40)
            normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 10)
        try {
            // 用不同延迟制造确定的入队顺序：0 先入队并占用 worker，1、2 排队。
            val jobs = listOf(0L, 80L, 160L).mapIndexed { index, wait ->
                launch {
                    delay(wait)
                    queue.submit("https://example.com/$index")
                }
            }
            jobs.joinAll()

            assertEquals(
                listOf(
                    "https://example.com/0",
                    "https://example.com/1",
                    "https://example.com/2",
                ),
                loader.loads,
            )
        } finally {
            queue.close()
        }
    }

    @Test
    fun `并发上限为 1`() = runBlocking {
        val loader = FakePageLoader { url ->
            delay(60)
            normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            val jobs = (1..4).map { index ->
                launch { queue.submit("https://example.com/$index") }
            }
            jobs.joinAll()

            assertEquals("队列必须串行执行，不允许并发压站", 1, loader.maxConcurrent)
            assertEquals(4, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `调用方取消会中断正在执行的加载且队列继续可用`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val loader = FakePageLoader { url ->
            if (url.endsWith("/slow")) {
                started.complete(Unit)
                delay(30_000)
            }
            normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 60_000)
        try {
            val slowJob = launch { queue.submit("https://example.com/slow") }
            started.await()

            slowJob.cancel()
            slowJob.join()

            assertTrue(
                "取消应传播到 PageLoader（生产实现据此 stopLoading）",
                awaitTrue { loader.cancelledLoads >= 1 },
            )
            // 队列继续处理后续请求。
            val next = queue.submit("https://example.com/next")
            assertTrue(next.html.contains("https://example.com/next"))
            assertEquals(0, queue.pendingCount)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `cancelAll 取消排队与执行中的请求且队列保持可用`() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val loader = FakePageLoader { url ->
            if (url.endsWith("/one")) {
                firstStarted.complete(Unit)
                delay(30_000)
            }
            normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 60_000)
        try {
            val failures = mutableListOf<Throwable>()
            val jobs = listOf("one", "two").map { name ->
                launch {
                    try {
                        queue.submit("https://example.com/$name")
                    } catch (failure: Throwable) {
                        synchronized(failures) { failures += failure }
                    }
                }
            }
            firstStarted.await()
            // 等第二个请求也进队列（第一个正在执行，worker 还没轮到它）。
            assertTrue("两个请求都应已在队列中", awaitTrue { queue.pendingCount == 2 })

            queue.cancelAll()
            jobs.joinAll()

            assertEquals(2, failures.size)
            assertTrue(
                "cancelAll 应以 CancellationException 结束请求，实际：$failures",
                failures.all { it is CancellationException },
            )

            // 队列没被关闭：还能继续抓。
            val next = queue.submit("https://example.com/three")
            assertTrue(next.html.contains("https://example.com/three"))
        } finally {
            queue.close()
        }
    }

    @Test
    fun `加载超时触发 Timeout 错误`() = runBlocking {
        val loader = FakePageLoader { url ->
            delay(30_000)
            normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 150, retryDelayMillis = 10)
        try {
            val startedAt = System.nanoTime()
            var caught: FetchError.Timeout? = null
            try {
                queue.submit("https://example.com/slow")
                fail("超时后不应正常返回")
            } catch (timeout: FetchError.Timeout) {
                caught = timeout
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertTrue("应抛出 FetchError.Timeout", caught != null)
            assertTrue("超时应约 150ms 触发，实际 ${elapsedMs}ms", elapsedMs in 100..3_000)
            assertTrue(
                "超时后底层加载应被中断",
                awaitTrue { loader.cancelledLoads >= 1 },
            )
        } finally {
            queue.close()
        }
    }

    @Test
    fun `反爬挑战页等待后重试一次并成功`() = runBlocking {
        val attempts = AtomicInteger()
        val loader = FakePageLoader { url ->
            if (attempts.incrementAndGet() == 1) challengeShell(url) else normal(url)
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 40)
        try {
            val startedAt = System.nanoTime()
            val page = queue.submit("https://www.qidian.com/so/测试.html")
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertEquals("应恰好加载两次（首次 + 重试一次）", 2, loader.loads.size)
            assertEquals("二次加载结果应返回给调用方", 2, attempts.get())
            assertTrue(page.html.contains("page:https://www.qidian.com/so/测试.html"))
            assertTrue("重试前应等待 retryDelayMillis，实际 ${elapsedMs}ms", elapsedMs >= 30)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `重试一次仍是挑战页则抛 Blocked 且不再重试`() = runBlocking {
        val loader = FakePageLoader { url -> challengeShell(url) }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 20)
        try {
            try {
                queue.submit("https://www.qidian.com/so/测试.html")
                fail("挑战页重试后仍失败，应抛 Blocked")
            } catch (blocked: FetchError.Blocked) {
                // 预期路径
            }
            assertEquals("只允许重试一次", 2, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `Cloudflare 挑战页同样会等待后重试一次`() = runBlocking {
        val attempts = AtomicInteger()
        val loader = FakePageLoader { url ->
            if (attempts.incrementAndGet() == 1) {
                PageResult(
                    url = url,
                    html = "<html><body><div id=\"cf-challenge\">checking your browser</div></body></html>",
                )
            } else {
                normal(url)
            }
        }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 20)
        try {
            val page = queue.submit("https://fanqienovel.com/search/测试")
            assertEquals(2, loader.loads.size)
            assertTrue(page.html.contains("page:https://fanqienovel.com/search/测试"))
        } finally {
            queue.close()
        }
    }

    @Test
    fun `正常页面不重试`() = runBlocking {
        val loader = FakePageLoader { url -> normal(url) }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 20)
        try {
            queue.submit("https://example.com/search?q=测试")
            assertEquals(1, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `空页面但没有反爬特征时原样返回不重试`() = runBlocking {
        val loader = FakePageLoader { url -> PageResult(url = url, html = "   ") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000, retryDelayMillis = 20)
        try {
            val page = queue.submit("https://example.com/empty")
            assertTrue(page.isEmpty)
            assertEquals("空页面但无特征不应重试（交给站点适配器判 Empty/Parse）", 1, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `底层 IO 异常归一化为 Network`() = runBlocking {
        val loader = FakePageLoader { throw IOException("connection reset") }
        val queue = FetchQueue(loader, timeoutMillis = 5_000)
        try {
            try {
                queue.submit("https://example.com/io")
                fail("IO 异常应被归一化成 FetchError.Network")
            } catch (network: FetchError.Network) {
                // 预期路径
            }
            assertEquals(1, loader.loads.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun `关闭后拒绝新请求`() {
        val queue = FetchQueue(FakePageLoader { url -> normal(url) })
        queue.close()

        try {
            runBlocking { queue.submit("https://example.com/closed") }
            fail("关闭后的队列不应接受新请求")
        } catch (closed: IllegalStateException) {
            assertTrue(closed.message!!.contains("已关闭"))
        }
    }

    @Test
    fun `底层卡死时按整条请求的硬截止收口并丢弃会话`() = runBlocking {
        val wedgedUrl = "https://example.com/wedged"
        val loader = WedgedPageLoader(wedgedUrl)
        val queue = FetchQueue(loader, timeoutMillis = 100, retryDelayMillis = 10)
        try {
            val startedAt = System.nanoTime()
            var caught: FetchError.Timeout? = null
            try {
                queue.submit(
                    FetchRequest(wedgedUrl, timeoutMillis = 100, totalTimeoutMillis = 600),
                )
                fail("底层卡死也必须给出结果，不能无限等")
            } catch (timeout: FetchError.Timeout) {
                caught = timeout
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertTrue("应抛 FetchError.Timeout", caught != null)
            assertTrue("硬截止应约 600ms 收口，实际 ${elapsedMs}ms", elapsedMs in 400..4_000)
            assertTrue(
                "到点应丢弃卡死的会话（下一次抓取重新建 WebView）",
                awaitTrue { loader.abandonCount >= 1 },
            )

            // 队列必须继续可用：一次卡死不能让它永远停摆。
            val next = queue.submit("https://example.com/fine")
            assertTrue(next.html.contains("https://example.com/fine"))
        } finally {
            queue.close()
        }
    }

    @Test
    fun `整条请求的硬截止默认值覆盖单次超时并校验参数`() {
        val request = FetchRequest("https://example.com/x", timeoutMillis = 1_000)
        assertEquals(1_000L + FetchRequest.TOTAL_GRACE_MS, request.totalTimeoutMillis)

        try {
            FetchRequest("https://example.com/x", timeoutMillis = 1_000, totalTimeoutMillis = 500)
            fail("总截止不能小于单次加载超时")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("不能小于"))
        }
    }

    @Test
    fun `默认超时 20s 且起点为 25s`() {
        assertEquals(20_000L, FetchRequest("https://example.com").timeoutMillis)
        assertEquals(25_000L, FetchRequest.QIDIAN_TIMEOUT_MS)
        assertEquals(
            FetchRequest.QIDIAN_TIMEOUT_MS,
            FetchRequest("https://www.qidian.com/so/x.html", timeoutMillis = FetchRequest.QIDIAN_TIMEOUT_MS).timeoutMillis,
        )
        assertEquals(2_000L, FetchQueue.DEFAULT_RETRY_DELAY_MS)
    }
}