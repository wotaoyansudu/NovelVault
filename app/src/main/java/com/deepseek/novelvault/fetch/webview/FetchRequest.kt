package com.deepseek.novelvault.fetch.webview

/**
 * 一次抓取请求（docs/02 §3.2）。
 *
 * 两级超时：
 * - [timeoutMillis]：**单次页面加载**的上限（默认 20s；起点探针放行时间不定，用 [QIDIAN_TIMEOUT_MS]）。
 *   到点由 [FetchQueue] 取消这次加载，抛 [com.deepseek.novelvault.fetch.model.FetchError.Timeout]；
 * - [totalTimeoutMillis]：**整条请求**的硬截止（默认 [timeoutMillis] + [TOTAL_GRACE_MS]）。
 *
 * 为什么需要第二级（t11 实测）：透明 FetchActivity 里的 WebView 会出现「页面已发起但 onPageFinished
 * 不回调」「回调后 evaluateJavascript 不返回」等情况；单次超时只是**取消**协程，一旦底层不配合取消
 * （或在主线程上排队），FetchQueue 的 worker 就会一直 join 下去，调用方永远等不到结果，
 * 用户看到的就是抓取页停在栈顶不返回。总截止是最后一道保险：到点直接把
 * [com.deepseek.novelvault.fetch.model.FetchError.Timeout] 交给调用方，并由
 * [AbandonableLoader] 丢弃卡死的 WebView 会话，队列继续可用。
 */
data class FetchRequest(
    val url: String,
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
    val totalTimeoutMillis: Long = timeoutMillis + TOTAL_GRACE_MS,
    /** 命中反爬特征时是否等待后重试一次；默认开启（docs/02 §3.2）。 */
    val retryOnChallenge: Boolean = true,
) {
    init {
        require(url.isNotBlank()) { "抓取 URL 不能为空" }
        require(timeoutMillis > 0) { "超时时间必须为正数：$timeoutMillis" }
        require(totalTimeoutMillis >= timeoutMillis) {
            "整条请求的截止（$totalTimeoutMillis）不能小于单次加载超时（$timeoutMillis）"
        }
    }

    companion object {
        /** 默认单次加载超时：20s。 */
        const val DEFAULT_TIMEOUT_MS: Long = 20_000L

        /** 起点：探针页放行时间不定，阈值单列 25s（docs/02 §3.3）。 */
        const val QIDIAN_TIMEOUT_MS: Long = 25_000L

        /** 单次超时之外的额外余量：覆盖取消传播、WebView 清理（stopLoading/loadUrl）与解析。 */
        const val TOTAL_GRACE_MS: Long = 5_000L
    }
}
