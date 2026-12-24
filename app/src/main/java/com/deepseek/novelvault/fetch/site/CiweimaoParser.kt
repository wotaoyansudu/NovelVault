package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.IntroText
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import org.jsoup.Jsoup

/**
 * 刺猬猫页面解析（实测入口：www 站 get-search-book-list 路由 + /book/{id} 详情页）。
 *
 * 首页在移动 UA 下会 302 到 wap 站，wap 站没有可用的搜索路由（404）；
 * 因此抓取统一用桌面 UA 直接请求 PC 站，见 [com.deepseek.novelvault.fetch.selectors.SiteUserAgents.DESKTOP]。
 */
object CiweimaoParser {

    fun parseSearch(html: String): List<BookCandidate> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, "https://www.ciweimao.com")
        if (doc.title().startsWith("验证码")) throw FetchError.Blocked()
        return doc.select(SiteSelectors.Ciweimao.SEARCH_ITEM).mapNotNull { item ->
            val bookId = item.attr("data-book-id").trim()
            if (!bookId.matches(Regex("[0-9]+"))) return@mapNotNull null
            val anchor = item.selectFirst(SiteSelectors.Ciweimao.SEARCH_TITLE)
            val linkedId = anchor?.attr("href")?.let { Regex(SiteSelectors.Ciweimao.DETAIL_ID_REGEX).find(it) }
                ?.groupValues?.get(1)
            if (linkedId != null && linkedId != bookId) return@mapNotNull null
            val title = item.attr("data-book-name").trim().ifBlank {
                anchor?.attr("title").orEmpty().trim().ifBlank { anchor?.text().orEmpty().trim() }
            }.ifBlank { return@mapNotNull null }
            BookCandidate(
                siteKey = SiteSelectors.Ciweimao.SITE_KEY,
                siteBookId = bookId,
                url = "https://www.ciweimao.com/book/" + bookId,
                title = title,
                author = item.selectFirst(SiteSelectors.Ciweimao.SEARCH_AUTHOR)?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() },
                wordCount = item.attr(SiteSelectors.Ciweimao.SEARCH_WORD_COUNT_ATTR).toIntOrNull(),
                status = null,
                coverUrl = item.selectFirst(SiteSelectors.Ciweimao.SEARCH_COVER)?.let {
                    SiteText.normalizeUrl(it.attr("data-src").ifBlank { it.attr("src") })
                },
            )
        }.distinctBy { it.siteBookId }
    }

    fun parseDetail(html: String, url: String): BookDetail {
        if (html.isBlank()) throw FetchError.Parse()
        val doc = Jsoup.parse(html, url)
        if (doc.title().startsWith("验证码")) throw FetchError.Blocked()

        val titleElement = doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_TITLE)
            ?: throw FetchError.Parse()
        val title = titleElement.ownText().trim().ifEmpty { titleElement.text().trim() }
            .takeIf { it.isNotEmpty() } ?: throw FetchError.Parse()

        val grade = doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_GRADE)?.text().orEmpty()
        val wordCount = Regex(SiteSelectors.Ciweimao.WORD_COUNT_REGEX).find(grade)
            ?.groupValues?.get(1)?.toIntOrNull()
            ?: SiteText.wordCount(grade)

        val bookId = Regex(SiteSelectors.Ciweimao.DETAIL_ID_REGEX).find(url)?.groupValues?.get(1)
            ?: throw FetchError.Parse()

        val canonical = doc.selectFirst("meta[property='og:novel:read_url'], meta[name='og:novel:read_url'], meta[property='og:url']")
            ?.attr("content").orEmpty()
        val actualId = Regex(SiteSelectors.Ciweimao.DETAIL_ID_REGEX).find(canonical)?.groupValues?.get(1)
        if (actualId != null && actualId != bookId) throw FetchError.Parse("作品编号不匹配")
        return BookDetail(
            title = title,
            author = doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_AUTHOR)?.text()?.trim()
                ?.takeIf { it.isNotEmpty() },
            wordCount = wordCount,
            status = SiteText.status(doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_STATUS)?.text()),
            coverUrl = doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_COVER)?.let {
                SiteText.normalizeUrl(it.attr("data-src").ifBlank { it.attr("src") })
            },
            intro = IntroText.fromElement(doc.selectFirst(SiteSelectors.Ciweimao.DETAIL_INTRO)),
            siteBookId = bookId,
            url = url,
        )
    }
}
