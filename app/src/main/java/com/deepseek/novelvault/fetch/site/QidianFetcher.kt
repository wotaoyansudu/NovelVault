package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.webview.FetchQueue
import com.deepseek.novelvault.fetch.webview.FetchRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 起点适配器（docs/02 §3.3）：搜索与详情都走 WebView。
 *
 * 起点对非浏览器/桌面 UA 会返回 202 probe.js 探针页；WebView 通常会自行放行，
 * 但放行失败时 WebView 会拿到一个**空 DOM**（t9 遗留问题）。
 * 按 t14 的要求：**空 DOM 显式再试一次**（www 搜索 / www 详情各重试一次；
 * 详情第二次直接改走 m.qidian.com），不依赖 PageProbe 的特征判定，
 * 也不改动 FetchQueue 的通用语义。
 */
class QidianFetcher(
    private val queue: FetchQueue,
) : BookFetcher {

    override val siteKey: String = SiteSelectors.Qidian.SITE_KEY

    override suspend fun search(keyword: String): List<BookCandidate> {
        val url = SiteSelectors.Qidian.SEARCH_URL_TEMPLATE.format(SiteText.encodeKeyword(keyword))
        var page = queue.submit(FetchRequest(url, FetchRequest.QIDIAN_TIMEOUT_MS))
        if (page.isEmpty) {
            // 显式重试一次：202 探针未放行时 DOM 为空，只靠 PageProbe 特征会漏掉。
            page = queue.submit(FetchRequest(url, FetchRequest.QIDIAN_TIMEOUT_MS))
        }
        if (page.isEmpty) throw FetchError.Blocked()

        val candidates = withContext(Dispatchers.Default) { QidianParser.parseSearch(page.html) }
        if (candidates.isEmpty()) throw FetchError.Empty(keyword)
        return candidates
    }

    override suspend fun detail(candidate: BookCandidate): BookDetail {
        val bookId = candidate.siteBookId
        val desktopUrl = SiteSelectors.Qidian.DETAIL_URL_TEMPLATE.format(bookId)

        var page = queue.submit(FetchRequest(desktopUrl, FetchRequest.QIDIAN_TIMEOUT_MS))
        if (page.isEmpty || !QidianParser.looksLikeDetail(page.html)) {
            // 显式重试：移动站是探针放行后的稳定形态（实测 m.qidian.com 直接返回详情）。
            val mobileUrl = SiteSelectors.Qidian.DETAIL_MOBILE_URL_TEMPLATE.format(bookId)
            page = queue.submit(FetchRequest(mobileUrl, FetchRequest.QIDIAN_TIMEOUT_MS))
        }
        if (page.isEmpty) throw FetchError.Blocked()

        return withContext(Dispatchers.Default) {
            QidianParser.parseDetail(page.html, page.url.ifBlank { desktopUrl })
        }
    }
}
