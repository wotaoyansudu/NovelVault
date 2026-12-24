package com.deepseek.novelvault.fetch.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.deepseek.novelvault.fetch.model.FetchError
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * 生产环境的 [PageLoader]：由透明无动画的 [FetchActivity] 承载的不可见 WebView（docs/02 §3.2）。
 *
 * 管线：`loadUrl(url)` → `onPageFinished` → 等待 [settleDelayMillis]（默认 800ms）等 SPA 渲染
 * → `evaluateJavascript` 取 `document.documentElement.outerHTML` → [PageResult]。
 *
 * 线程模型（docs/02 §7）：WebView 的创建与全部调用都在 `Dispatchers.Main` 上；
 * 构造、等待、清理都由 `withContext(Main)` 包裹，调用方（FetchQueue）可以在任意调度器上调用。
 *
 * 会话生命周期（t11 修复）：一次 [load] 结束（无论成功、失败还是取消）都会
 * 1. 清理 WebView（stopLoading + about:blank + 摘掉 WebViewClient）；
 * 2. 把会话交还 [WebViewSessionBroker]（[WebViewSessionBroker.withdraw]）；
 * 3. 请承载它的 [FetchActivity] 退出（[WebViewSessionBroker.requestHostExit]）。
 *
 * 第 3 步是 t3/m72 那个 ANR 的根因修复：以前 Activity 从不退出，透明窗口长期停在栈顶，
 * 而它是 NOT_FOCUSABLE 的，整个 App 因此没有可聚焦窗口 —— 用户一摸屏幕就是
 * `Input dispatching timed out (Application does not have a focused window)`。
 *
 * 取消：调用方取消（用户返回 / 队列超时）时，`invokeOnCancellation` 会 stopLoading 并回到
 * about:blank，队列可以立即处理下一个请求。
 *
 * 降级：拿不到 WebView（Activity 未注册、系统裁剪 WebView、创建失败、等待超时）时
 * 抛 [FetchError.Blocked]，与本项目「站点要求人机验证」共用同一条 UI 错误路径，不会崩溃。
 */
