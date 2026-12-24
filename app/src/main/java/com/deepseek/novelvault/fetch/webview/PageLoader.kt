package com.deepseek.novelvault.fetch.webview

/**
 * 一次页面加载的结果（docs/02 §3.2）。
 *
 * [html] 是 WebView 里 `document.documentElement.outerHTML`（或 evaluateJavascript 的返回值），
 * 交给 M5.2 的站点适配器用 Jsoup/选择器解析。
 *
 * [statusCode] 只在能拿到 HTTP 响应行时才有值：WebView 不暴露 2xx 状态行，
 * 所以 [WebViewHost] 通常只能填 null；M5.2 若改用 HTTP 直取（番茄详情页）则可填真实状态码，
 * [PageProbe] 的「202 空壳」规则依赖它。
 */
data class PageResult(
    val url: String,
    val html: String,
    val statusCode: Int? = null,
) {
    /** 页面正文是否为空（抓取管线据此判断「空壳」）。 */
    val isEmpty: Boolean get() = html.isBlank()
}

/**
 * 页面加载能力：FetchQueue 唯一依赖的抓取底层（docs/02 §3.2）。
 *
 * 生产实现是 [WebViewHost]（不可见 WebView，主线程操作）；
 * JVM 单测注入假实现，因此队列的顺序/并发/取消/超时/重试全部可以脱离 WebView 验证。
 */
interface PageLoader {
    suspend fun load(url: String): PageResult
}

/**
 * 可选的底层能力：**丢弃当前会话**（t11）。
 *
 * 一次加载超过 [FetchRequest.totalTimeoutMillis] 仍未返回，说明底层已经不是“慢”，而是卡住
 * （WebView 回调丢失 / 页面脚本死循环 / Activity 卡在建 WebView 上）。这时只取消协程没用：
 * 卡住的 WebView 会继续占着宿主 Activity，下一次抓取又会复用它。
 *
 * 队列会调用 [abandon] 要求实现方丢掉当前会话（生产实现 [WebViewHost] 会 stopLoading、
 * 让宿主 Activity 退出），下一次 load 重新建一个干净的 WebView。
 */
interface AbandonableLoader {
    fun abandon()
}
