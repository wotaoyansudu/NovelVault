package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.model.BookCandidate
import java.text.Normalizer

/** 只在比较时折叠标点、全半角和空格，展示及存储始终沿用站点原名。 */
internal object TitleMatch {
    fun clean(input: String): String = input.trim().removeSurrounding("《", "》").trim()

    fun key(title: String): String {
        val normalized = Normalizer.normalize(clean(title), Normalizer.Form.NFKC).lowercase()
        return normalized.filter { it.isLetterOrDigit() }.ifEmpty { normalized.trim() }
    }

    // 已归一化的书名和查询。完整命中、前缀、连续包含、少量漏字依次降级。
    fun rank(title: String, query: String): Int? {
        if (query.isEmpty()) return null
        if (title == query) return 0
        val start = title.indexOf(query)
        if (start == 0) return 1
        if (start > 0) return 2
        if (query.length < 2 || query.length >= title.length) return null
        val maxGap = if (query.length == 2) 1 else 2
        var best = maxGap + 1
        for (i in title.indices) {
            if (title[i] != query.first()) continue
            var matched = 1
            var pos = i + 1
            while (pos < title.length && matched < query.length && pos - i - matched <= maxGap) {
                if (title[pos++] == query[matched]) matched++
            }
            if (matched == query.length) best = minOf(best, pos - i - matched)
        }
        return if (best <= maxGap) 2 + best else null
    }

    fun matches(title: String, keyword: String): Boolean = rank(key(title), key(keyword)) != null

    fun ranked(items: List<BookCandidate>, keyword: String): List<BookCandidate> {
        val query = key(keyword)
        return items.mapNotNull { book ->
            val title = key(book.title)
            rank(title, query)?.let { Triple(it, title.length, book) }
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    }

    fun relevant(items: List<BookCandidate>, keyword: String): List<BookCandidate> =
        ranked(items, keyword).distinctBy { it.siteBookId }
}
