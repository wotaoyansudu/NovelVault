package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.http.HttpPageClient
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.selectors.SiteUserAgents
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 飞卢小说（b.faloo.com）适配器。
 *
 * 入口实测：首页搜索框调用 SearchBook()，按书名搜索会跳到
 * `https://b.faloo.com/l/0/1.html?t=1&k={kw}`，服务端渲染直接返回结果卡片；
 * 详情页 `https://b.faloo.com/{id}.html` 同样服务端渲染。页面编码是 GB2312/GBK，
 * 由 [com.deepseek.novelvault.fetch.http.OkHttpPageClient] 统一解码。
 *
 * 只取公开元数据（书名/作者/简介/字数/封面），不抓章节/正文。
 */
class FeilooFetcher(
    private val http: HttpPageClient,
) : BookFetcher {

    override val siteKey: String = SiteSelectors.Feiloo.SITE_KEY

    override suspend fun search(keyword: String): List<BookCandidate> {
        val url = SiteSelectors.Feiloo.SEARCH_URL_TEMPLATE.format(java.net.URLEncoder.encode(TitleMatch.clean(keyword), "GBK").replace("+", "%20"))
        val html = fetch(url)
        val candidates = withContext(Dispatchers.Default) { TitleMatch.relevant(FeilooParser.parseSearch(html), keyword) }
        if (candidates.isEmpty()) throw FetchError.Empty(keyword)
        return candidates
    }

    override suspend fun detail(candidate: BookCandidate): BookDetail {
        val url = SiteSelectors.Feiloo.DETAIL_URL_TEMPLATE.format(candidate.siteBookId)
        val html = fetch(url)
        return withContext(Dispatchers.Default) { FeilooParser.parseDetail(html, url) }
    }

    private suspend fun fetch(url: String): String {
        // 飞卢偶发在建立连接时断开。仅重试一次传输错误，收到 HTTP 响应后不重试。
        val page = try {
            http.get(url, SiteUserAgents.DESKTOP)
        } catch (_: IOException) {
            kotlinx.coroutines.delay(200)
            try {
                http.get(url, SiteUserAgents.DESKTOP)
            } catch (_: IOException) {
                throw FetchError.Network()
            }
        }
        return page.requireHtml()
    }
}
