package com.deepseek.novelvault.fetch.webview

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * 不可见 WebView 的宿主（docs/02 §3.2）。
 *
 * 为什么要一个 Activity：直接用 WindowManager 挂 WebView 需要悬浮窗权限，
 * 而后台进程里的 WebView 会被系统回收；用一个透明、无动画、1dp 的 Activity 承载最稳。
 *
 * 约束与行为：
 * - **必须在主线程创建 WebView**：本类天然在 UI 线程；
 * - 创建成功后把 [WebViewSession] 交给 [WebViewSessionBroker]，[WebViewHost] 复用同一个 WebView；
 * - **抓取一结束就让出栈顶（t11 修复）**：窗口是 NOT_FOCUSABLE 的 1dp 窗口，只要它停在栈顶，
 *   整个 App 就没有可聚焦窗口 —— t3 实测用户一摸屏幕就触发
 *   `Input dispatching timed out (Application does not have a focused window)` 的 ANR，
 *   uiautomator dump 也拿不到主界面。因此：
 *   · 正常路径：[WebViewHost] 一次加载结束就 [WebViewSessionBroker.requestHostExit] 直接退出；
 *   · 兜底 1（空闲）：[FetchHostLifetime] 判定没有抓取在用 WebView 就退出；
 *   · 兜底 2（寿命）：超过 [FetchHostLifetime.DEFAULT_MAX_LIFETIME_MS] 无条件退出；
 * - 创建失败（系统裁剪 WebView / 缺少实现 / 初始化异常）时写 Unavailable 状态并 [finish]，
 *   等待方收到 [com.deepseek.novelvault.fetch.model.FetchError.Blocked]，**不崩溃**；
 * - 窗口 1dp、透明、不接收触摸与焦点，加载期间用户无感；
 * - 销毁时清理 WebView（stopLoading + about:blank + destroy）。
 *
 * 接线：已在 AndroidManifest 注册（exported=false、Theme.NovelVault.Transparent、noHistory、singleTop）。
 * 若某天被误删或系统拒绝启动，startActivity 抛的异常会被 [WebViewHost] 捕获并降级为
 * FetchError.Blocked —— 与「WebView 不可用」同一条路径，不会崩溃。
 */
class FetchActivity : Activity() {

    private var session: WebViewSession? = null

    private val handler = Handler(Looper.getMainLooper())
    private val lifetime = FetchHostLifetime()

    /** 兜底看门狗：正常路径用不到，只在「没人叫它退出」时保证让出栈顶。 */
    private val watchdog = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            if (lifetime.shouldExit(inUse = WebViewSessionBroker.isInUse())) {
                closeHost()
                return
            }
            handler.postDelayed(this, WATCHDOG_TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 透明、无动画、1dp：全部代码设置，不依赖主题资源（便于单独注册与测试）。
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        window.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val oneDp = (resources.displayMetrics.density).toInt().coerceAtLeast(1)
            setLayout(oneDp, oneDp)
        }

        try {
            val webView = createWebView()
            val created = WebViewSession(webView)
            session = created
            WebViewSessionBroker.publish(created)
            // 抓取结束（WebViewHost 释放会话）立刻退出：不让透明的 1dp 窗口留在栈顶。
            WebViewSessionBroker.attachExitHook(this) {
                runOnUiThread { closeHost() }
            }
            handler.postDelayed(watchdog, WATCHDOG_TICK_MS)
        } catch (failure: Throwable) {
            // 无 WebView 实现 / 厂商裁剪 / OOM：交给调用方降级，绝不把异常抛到主线程。
            WebViewSessionBroker.markUnavailable(
                failure.message ?: failure.javaClass.simpleName,
            )
            finish()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        WebViewSessionBroker.detachExitHook(this)
        session?.let { created ->
            WebViewSessionBroker.withdraw(created)
            created.webView.stopLoading()
            created.webView.loadUrl(BLANK_PAGE)
            created.webView.destroy()
        }
        session = null
        super.onDestroy()
    }

    /** 幂等退出：重复调用（退出钩子 + 看门狗）不会出问题。 */
    private fun closeHost() {
        if (isFinishing || isDestroyed) return
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // 抓取只用 DOM，不加载图片/媒体：省流量、省内存（docs/02 §10 内存预算）。
            loadsImagesAutomatically = false
            blockNetworkImage = true
            cacheMode = WebSettings.LOAD_DEFAULT
            // 与 docs/02 §3.5 的请求规范保持一致，降低站点按 UA 直接拦截的概率。
            userAgentString = USER_AGENT
        }
        // 接受站点 Cookie 常驻；本项目不读取、不上传（docs/02 §3.2）。
        CookieManager.getInstance().setAcceptCookie(true)
        webView.setBackgroundColor(Color.TRANSPARENT)
        setContentView(webView, ViewGroup.LayoutParams(1, 1))
        return webView
    }

    companion object {
        /** 与 docs/02 §3.5 一致的移动端 UA。 */
        const val USER_AGENT: String =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126 Mobile Safari/537.36"

        /** 看门狗检查间隔：够快（ANR 窗口最小化），又不至于空转。 */
        private const val WATCHDOG_TICK_MS: Long = 500L
    }
}

/** 所有加载结束后的清理页（docs/02 §3.2：每次抓取结束 loadUrl("about:blank")）。 */
internal const val BLANK_PAGE: String = "about:blank"