class WebViewHost(
    private val context: Context,
    private val sessionTimeoutMillis: Long = DEFAULT_SESSION_TIMEOUT_MS,
    private val settleDelayMillis: Long = DEFAULT_SETTLE_DELAY_MS,
) : PageLoader, AbandonableLoader {

    private val mainHandler = Handler(Looper.getMainLooper())

    override suspend fun load(url: String): PageResult {
        // 使用中计数：宿主 Activity 的空闲看门狗据此不主动退出（否则会杀掉正在进行的加载）。
        WebViewSessionBroker.beginUse()
        try {
            val webView = try {
                acquireWebView()
            } catch (blocked: FetchError) {
                WebViewSessionBroker.requestHostExit()
                throw blocked
            } catch (cancelled: CancellationException) {
                WebViewSessionBroker.requestHostExit()
                throw cancelled
            } catch (failure: Throwable) {
                // 拿 WebView 这一步的任何意外（Activity 启动失败、系统限制）都按人机验证降级。
                WebViewSessionBroker.requestHostExit()
                throw FetchError.Blocked()
            }

            return try {
                awaitPage(webView, url)
            } catch (blocked: FetchError) {
                throw blocked
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                // WebView 已销毁 / 无可用实现：降级为 Blocked，不把平台异常抛给 UI。
                throw FetchError.Blocked()
            } finally {
                // 取消路径也必须清理，否则 WebView 会一直停在加载中的页面。
                withContext(NonCancellable + Dispatchers.Main) { release(webView) }
            }
        } finally {
            WebViewSessionBroker.endUse()
        }
    }

    /** 便捷入口：直接拿 DOM 字符串（等价于 docs/02 §3.2 里的 `suspend fun load(url): String`）。 */
    suspend fun loadHtml(url: String): String = load(url).html

    /**
     * 丢弃当前会话（t11）：一次加载超过整条请求的硬截止仍未返回，说明 WebView 卡死了。
     *
     * 只取消协程不够——卡住的 WebView 会继续占着宿主 Activity，下一次抓取还会复用它。
     * 这里在主线程 stopLoading、交还会话并让宿主退出，下一次 load 会建一个全新的 WebView。
     */
    override fun abandon() {
        mainHandler.post {
            WebViewSessionBroker.readySession()?.let { session ->
                runCatching {
                    session.webView.stopLoading()
                    session.webView.loadUrl(BLANK_PAGE)
                    session.webView.webViewClient = WebViewClient()
                }
                WebViewSessionBroker.withdraw(session)
            }
            WebViewSessionBroker.reset()
            WebViewSessionBroker.requestHostExit()
        }
    }

    private suspend fun acquireWebView(): WebView = withContext(Dispatchers.Main) {
        WebViewSessionBroker.readySession()?.let { return@withContext it.webView }

        WebViewSessionBroker.reset()
        if (!startFetchActivity()) throw FetchError.Blocked()
        WebViewSessionBroker.awaitSession(sessionTimeoutMillis).webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun awaitPage(webView: WebView, url: String): PageResult =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                val settled = AtomicBoolean(false)
                val domRequested = AtomicBoolean(false)
                var statusCode: Int? = null

                fun resumeResult(result: PageResult) {
                    if (settled.compareAndSet(false, true)) {
                        // 取消掉还没触发的延迟取 DOM，避免它落到下一次加载的页面上。
                        handler.removeCallbacksAndMessages(null)
                        if (continuation.isActive) continuation.resume(result)
                    }
                }

                fun fail(error: FetchError) {
                    if (settled.compareAndSet(false, true)) {
                        handler.removeCallbacksAndMessages(null)
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }

                // 番茄结果随异步请求出现，不能把加载占位页当成搜索完成。
                val dynamicSearch = url.startsWith("https://fanqienovel.com/search/")
                fun awaitSearch(view: WebView, pageUrl: String) {
                    if (settled.get() || !continuation.isActive) return
                    view.evaluateJavascript(
                        """!!document.querySelector("a[href*='/page/']") ||
                           /没有搜索到相关结果|共\s*0\s*项相关的结果/.test(document.body?.innerText || "")"""
                    ) { ready ->
                        if (settled.get() || !continuation.isActive) return@evaluateJavascript
                        if (ready == "true") {
                            evaluateDom(view, url, pageUrl, statusCode, ::resumeResult)
                        } else {
                            handler.postDelayed({ awaitSearch(view, pageUrl) }, 250L)
                        }
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageCommitVisible(view: WebView, pageUrl: String) {
                        if (dynamicSearch && pageUrl.startsWith("https://fanqienovel.com/search/") &&
                            domRequested.compareAndSet(false, true)) awaitSearch(view, pageUrl)
                    }

                    override fun onPageFinished(view: WebView, pageUrl: String) {
                        // SPA 在 onPageFinished 时列表可能还没渲染：固定等一段再取 DOM。
                        // 重定向/SPA history 变化可能多次回调 onPageFinished，只取第一次。
                        handler.postDelayed({
                            if (settled.get() || !continuation.isActive) return@postDelayed
                            if (!domRequested.compareAndSet(false, true)) return@postDelayed
                            if (dynamicSearch) awaitSearch(view, pageUrl)
                            else evaluateDom(view, url, pageUrl, statusCode) { result -> resumeResult(result) }
                        }, settleDelayMillis)
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        // 只关心主文档错误；子资源（图片/统计脚本）失败不影响抓取。
                        if (request?.isForMainFrame != true) return
                        fail(FetchError.Network())
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: WebResourceRequest?,
                        response: WebResourceResponse?,
                    ) {
                        if (request?.isForMainFrame != true) return
                        val code = response?.statusCode ?: return
                        statusCode = code
                        // 4xx/5xx 主文档直接按网络不可用处理（404 由站点适配器另行判断）。
                        if (code >= 400) fail(FetchError.Network())
                    }
                }

                continuation.invokeOnCancellation {
                    // 取消可能来自任意线程，切回主线程收尾；WebView 已销毁时忽略。
                    handler.post {
                        runCatching {
                            webView.stopLoading()
                            webView.loadUrl(BLANK_PAGE)
                        }
                    }
                }

                try {
                    webView.loadUrl(url)
                } catch (failure: Throwable) {
                    // WebView 已被销毁 / 无可用实现：按「人机验证不可用」降级。
                    fail(FetchError.Blocked())
                }
            }
        }

    private fun evaluateDom(
        webView: WebView,
        requestedUrl: String,
        pageUrl: String,
        statusCode: Int?,
        onResult: (PageResult) -> Unit,
    ) {
        try {
            webView.evaluateJavascript(DOM_SNAPSHOT_SCRIPT) { raw ->
                onResult(
                    PageResult(
                        url = pageUrl.ifBlank { requestedUrl },
                        html = decodeJsString(raw),
                        statusCode = statusCode,
                    ),
                )
            }
        } catch (failure: Throwable) {
            // evaluateJavascript 在 WebView 已销毁时会抛异常：返回空页面，交由上层判 Parse/Blocked。
            onResult(PageResult(url = pageUrl.ifBlank { requestedUrl }, html = "", statusCode = statusCode))
        }
    }

    private fun release(webView: WebView) {
        // 清理本身失败（WebView 已被系统销毁）不应该覆盖本次抓取的结果。
        runCatching {
            webView.stopLoading()
            webView.clearHistory()
            webView.loadUrl(BLANK_PAGE)
            // 断开对本次加载 lambda 的引用，避免同一 WebView 复用时的回调串台。
            webView.webViewClient = WebViewClient()
        }
        // 本次抓取已结束：交还会话并让承载它的透明 Activity 退出（docs/02 §3.2「Activity 结束即销毁 WebView」）。
        // 不退出会让 1dp/NOT_FOCUSABLE 的窗口长期停在栈顶 —— 那正是 t3 的 ANR 现场（t11）。
        WebViewSessionBroker.readySession()?.let { ready ->
            if (ready.webView === webView) WebViewSessionBroker.withdraw(ready)
        }
        WebViewSessionBroker.requestHostExit()
    }

    private fun startFetchActivity(): Boolean = try {
        val intent = Intent(context, FetchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        context.startActivity(intent)
        true
    } catch (failure: Throwable) {
        // Activity 未注册 / Context 不可用 / 系统限制：降级为 Blocked，不崩溃。
        WebViewSessionBroker.markUnavailable(
            failure.message ?: failure.javaClass.simpleName,
        )
        false
    }

    companion object {
        /** 等 FetchActivity 建好 WebView 的上限；超时按 Blocked 降级。 */
        const val DEFAULT_SESSION_TIMEOUT_MS: Long = 5_000L

        /** onPageFinished 之后等异步渲染的时间（docs/02 §3.2：800ms）。 */
        const val DEFAULT_SETTLE_DELAY_MS: Long = 800L

        private const val DOM_SNAPSHOT_SCRIPT =
            "(function(){try{return document.documentElement?" +
                "document.documentElement.outerHTML:'';}catch(e){return '';}})();"

        /**
         * evaluateJavascript 返回的是 JSON 字符串字面量（例如 `"\"<html>…\""`），这里解回真实 HTML。
         *
         * 自己实现而不是用 org.json：android.jar 的 JSONTokener 在 JVM 单测里是 stub，
         * 解 JSON 的这段纯逻辑会变成不可测的 Android 依赖。这里只处理 JSON 字符串字面量的转义，
         * 足够覆盖 WebView 的返回值。
         */
        internal fun decodeJsString(raw: String?): String {
            if (raw == null || raw == "null") return ""
            if (raw.length < 2 || raw.first() != '"' || raw.last() != '"') return raw

            val body = raw.substring(1, raw.length - 1)
            val out = StringBuilder(body.length)
            var index = 0
            while (index < body.length) {
                val char = body[index]
                if (char != '\\') {
                    out.append(char)
                    index++
                    continue
                }
                // 反斜杠转义
                index++
                if (index >= body.length) break
                when (val escaped = body[index]) {
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    '/' -> out.append('/')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        val hex = body.substring(index + 1, minOf(index + 5, body.length))
                        val code = hex.takeIf { it.length == 4 }?.toIntOrNull(16)
                        if (code != null) {
                            out.append(code.toChar())
                            index += 4
                        } else {
                            out.append(escaped)
                        }
                    }
                    else -> out.append(escaped)
                }
                index++
            }
            return out.toString()
        }
    }
}
