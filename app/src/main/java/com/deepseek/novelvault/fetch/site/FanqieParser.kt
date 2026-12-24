package com.deepseek.novelvault.fetch.site

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.IntroText
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import org.jsoup.Jsoup

/**
 * 番茄小说页面的纯解析逻辑（搜索页 DOM / 详情页 HTML）。
 *
 * 实测（2026-11）：搜索页是纯前端渲染，匿名访问时服务端搜索 API 返回空，页面停在
 * 「没有搜索到相关结果」；因此搜索解析同时覆盖「有结果」与「空结果」两种真实页面。
 * 详情页是服务端渲染，标题/作者/字数/状态/封面/简介都在 DOM 里，可直接 HTTP 取。
 */
object FanqieParser {

    // 官网首页公开的推荐书与作家代表作。作家页只提供待核对的 ID，不能按顺序猜书名。
    internal fun featured(html: String, keyword: String): Pair<List<BookCandidate>, String?> {
        val state = html.substringAfter("window.__INITIAL_STATE__=", "").substringBefore("</script>")
            .substringBeforeLast("};", "") + "}"
        val root = try {
            Json.parseToJsonElement(state) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        val home = root?.get("home") as? JsonObject ?: return emptyList<BookCandidate>() to null
        fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.content.orEmpty()
        val hits = linkedMapOf<String, BookCandidate>()
        var writer: String? = null
        for (items in home.values.filterIsInstance<JsonArray>()) {
            for (item in items.filterIsInstance<JsonObject>()) {
                val title = item.field("bookName")
                val id = item.field("bookId")
                if (TitleMatch.matches(title, keyword) && id.matches(Regex("[0-9]+"))) {
                    hits[id] = BookCandidate("fanqie", id, "https://fanqienovel.com/page/$id",
                        title, item.field("author"), null, null, SiteText.normalizeUrl(item.field("thumbUri").ifBlank { item.field("thumbUrl") }))
                }
                val works = Regex("《([^》]+)》").findAll(item.field("introduction")).map { it.groupValues[1] }
                if (works.any { TitleMatch.key(it) == TitleMatch.key(keyword) } ||
                    (writer == null && works.any { TitleMatch.matches(it, keyword) })) {
                    writer = item.field("uid").takeIf { it.matches(Regex("[0-9]+")) }
                }
            }
        }
        return hits.values.toList() to writer
    }

    internal fun officialLinks(html: String): List<BookCandidate> =
        Jsoup.parse(html).select("li.b_algo h2 a[href]").mapNotNull { anchor ->
            BookLinks.parse(anchor.attr("href"))?.takeIf { it.siteKey == "fanqie" }
        }.distinctBy { it.siteBookId }.take(3)

    internal fun authorBooks(html: String) = Jsoup.parse(html).select("h2.title a[href^='/page/']")
        .map { it.attr("href").removePrefix("/page/") }.filter { it.matches(Regex("[0-9]+")) }.distinct()

    fun parseSearch(html: String): List<BookCandidate> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, "https://fanqienovel.com")
        val byId = LinkedHashMap<String, BookCandidate>()
        for (anchor in doc.select(SiteSelectors.Fanqie.SEARCH_BOOK_LINK)) {
            val href = anchor.attr("abs:href").ifBlank { anchor.attr("href") }
            val bookId = Regex(SiteSelectors.Fanqie.DETAIL_ID_REGEX).find(href)
                ?.groupValues?.get(1) ?: continue
            if (byId.containsKey(bookId)) continue

            val title = anchor.selectFirst("h2, h3, .title, .book-name")?.text()?.trim()?.takeIf { it.isNotEmpty() }
                ?: anchor.attr("title").trim().ifBlank { anchor.text().trim() }
            if (title.isEmpty() || title == "书籍详情" || title.startsWith("最近更新")) continue

            // 卡片容器：最近的、只含这一条书籍链接且带封面的祖先。
            val card = generateSequence(anchor) { it.parent() }
                .firstOrNull {
                    it.select(SiteSelectors.Fanqie.SEARCH_BOOK_LINK).size == 1 &&
                        it.select(SiteSelectors.Fanqie.SEARCH_COVER_IMAGE).isNotEmpty()
                }
                ?: anchor.parent() ?: anchor

            val cover = card.selectFirst(SiteSelectors.Fanqie.SEARCH_COVER_IMAGE)?.let {
                SiteText.normalizeUrl(it.attr("data-src").ifBlank { it.attr("src") })
            }
            byId[bookId] = BookCandidate(
                siteKey = SiteSelectors.Fanqie.SITE_KEY,
                siteBookId = bookId,
                url = "https://fanqienovel.com/page/" + bookId,
                title = title,
                author = SiteText.author(card.selectFirst(".author-name-text, .author, .book-author")?.text()),
                wordCount = SiteText.wordCount(card.selectFirst(".word-count, .info-count-word")?.text()),
                status = SiteText.status(card.selectFirst(".status, .info-label-yellow")?.text()),
                coverUrl = cover,
            )
        }
        return byId.values.toList()
    }

    fun parseDetail(html: String, url: String): BookDetail {
        if (html.isBlank()) throw FetchError.Parse()
        val doc = Jsoup.parse(html, url)

        // 同一作品的 DOM 字数通常只有一位小数，页面公开的 page.wordNumber 保留到个位。
        val state = html.substringAfter("window.__INITIAL_STATE__=", "").substringBefore("</script>")
        val page = if (state.isEmpty()) null else try {
            (Json.parseToJsonElement(state.substringBeforeLast("};", "") + "}") as? JsonObject)
                ?.get("page") as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        fun field(key: String) = (page?.get(key) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
        val title = doc.selectFirst(SiteSelectors.Fanqie.DETAIL_TITLE)
            ?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: field("bookName") ?: throw FetchError.Parse()
        val bookId = Regex(SiteSelectors.Fanqie.DETAIL_ID_REGEX).find(url)?.groupValues?.get(1)
            ?: throw FetchError.Parse()

        if (field("bookId")?.let { it != bookId } == true) throw FetchError.Parse("作品编号不匹配")
        return BookDetail(
            title = title,
            author = SiteText.author(doc.selectFirst(SiteSelectors.Fanqie.DETAIL_AUTHOR)?.text()) ?: field("author"),
            wordCount = field("wordNumber")?.toIntOrNull()?.takeIf { it > 0 } ?: SiteText.wordCount(doc.selectFirst(SiteSelectors.Fanqie.DETAIL_WORD_COUNT)?.text()),
            status = SiteText.status(doc.selectFirst(SiteSelectors.Fanqie.DETAIL_STATUS)?.text()),
            coverUrl = doc.selectFirst(SiteSelectors.Fanqie.DETAIL_COVER)?.let {
                SiteText.normalizeUrl(it.attr("src").ifBlank { it.attr("data-src") })
            } ?: SiteText.normalizeUrl(field("thumbUri")),
            intro = IntroText.fromElement(doc.selectFirst(SiteSelectors.Fanqie.DETAIL_INTRO))
                ?: IntroText.normalize(field("abstract")),
            siteBookId = bookId,
            url = url,
        )
    }
}
