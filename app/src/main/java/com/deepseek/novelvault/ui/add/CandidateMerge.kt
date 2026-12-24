package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.site.TitleMatch
import com.deepseek.novelvault.fetch.model.BookCandidate

/** 一个站点的搜索结果：「全部」并查时按站收集，UI 用它显示「起点 3 条 / 刺猬猫 2 条」。 */
data class SiteSearchResult(
    val siteKey: String,
    val candidates: List<BookCandidate>,
)

/**
 * 候选清单的合并与去重（纯逻辑，单测覆盖）。
 *
 * 去重键是 **(站点键, 站点书籍 id)**：
 * - 同一页重复渲染出同一本书（WebView 滚动加载、卡片嵌套）→ 只留第一次出现；
 * - 不同站点的同名书 id 恰好相同 → 视为不同书，都保留（用户可能想按站对比）。
 */
object CandidateMerger {

    fun merge(results: List<SiteSearchResult>) = merge(results, "")

    fun merge(results: List<SiteSearchResult>, keyword: String): List<BookCandidate> {
        val seen = linkedSetOf<Pair<String, String>>()
        val merged = ArrayList<BookCandidate>()
        for (result in results) {
            for (candidate in result.candidates) {
                // 没有站点键或书籍 id 的候选无法继续抓详情，直接丢弃而不是留给 UI 点出空指针。
                if (candidate.siteKey.isBlank() || candidate.siteBookId.isBlank()) continue
                if (seen.add(candidate.siteKey to candidate.siteBookId)) merged += candidate
            }
        }
        if (keyword.isBlank()) return merged
        return TitleMatch.ranked(merged, keyword)
    }

    /** 单站场景（与 merge 同一去重规则）。 */
    fun dedupe(candidates: List<BookCandidate>): List<BookCandidate> =
        merge(listOf(SiteSearchResult(siteKey = "", candidates = candidates)))

    /** 每站命中条数（按结果顺序），用于「「斗罗大陆」找到 3 条」这类标题。 */
    fun countBySite(results: List<SiteSearchResult>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (result in results) {
            counts[result.siteKey] = (counts[result.siteKey] ?: 0) + result.candidates.size
        }
        return counts
    }
}
