package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 候选合并/去重：同站同 id 只留第一次，跨站同 id 视为不同书。 */
class CandidateMergeTest {

    private fun candidate(
        siteKey: String,
        siteBookId: String,
        title: String = "书" + siteBookId,
        author: String? = null,
    ) = BookCandidate(
        siteKey = siteKey,
        siteBookId = siteBookId,
        url = "https://example.com/" + siteKey + "/" + siteBookId,
        title = title,
        author = author,
        wordCount = null,
        status = NovelStatus.UNKNOWN,
        coverUrl = null,
    )

    @Test
    fun 精确匹配优先且同名跨站保留() {
        val hits = listOf("新书迹", "书迹续集", "书 迹", "书迹").mapIndexed { i, title ->
            candidate(if (i == 3) "fanqie" else "qidian", "$i", title)
        }
        assertEquals(listOf("2", "3", "1", "0"),
            CandidateMerger.merge(listOf(SiteSearchResult("", hits)), "书迹").map { it.siteBookId })
    }

    @Test
    fun 同站同id只保留第一次出现() {
        val results = listOf(
            SiteSearchResult(
                siteKey = "qidian",
                candidates = listOf(candidate("qidian", "1", "第一次"), candidate("qidian", "2")),
            ),
            SiteSearchResult(
                siteKey = "qidian",
                // 同一页重复渲染（滚动加载）会再出现一次 id=1
                candidates = listOf(candidate("qidian", "1", "第二次"), candidate("qidian", "3")),
            ),
        )

        val merged = CandidateMerger.merge(results)

        assertEquals(listOf("1", "2", "3"), merged.map { it.siteBookId })
        assertEquals("第一次", merged.first().title)
    }

    @Test
    fun 跨站同id视为不同书都保留() {
        val results = listOf(
            SiteSearchResult("qidian", listOf(candidate("qidian", "42"))),
            SiteSearchResult("ciweimao", listOf(candidate("ciweimao", "42"))),
        )

        val merged = CandidateMerger.merge(results)

        assertEquals(2, merged.size)
        assertEquals(listOf("qidian", "ciweimao"), merged.map { it.siteKey })
    }

    @Test
    fun 合并顺序按站点顺序与站内原顺序且不含空键候选() {
        val results = listOf(
            SiteSearchResult(
                "qidian",
                listOf(candidate("qidian", "1"), candidate("", "2"), candidate("qidian", "")),
            ),
            SiteSearchResult("ciweimao", listOf(candidate("ciweimao", "3"))),
        )

        val merged = CandidateMerger.merge(results)

        assertEquals(listOf("1", "3"), merged.map { it.siteBookId })
        assertTrue(merged.none { it.siteKey.isBlank() || it.siteBookId.isBlank() })
    }

    @Test
    fun 单站去重与合并且同一规则() {
        val candidates = listOf(
            candidate("faloo", "9"),
            candidate("faloo", "9"),
            candidate("faloo", "8"),
        )

        assertEquals(listOf("9", "8"), CandidateMerger.dedupe(candidates).map { it.siteBookId })
        assertEquals(
            CandidateMerger.dedupe(candidates),
            CandidateMerger.merge(listOf(SiteSearchResult("faloo", candidates))),
        )
    }

    @Test
    fun 空结果与全空输入返回空列表() {
        assertEquals(emptyList<BookCandidate>(), CandidateMerger.merge(emptyList()))
        assertEquals(emptyList<BookCandidate>(), CandidateMerger.dedupe(emptyList()))
        assertEquals(
            emptyList<BookCandidate>(),
            CandidateMerger.merge(listOf(SiteSearchResult("qidian", emptyList()))),
        )
    }

    @Test
    fun 每站命中条数按结果顺序统计() {
        val counts = CandidateMerger.countBySite(
            listOf(
                SiteSearchResult("qidian", listOf(candidate("qidian", "1"), candidate("qidian", "2"))),
                SiteSearchResult("ciweimao", listOf(candidate("ciweimao", "3"))),
            ),
        )

        assertEquals(listOf("qidian" to 2, "ciweimao" to 1), counts.toList())
    }
}
