package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.BookFetcher

/**
 * site_key → 适配器的注册表；UI（M5.5 添加页）只拿它，不直接 new 任何 Fetcher。
 * 纯分类来源（次元姬/其它）没有适配器，[forSiteKey] 返回 null。
 */
class BookFetcherRegistry(
    fetchers: Set<BookFetcher>,
) {
    private val bySiteKey: Map<String, BookFetcher> = fetchers.associateBy { it.siteKey }

    val siteKeys: Set<String> get() = bySiteKey.keys

    fun forSiteKey(siteKey: String?): BookFetcher? = siteKey?.let(bySiteKey::get)
}
