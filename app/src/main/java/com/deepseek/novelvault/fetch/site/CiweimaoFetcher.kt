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
 * 刺猬猫适配器（docs/02 §3.3）。
 *
 * 实测结论（2026-11，已在完成说明里附入口与响应）：
 * - 首页 https://www.ciweimao.com/ 在移动 UA 下 302 到 wap.ciweimao.com，wap 站没有可用搜索路由；
 * - PC 站搜索路由 https://www.ciweimao.com/get-search-book-list/0-0-0-0-0-0/1?keyword={kw}
 *   用桌面 UA 稳定返回 200 且含候选（本次录到 10 条），因此**实现**而不是降级；
 * - 详情 https://www.ciweimao.com/book/{id} 同样 HTTP 可取。
 *
 * 只取书名/作者/字数/状态/简介/封面，不访问章节页。
 */
class CiweimaoFetcher(
    private val http: HttpPageClient,
) : BookFetcher {

    override val siteKey: String = SiteSelectors.Ciweimao.SITE_KEY

    override suspend fun search(keyword: String): List<BookCandidate> {
        // 站点忽略 ?keyword=，必须把书名作为独立的路径段。
        val term = TitleMatch.clean(keyword).replace('/', ' ').trim()
        if (term.isEmpty() || term == "." || term == "..") throw FetchError.Empty(keyword)
        val url = SiteSelectors.Ciweimao.SEARCH_URL_TEMPLATE.format(SiteText.encodeKeyword(term))
        val html = fetch(url)
        val candidates = withContext(Dispatchers.Default) {
            TitleMatch.relevant(CiweimaoParser.parseSearch(html), keyword)
        }
        if (candidates.isEmpty()) throw FetchError.Empty(keyword)
        return candidates
    }

    override suspend fun detail(candidate: BookCandidate): BookDetail {
        val url = SiteSelectors.Ciweimao.DETAIL_URL_TEMPLATE.format(candidate.siteBookId)
        val html = fetch(url)
        return withContext(Dispatchers.Default) { CiweimaoParser.parseDetail(html, url) }
    }

    private suspend fun fetch(url: String): String = try {
        http.get(url, SiteUserAgents.DESKTOP).requireHtml()
    } catch (failure: IOException) {
        throw FetchError.Network()
    }
}
