package com.deepseek.novelvault.fetch.webview

import com.deepseek.novelvault.fetch.model.FetchError
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 抓取队列：全局并发 1、先进先出（docs/02 §3.2 / §7）。
 *
 * 职责：
 * - **串行化**：同一时间只允许一个页面加载，避免并发压站，也保证 WebView 只有一个使用者；
 * - **超时**：每个请求单独计时（默认 20s，起点 25s），超时抛 [FetchError.Timeout]；
 * - **硬截止（t11）**：每条请求还有 [FetchRequest.totalTimeoutMillis] 的总预算。单次超时靠“取消”
 *   生效，底层不配合取消时（WebView 回调丢失 / 主线程排队）队列 worker 会一直 join；
 *   总预算到点直接给调用方 [FetchError.Timeout]，并要求 [AbandonableLoader] 丢弃卡死的会话，
 *   保证**任何一道抓取路径都能在有限时间内收口**（docs/02 §3.2、FR-ADD 的失败态要求）；
 * - **取消**：调用方协程被取消（用户返回）会取消排队中/执行中的请求，并中断底层加载；
 *   [cancelAll] 供「用户返回」时一次性取消；
 * - **反爬重试**：页面命中 [PageProbe] 的挑战特征时等待 [retryDelayMillis]（默认 2s）再加载一次；
 *   仍失败抛 [FetchError.Blocked]；
 * - **错误归一化**：IOException → [FetchError.Network]，其余未知失败也按 Network 处理（可重试）。
 *
 * 线程模型：队列本身跑在 [dispatcher]（默认 Dispatchers.Default）上；
 * WebView 的主线程约束由 [PageLoader] 的实现（[WebViewHost]）负责，队列不感知 Android 线程。
 *
 * 用完必须 [close]，否则内部 worker 协程会一直存活。
 */
