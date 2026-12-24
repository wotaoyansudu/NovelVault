package com.deepseek.novelvault.fetch.webview

import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/**
 * JVM 单测用的假 PageLoader：记录调用顺序、并发峰值与取消次数，完全不碰 WebView。
 *
 * [response] 里通常 delay 一段时间来模拟页面加载；取消时 [delay] 会抛 CancellationException，
 * 这里捕获后计数并通过 [cancellationObserved] 通知测试，用来断言「取消确实中断了底层加载」。
 *
 * 同时实现 [AbandonableLoader]：抓取层卡死时队列会要求丢弃会话（t11），
 * [abandonCount] 用来断言这条兜底路径确实走通了。
 */
class FakePageLoader(
    private val response: suspend (String) -> PageResult,
) : PageLoader, AbandonableLoader {

    private val recordLock = Any()
    private val recordedLoads = mutableListOf<String>()
    private val active = AtomicInteger()
    private val peak = AtomicInteger()
    private val cancelled = AtomicInteger()
    private val abandoned = AtomicInteger()

    /** 按调用顺序记录每次 load 的 URL。 */
    val loads: List<String>
        get() = synchronized(recordLock) { recordedLoads.toList() }

    /** 观察到的最大并发（队列应该恒为 1）。 */
    val maxConcurrent: Int get() = peak.get()

    /** 底层加载被取消的次数。 */
    val cancelledLoads: Int get() = cancelled.get()

    /** 队列要求丢弃会话（[AbandonableLoader.abandon]）的次数。 */
    val abandonCount: Int get() = abandoned.get()

    /** 第一次底层加载被取消时完成，测试据此等待取消传播完成。 */
    val cancellationObserved = CompletableDeferred<Unit>()

    override suspend fun load(url: String): PageResult {
        synchronized(recordLock) { recordedLoads += url }
        val concurrent = active.incrementAndGet()
        peak.accumulateAndGet(concurrent) { current, next -> maxOf(current, next) }
        try {
            return response(url)
        } catch (cancellation: CancellationException) {
            cancelled.incrementAndGet()
            cancellationObserved.complete(Unit)
            throw cancellation
        } finally {
            active.decrementAndGet()
        }
    }

    override fun abandon() {
        abandoned.incrementAndGet()
    }
}

/**
 * 卡死的加载器：命中 [wedgedUrl] 时**忽略取消、永不返回**（模拟 t11 现场：
 * WebView 的 onPageFinished / evaluateJavascript 回调丢失，主线程还活着但底层不再吐结果）。
 *
 * 其它 URL 正常返回，用来验证「卡死一次之后队列还能继续干活」。
 */
class WedgedPageLoader(private val wedgedUrl: String) : PageLoader, AbandonableLoader {

    private val loadCount = AtomicInteger()
    private val abandoned = AtomicInteger()
    val started = CompletableDeferred<Unit>()

    val loads: Int get() = loadCount.get()
    val abandonCount: Int get() = abandoned.get()

    override suspend fun load(url: String): PageResult {
        loadCount.incrementAndGet()
        if (url != wedgedUrl) {
            return PageResult(url = url, html = "<html><body>page:$url</body></html>")
        }
        started.complete(Unit)
        // NonCancellable + awaitCancellation：连取消都不理会，只有队列的硬截止能救场。
        withContext(NonCancellable) { awaitCancellation() }
        error("永不返回")
    }

    override fun abandon() {
        abandoned.incrementAndGet()
    }
}
