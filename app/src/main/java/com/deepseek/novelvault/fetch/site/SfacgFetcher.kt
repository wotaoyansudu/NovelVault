package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.BookFetcher
import com.deepseek.novelvault.fetch.http.HttpPageClient
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.IntroText
import com.deepseek.novelvault.fetch.selectors.SiteSelectors.Sfacg
import com.deepseek.novelvault.fetch.selectors.SiteUserAgents
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

class SfacgFetcher(private val http: HttpPageClient) : BookFetcher {
    override val siteKey = Sfacg.SITE_KEY

    private suspend fun load(url: String) = try {
        http.get(url, SiteUserAgents.DESKTOP).requireHtml()
    } catch (error: IOException) {
        throw FetchError.Network()
    }

    override suspend fun search(keyword: String): List<BookCandidate> {
        val url = Sfacg.SEARCH_URL_TEMPLATE.format(SiteText.encodeKeyword(keyword))
        val html = load(url)
        return withContext(Dispatchers.Default) {
            SfacgParser.search(html).ifEmpty { throw FetchError.Empty(keyword) }
        }
    }

    override suspend fun detail(candidate: BookCandidate): BookDetail {
        val html = load(Sfacg.DETAIL_URL_TEMPLATE.format(candidate.siteBookId))
        return withContext(Dispatchers.Default) { SfacgParser.detail(html, candidate) }
    }
}

internal object SfacgParser {
    private val info = Regex("""综合信息[：:]\s*(.+?)/\d{4}/\d+/\d+\s+\d+:\d+:\d+""")

    private fun cover(raw: String?): String? =
        SiteText.normalizeUrl(raw)?.replaceFirst("http://rs.sfacg.com/", "https://rs.sfacg.com/")

    fun search(html: String): List<BookCandidate> {
        val doc = Jsoup.parse(html, "https://book.sfacg.com/")
        return doc.select(Sfacg.LINK).mapNotNull { a ->
            val book = BookLinks.parse(a.absUrl("href"))?.takeIf { it.siteKey == Sfacg.SITE_KEY }
                ?: return@mapNotNull null
            val title = a.text().trim().ifEmpty { return@mapNotNull null }
            val card = a.closest(Sfacg.CARD)
            val text = card?.text().orEmpty()
            val match = info.find(text)
            book.copy(
                title = title,
                author = SiteText.author(match?.groupValues?.get(1)),
                coverUrl = cover(card?.selectFirst(Sfacg.IMAGE)?.attr("src")),
                intro = match?.let { text.substring(it.range.last + 1).trim().ifEmpty { null } },
            )
        }.distinctBy { it.siteBookId }
    }

    fun detail(html: String, candidate: BookCandidate): BookDetail {
        val url = Sfacg.DETAIL_URL_TEMPLATE.format(candidate.siteBookId)
        val doc = Jsoup.parse(html, url)
        val title = doc.selectFirst(Sfacg.TITLE)?.ownText()?.trim()?.ifEmpty { null }
            ?: throw FetchError.Parse()
        val stats = doc.selectFirst(Sfacg.STATS)?.text()
        val image = doc.select(Sfacg.COVER).firstOrNull {
            BookLinks.parse(it.parent()?.absUrl("href").orEmpty())?.siteBookId == candidate.siteBookId
        }
        return BookDetail(
            title = title,
            author = SiteText.author(doc.selectFirst(Sfacg.AUTHOR)?.text()) ?: candidate.author,
            wordCount = SiteText.wordCount(stats),
            status = SiteText.status(stats),
            coverUrl = cover(image?.attr("src")) ?: candidate.coverUrl,
            intro = IntroText.fromElement(doc.selectFirst(Sfacg.INTRO)) ?: candidate.intro,
            siteBookId = candidate.siteBookId,
            url = url,
        )
    }
}
