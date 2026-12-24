package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.IntroText
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup

/**
 * 起点页面解析（搜索页与详情页的真实 DOM，移动站 m.qidian.com）。
 *
 * 起点对桌面 UA 会先返回 202 probe.js 探针页，WebView 放行后才拿到真实 DOM；
 * 这里只做 DOM 解析，探针等待由 FetchQueue/适配器负责。
 * 详情页头部的 JSON-LD 提供书名/作者/简介/连载状态，字数在 DOM 的统计项里。
 */
object QidianParser {
    private fun JsonObject.textValue(key: String): String? =
        (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }


    fun looksLikeDetail(html: String): Boolean =
        html.contains(SiteSelectors.Qidian.DETAIL_READY_MARKER) ||
            (html.contains("\"@type\"") && html.contains("Book"))

    fun parseSearch(html: String): List<BookCandidate> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, "https://m.qidian.com")
        return doc.select(SiteSelectors.Qidian.SEARCH_CARD).mapNotNull { card ->
            val bookId = card.attr("data-bid").trim()
            if (!bookId.matches(Regex("[0-9]{6,}"))) return@mapNotNull null

            val title = card.selectFirst(SiteSelectors.Qidian.SEARCH_TITLE)?.text()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: card.attr("title").trim().takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null

            val author = card.selectFirst(SiteSelectors.Qidian.SEARCH_AUTHOR)?.text()?.trim()
                ?.takeIf { it.isNotEmpty() }
            val tagTexts = card.select(SiteSelectors.Qidian.SEARCH_TAGS).map { it.text().trim() }
            val status = tagTexts.firstNotNullOfOrNull { SiteText.status(it) }
            val wordCount = tagTexts.firstNotNullOfOrNull { SiteText.wordCount(it) }
            val cover = card.selectFirst(SiteSelectors.Qidian.SEARCH_COVER_IMAGE)?.let {
                SiteText.normalizeUrl(it.attr("data-src").ifBlank { it.attr("src") })
            }

            BookCandidate(
                siteKey = SiteSelectors.Qidian.SITE_KEY,
                siteBookId = bookId,
                url = "https://m.qidian.com/book/" + bookId + "/",
                title = title,
                author = author,
                wordCount = wordCount,
                status = status,
                coverUrl = cover,
                intro = IntroText.fromElement(card.selectFirst(SiteSelectors.Qidian.SEARCH_DESCRIPTION)),
            )
        }.distinctBy { it.siteBookId }
    }

    fun parseDetail(html: String, url: String): BookDetail {
        if (html.isBlank()) throw FetchError.Parse()
        val doc = Jsoup.parse(html, url)

        val bookId = Regex(SiteSelectors.Qidian.DETAIL_ID_REGEX).find(url)?.groupValues?.get(1)
            ?: throw FetchError.Parse()
        // 只使用当前作品的 Book 节点，避免把面包屑、作者或推荐书误作书名。
        val book = doc.select(SiteSelectors.Qidian.BOOK_JSON).asSequence().flatMap { script ->
            val root = runCatching { Json.parseToJsonElement(script.data()) }.getOrNull()
            when (root) {
                is JsonArray -> root
                is JsonObject -> root["@graph"] as? JsonArray ?: listOf(root)
                else -> emptyList()
            }
        }.filterIsInstance<JsonObject>().firstOrNull { node ->
            val link = node.textValue("url") ?: node.textValue("@id")
            node.textValue("@type") == "Book" && (link == null || BookLinks.parse(link)?.let {
                it.siteKey == "qidian" && it.siteBookId == bookId
            } == true)
        }
        val metadata = book?.toString().orEmpty()
        val title = doc.selectFirst(SiteSelectors.Qidian.DETAIL_TITLE)
            ?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: book?.textValue("name")
            ?: throw FetchError.Parse()

        val author = doc.selectFirst(SiteSelectors.Qidian.DETAIL_AUTHOR)?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: SiteText.jsonAuthorName(metadata)

        val status = doc.select(SiteSelectors.Qidian.DETAIL_LINE)
            .map { it.text() }
            .firstNotNullOfOrNull { SiteText.status(it) }
            ?: SiteText.jsonAdditionalProperty(metadata, "连载状态")?.let(SiteText::status)

        val wordCount = doc.select(SiteSelectors.Qidian.DETAIL_STAT_ITEM).firstNotNullOfOrNull { item ->
            val label = item.selectFirst(SiteSelectors.Qidian.DETAIL_STAT_LABEL)?.text().orEmpty()
            if (!label.contains(SiteSelectors.Qidian.DETAIL_WORD_LABEL)) return@firstNotNullOfOrNull null
            val value = item.selectFirst(SiteSelectors.Qidian.DETAIL_STAT_VALUE)?.text().orEmpty()
            val unit = item.selectFirst(SiteSelectors.Qidian.DETAIL_STAT_UNIT)?.text().orEmpty()
            SiteText.wordCount(value + unit)
        }

        val cover = doc.selectFirst(SiteSelectors.Qidian.DETAIL_COVER)?.let {
            SiteText.normalizeUrl(it.attr("data-src").ifBlank { it.attr("src") })
        } ?: book?.textValue("image")?.let(SiteText::normalizeUrl)

        // 简介保留站点分段（M5.4）：JSON-LD 的 description 与 meta 兜底都走同一套规范化。
        val intro = IntroText.normalize(book?.textValue("description"))
            ?: IntroText.normalize(doc.selectFirst("meta[name=description]")?.attr("content"))

        return BookDetail(
            title = title,
            author = author,
            wordCount = wordCount,
            status = status,
            coverUrl = cover,
            intro = intro,
            siteBookId = bookId,
            url = url,
        )
    }
}
