package com.deepseek.novelvault.fetch.webview

/**
 * 反爬挑战页识别（docs/02 §3.2）。
 *
 * 纯逻辑、不碰 WebView，JVM 可秒级单测。识别三类特征：
 *
 * 1. **probe.js**：起点等站点返回的 JS 探针页，探针通常在 1~3 秒内由页面脚本放行；
 * 2. **Cloudflare 挑战页**：cf-challenge / challenge-platform / "Just a moment..." 等；
 * 3. **202 空壳**：HTTP 202 且 DOM 为空（探针页常见形态）。
 *
 * 判定为挑战页时由 [FetchQueue] 等待 [FetchQueue] 的重试间隔后再加载一次；
 * 仍失败则抛 [com.deepseek.novelvault.fetch.model.FetchError.Blocked]。
 *
 * 注意：空页面但没有任何反爬特征时**不**判定为挑战页——那更可能是网络失败或站点改版，
 * 由 M5.2 的站点适配器按 Parse/Empty 处理，避免把「真的没有结果」误判成人机验证。
 */
class PageProbe(
    /** 可注入的检测顺序，默认覆盖文档列出的三类特征；测试可裁剪。 */
    private val signals: List<Signal> = DEFAULT_SIGNALS,
) {

    sealed interface Verdict {
        data object Clean : Verdict

        data class Challenge(val signal: Signal, val evidence: String) : Verdict
    }

    enum class Signal(val label: String) {
        PROBE_SCRIPT("probe.js 探针"),
        CLOUDFLARE("Cloudflare 挑战"),
        STATUS_202_EMPTY("202 空壳"),
    }

    fun inspect(page: PageResult): Verdict {
        // 202 + 空 DOM 是最便宜的判据（不需要解析正文），先判。
        if (page.statusCode == 202 && page.html.isBlank()) {
            return Verdict.Challenge(Signal.STATUS_202_EMPTY, "HTTP 202 + 空页面")
        }

        val html = page.html
        if (html.isEmpty()) return Verdict.Clean

        val lower = html.lowercase()
        for (signal in signals) {
            val marker = when (signal) {
                Signal.PROBE_SCRIPT -> PROBE_MARKER.takeIf { lower.contains(it) }
                Signal.CLOUDFLARE -> CLOUDFLARE_MARKERS.firstOrNull { lower.contains(it) }
                // 202 空壳只由状态码 + DOM 判定，已在上面处理，不参与文本匹配。
                Signal.STATUS_202_EMPTY -> null
            }
            if (marker != null) return Verdict.Challenge(signal, marker)
        }
        return Verdict.Clean
    }

    fun isChallenge(page: PageResult): Boolean = inspect(page) is Verdict.Challenge

    companion object {
        val DEFAULT_SIGNALS: List<Signal> =
            listOf(Signal.PROBE_SCRIPT, Signal.CLOUDFLARE, Signal.STATUS_202_EMPTY)

        private const val PROBE_MARKER = "probe.js"

        private val CLOUDFLARE_MARKERS: List<String> = listOf(
            "cf-challenge",
            "cf_chl_",
            "challenge-platform",
            "cf-browser-verification",
            "just a moment",
            "checking your browser",
            "verifying you are human",
        )
    }
}