class FetchQueue(
    private val loader: PageLoader,
    private val probe: PageProbe = PageProbe(),
    private val timeoutMillis: Long = FetchRequest.DEFAULT_TIMEOUT_MS,
    private val retryDelayMillis: Long = DEFAULT_RETRY_DELAY_MS,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val requests = Channel<QueuedFetch>(Channel.UNLIMITED)
    private val lock = Any()
    private val live = LinkedHashSet<QueuedFetch>()

    @Volatile
    private var closed = false

    init {
        // 常驻 worker：串行消费请求，保证并发 1 与 FIFO。
        scope.launch { runLoop() }
    }

    /** 排队中 + 执行中的请求数；UI 可据此显示「正在抓取」。 */
    val pendingCount: Int
        get() = synchronized(lock) { live.size }

    /** 提交一个 URL；[timeoutMillis] 不传时用队列默认值。 */
    suspend fun submit(url: String, timeoutMillis: Long = this.timeoutMillis): PageResult =
        submit(FetchRequest(url = url, timeoutMillis = timeoutMillis))

    /**
     * 提交请求并挂起等待结果（FIFO）。
     *
     * 调用方协程取消时，本次请求会被取消（排队中直接丢弃、执行中中断底层加载），
     * 并原样抛出 [CancellationException]，不包装成 [FetchError]。
     */
    suspend fun submit(request: FetchRequest): PageResult {
        check(!closed) { "FetchQueue 已关闭" }
        val queued = QueuedFetch(request)
        synchronized(lock) { live += queued }
        try {
            requests.send(queued)
            return queued.result.await()
        } catch (cancellation: CancellationException) {
            // 调用方被取消：把取消传递到任务本身（worker 会据此跳过或中断执行）。
            queued.result.cancel(cancellation)
            throw cancellation
        } finally {
            synchronized(lock) { live -= queued }
        }
    }

    /**
     * 取消当前全部排队中与执行中的请求（用户按返回时调用）。
     *
     * 队列本身保持可用：取消后可以继续提交新请求。
     */
    fun cancelAll() {
        // 先从待执行集合中整体移除，防止取消首项唤醒 worker 时，下一项已开始加载。
        val snapshot = synchronized(lock) { live.toList().also { live.clear() } }
        snapshot.forEach { queued ->
            queued.result.cancel(CancellationException("抓取已取消"))
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelAll()
        requests.close()
        scope.cancel()
    }

    private suspend fun runLoop() {
        for (queued in requests) {
            // 排队期间调用方已取消：直接跳过，不占 WebView。
            if (queued.result.isCompleted || synchronized(lock) { queued !in live }) continue
            // 用独立 Job 承载一次执行，才能被「结果被取消」打断（WebView 的 stopLoading 也挂在这里）。
            val execution = scope.launch { runOne(queued) }
            queued.result.invokeOnCompletion { cause ->
                if (cause != null) {
                    execution.cancel(CancellationException("抓取已取消", cause))
                }
            }
            awaitOrExpire(queued, execution)
        }
    }

    /**
     * 等一次执行结束，但最多等到整条请求的硬截止。
     *
     * 这里是 t11 的关键：以前只有 [loadOnce] 里的单次超时，它靠取消生效；底层（WebView）不配合
     * 取消时 join 永不返回，调用方（UI 的「解析/搜索中」）就永远等不到结果。硬截止不依赖底层合作：
     * 到点直接把 Timeout 交给调用方，再丢弃卡死的会话。
     */
    private suspend fun awaitOrExpire(queued: QueuedFetch, execution: Job) {
        val finished = withTimeoutOrNull(queued.request.totalTimeoutMillis) {
            execution.join()
            true
        } ?: false
        if (finished) return

        // 先让调用方收口：UI 必须立刻拿到失败态，清理可以放在后面做。
        queued.result.completeExceptionally(FetchError.Timeout())
        execution.cancel(CancellationException("抓取超时"))
        (loader as? AbandonableLoader)?.abandon()

        // 再给取消一点传播时间，尽量不同时占用 WebView；但绝不为卡死的执行无限等待。
        withTimeoutOrNull(ABANDON_GRACE_MS) { execution.join() }
    }

    private suspend fun runOne(queued: QueuedFetch) {
        try {
            queued.result.complete(execute(queued.request))
        } catch (cancellation: CancellationException) {
            // 外部取消保持 CancellationException 语义，不包装成 FetchError。
            throw cancellation
        } catch (failure: Throwable) {
            queued.result.completeExceptionally(normalizeFailure(failure))
        }
    }

    private suspend fun execute(request: FetchRequest): PageResult {
        val first = loadOnce(request)
        if (probe.inspect(first) !is PageProbe.Verdict.Challenge) return first

        // 命中反爬特征：等 2s 再检测一次（docs/02 §3.2：探针页通常 1~3s 内由 JS 放行）。
        if (!request.retryOnChallenge) throw FetchError.Blocked()
        delay(retryDelayMillis)

        val second = loadOnce(request)
        if (probe.inspect(second) is PageProbe.Verdict.Challenge) throw FetchError.Blocked()
        return second
    }

    private suspend fun loadOnce(request: FetchRequest): PageResult =
        // withTimeoutOrNull 而不是 withTimeout：null 只可能来自本队列的超时，
        // 调用方取消仍然以 CancellationException 原样传播，不会被误判成 Timeout。
        withTimeoutOrNull(request.timeoutMillis) { loader.load(request.url) }
            ?: throw FetchError.Timeout()

    private fun normalizeFailure(failure: Throwable): Throwable = when (failure) {
        is FetchError -> failure
        is TimeoutCancellationException -> FetchError.Timeout()
        is IOException -> FetchError.Network()
        // 其余未知失败（解析前的意外异常）按网络失败处理：UI 上都可以「重试」。
        else -> FetchError.Network()
    }

    private class QueuedFetch(val request: FetchRequest) {
        val result: CompletableDeferred<PageResult> = CompletableDeferred()
    }

    companion object {
        /** 命中反爬特征后等待多久再重试（docs/02 §3.2）。 */
        const val DEFAULT_RETRY_DELAY_MS: Long = 2_000L

        /** 硬截止到点后，给「取消传播」留的收尾时间（不影响调用方已拿到的 Timeout）。 */
        const val ABANDON_GRACE_MS: Long = 500L
    }
}
