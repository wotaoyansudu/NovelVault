package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.site.TitleMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 只存公开目录的定位信息。详情、封面和连载状态仍由对应书源提供。 */
class TitleCatalog(private val read: () -> String) {
    private val templates = mapOf(
        "fanqie" to SiteSelectors.Fanqie.DETAIL_URL_TEMPLATE,
        "qidian" to SiteSelectors.Qidian.DETAIL_URL_TEMPLATE,
        "ciweimao" to SiteSelectors.Ciweimao.DETAIL_URL_TEMPLATE,
        "sfacg" to SiteSelectors.Sfacg.DETAIL_URL_TEMPLATE,
        "faloo" to SiteSelectors.Feiloo.DETAIL_URL_TEMPLATE,
    )

    private val rows by lazy {
        read().lineSequence().mapNotNull { line ->
            val fields = line.split('\t')
            if (fields.size !in 3..4) return@mapNotNull null
            val (site, id, title) = fields
            val template = templates[site] ?: return@mapNotNull null
            if (title.isBlank() || id.isEmpty() || !id.all { it in '0'..'9' }) return@mapNotNull null
            TitleMatch.key(title) to BookCandidate(site, id, template.format(id), title,
                fields.getOrNull(3)?.ifBlank { null }, null, null, null)
        }.toList()
    }

    suspend fun find(targets: List<String>, keyword: String) = withContext(Dispatchers.Default) {
        val query = TitleMatch.key(keyword)
        rows.mapNotNull { (title, book) ->
            book.takeIf { it.siteKey in targets && TitleMatch.rank(title, query) != null }
        }.groupBy { it.siteKey }.map { SiteSearchResult(it.key, it.value) }
    }
}
