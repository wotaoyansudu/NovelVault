package com.deepseek.novelvault.fetch.webview

import android.webkit.WebView
import com.deepseek.novelvault.fetch.model.FetchError
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** [FetchActivity] 建好的不可见 WebView 会话；**只能在主线程**触碰 [webView]。 */
internal class WebViewSession(val webView: WebView)

/**
 * FetchActivity 与 WebViewHost 的交接点。
 *
 * 进程内只有一个 WebView（docs/02 §3.2：本项目只有这一处 WebView），
 * 因此用「单槽位状态机」而不是队列：Activity 建好 WebView 后 [publish]，
 * WebViewHost 需要时 [awaitSession] 拿到；Activity 销毁时 [withdraw]。
 *
 * 任何「拿不到 WebView」的情况（Activity 未注册、厂商裁剪 WebView、创建失败、等待超时）
 * 都收敛为 [FetchError.Blocked]，由调用方按「站点要求人机验证」降级展示，绝不崩溃。
 *
 * 另外负责两件事（t11）：
 * - **使用中计数**（[beginUse]/[endUse]/[isInUse]）：承载 WebView 的透明 Activity 只在抓取期间
 *   留在栈顶，空闲超过阈值就自行退出；
 * - **退出入口**（[attachExitHook]/[requestHostExit]）：抓取一结束，WebViewHost 直接请 Activity 退出。
 *   Activity 长期停在栈顶时，它那个 NOT_FOCUSABLE 的窗口会让整个 App「没有可聚焦窗口」，
 *   t3 实测表现为 INPUT dispatching timed out 的 ANR（详见 reports/m72）。
 */
internal object WebViewSessionBroker {

    private sealed interface State {
        data object Idle : State
        data class Ready(val session: WebViewSession) : State
        data class Unavailable(val reason: String) : State
    }

    private val lock = Any()
    private val state = MutableStateFlow<State>(State.Idle)

    /** 正在使用 WebView 的抓取数（恒为 0 或 1，用计数表达以便将来并行）。 */
    private val inUse = AtomicInteger(0)

    /** 宿主 Activity 的退出入口；token 用 Activity 自身，避免旧实例清掉新实例的钩子。 */
    private var exitHook: Pair<Any, () -> Unit>? = null

    fun readySession(): WebViewSession? = (state.value as? State.Ready)?.session

    fun publish(session: WebViewSession) {
        synchronized(lock) { state.value = State.Ready(session) }
    }

    fun markUnavailable(reason: String) {
        synchronized(lock) { state.value = State.Unavailable(reason) }
    }

    fun reset() {
        synchronized(lock) { state.value = State.Idle }
    }

    fun withdraw(session: WebViewSession) {
        synchronized(lock) {
            val current = state.value
            if (current is State.Ready && current.session === session) {
                state.value = State.Idle
            }
        }
    }

    /** 等待 Activity 建好 WebView；超时或创建失败都降级为 [FetchError.Blocked]。 */
    suspend fun awaitSession(timeoutMillis: Long): WebViewSession {
        val resolved = withTimeoutOrNull(timeoutMillis) {
            state.first { it !is State.Idle }
        } ?: throw FetchError.Blocked()

        return when (resolved) {
            is State.Ready -> resolved.session
            is State.Unavailable -> throw FetchError.Blocked()
            State.Idle -> throw FetchError.Blocked()
        }
    }

    /** 标记一次抓取开始使用 WebView。 */
    fun beginUse() {
        inUse.incrementAndGet()
    }

    /** 标记一次抓取结束使用 WebView（不会减到负数：重复调用是安全的）。 */
    fun endUse() {
        inUse.updateAndGet { current -> if (current > 0) current - 1 else 0 }
    }

    /** 是否有抓取正在使用 WebView；宿主 Activity 据此决定是否「空闲退出」。 */
    fun isInUse(): Boolean = inUse.get() > 0

    /** 注册宿主 Activity 的退出入口（在主线程执行）。 */
    fun attachExitHook(token: Any, exit: () -> Unit) {
        synchronized(lock) { exitHook = token to exit }
    }

    /** 注销退出入口；只注销自己注册的那一个。 */
    fun detachExitHook(token: Any) {
        synchronized(lock) {
            if (exitHook?.first === token) exitHook = null
        }
    }

    /** 请求宿主 Activity 退出：抓取结束后必须让出栈顶（t11 的 ANR 根因）。 */
    fun requestHostExit() {
        val hook = synchronized(lock) { exitHook }?.second ?: return
        hook()
    }
}
