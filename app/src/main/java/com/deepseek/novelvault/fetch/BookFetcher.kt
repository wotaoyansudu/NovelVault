package com.deepseek.novelvault.fetch

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail

/**
 * 站点抓取统一接口（docs/02 §3.1）。
 *
 * M0 只落地契约：ui 层与 data 层都不认识 WebView，各站实现（Fanqie/Qidian/Ciweimao）
 * 在 M5 放进 fetch/site/，选择器集中在 fetch/selectors/。
 */
interface BookFetcher {
    /** fanqie / qidian / ciweimao，与 sources.site_key 对应。 */
    val siteKey: String

    suspend fun search(keyword: String): List<BookCandidate>

    suspend fun detail(candidate: BookCandidate): BookDetail
}
