package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.IntroText
import com.deepseek.novelvault.fetch.model.NovelStatus
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import org.jsoup.Jsoup

/**
 * 飞卢小说（b.faloo.com）页面解析。
 *
 * 站点是服务端渲染的 GB2312 页面（HttpPageClient 负责解码）；搜索入口是
 * `/l/0/1.html?t=1&k={kw}`，详情是 `/{id}.html`。
 *
 * 注意：飞卢不暴露「连载/完结」状态（og:novel:status 为空，页面也没有状态文案，
 * 列表页也不按书标注）。按用户决策 2026-11-24：显式映射为 [NovelStatus.UNKNOWN]（落库 2），
 * UI 显示「未知」并由用户手改；绝不默认成连载或完结。这是站点数据缺失，不是解析失败。
 */
object FeilooParser {

    fun parseSearch(html: String): List<BookCandidate> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, "https://b.faloo.com")
        val items = if (doc.getElementById("BookContent") != null) doc.select("#BookContent .TwoBox02_02")
            else doc.select(SiteSelectors.Feiloo.SEARCH_ITEM)
        return items.mapNotNull { item ->
            val titleAnchor = item.selectFirst(SiteSelectors.Feiloo.SEARCH_TITLE)
                ?: return@mapNotNull null
            val href = titleAnchor.attr("abs:href").ifBlank { titleAnchor.attr("href") }
            val bookId = Regex(SiteSelectors.Feiloo.DETAIL_ID_REGEX).find(href)
                ?.groupValues?.get(1) ?: return@mapNotNull null
            val title = titleAnchor.attr("title").trim().ifBlank { titleAnchor.text().trim() }
            if (title.isEmpty()) return@mapNotNull null

            val author = item.selectFirst(SiteSelectors.Feiloo.SEARCH_AUTHOR)?.let {
                it.attr("title").trim().ifBlank { it.text().trim() }
            }?.takeIf { it.isNotEmpty() }

            BookCandidate(
                siteKey = SiteSelectors.Feiloo.SITE_KEY,
                siteBookId = bookId,
                url = "https://b.faloo.com/" + bookId + ".html",
                title = title,
                author = author,
                wordCount = item.select(".TwoBox02_05 span").firstOrNull { it.ownText().startsWith("字数") }
                    ?.let { SiteText.wordCount(it.ownText()) },
                intro = item.selectFirst(".TwoBox02_06 a")?.text()?.trim(),
                status = NovelStatus.UNKNOWN,
                coverUrl = item.selectFirst(SiteSelectors.Feiloo.SEARCH_COVER)?.let {
                    SiteText.normalizeUrl(it.attr("data-original").ifBlank { it.attr("src") })
                },
            )
        }.distinctBy { it.siteBookId }
    }

    fun parseDetail(html: String, url: String): BookDetail {
        if (html.isBlank()) throw FetchError.Parse()
        val doc = Jsoup.parse(html, url)

        fun meta(name: String) = doc.selectFirst("meta[name='$name'], meta[property='$name']")
            ?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
        val title = doc.selectFirst(SiteSelectors.Feiloo.DETAIL_TITLE)?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: meta("og:novel:book_name") ?: throw FetchError.Parse()

        val author = doc.selectFirst(SiteSelectors.Feiloo.DETAIL_AUTHOR)?.let {
            it.attr("title").trim().ifBlank { it.text().trim() }
        }?.takeIf { it.isNotEmpty() }

            ?: meta("og:novel:author")
        val wordCount = doc.select(SiteSelectors.Feiloo.DETAIL_WORD_ITEM)
            .firstOrNull { it.text().contains("已写") }
            ?.select(SiteSelectors.Feiloo.DETAIL_WORD_DIGITS)
            ?.joinToString(separator = "") { it.text().trim() }
            ?.toIntOrNull()

        // 简介按段落拼接：站点在末尾附了一句「飞卢小说网提醒您…」的免责声明，逐段过滤掉。
        // 简介逐段保留（M5.4）：<p> 内部的 <br> 也算段内换行；末尾「飞卢小说网提醒您…」按段过滤。
        val intro = doc.selectFirst(SiteSelectors.Feiloo.DETAIL_INTRO)?.let { element ->
            IntroText.fromElement(element)
                ?.lines()
                ?.filterNot { it.contains("飞卢小说网提醒您") }
                ?.joinToString("\n")
                ?.let(IntroText::normalize)
        }

        val bookId = Regex(SiteSelectors.Feiloo.DETAIL_ID_REGEX).find(url)?.groupValues?.get(1)
            ?: throw FetchError.Parse()

        val canonical = doc.selectFirst("meta[property='og:novel:read_url'], meta[name='og:novel:read_url'], meta[property='og:url']")
            ?.attr("content").orEmpty()
        val actualId = Regex(SiteSelectors.Feiloo.DETAIL_ID_REGEX).find(canonical)?.groupValues?.get(1)
        if (actualId != null && actualId != bookId) throw FetchError.Parse("作品编号不匹配")
        return BookDetail(
            title = title,
            author = author,
            wordCount = wordCount,
            // 站点不提供状态：显式 UNKNOWN（落库 2），不猜。
            status = SiteText.status(meta("og:novel:status")) ?: NovelStatus.UNKNOWN,
            coverUrl = doc.selectFirst(SiteSelectors.Feiloo.DETAIL_COVER)?.let {
                SiteText.normalizeUrl(it.attr("data-original").ifBlank { it.attr("src") })
            } ?: SiteText.normalizeUrl(meta("og:image")),
            intro = intro ?: IntroText.normalize(meta("og:description") ?: meta("description").orEmpty()),
            siteBookId = bookId,
            url = url,
        )
    }
}
