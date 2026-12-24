package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.ui.components.highlightRanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书架纯逻辑单测（不依赖 Compose UI / 数据库）。
 *
 * 覆盖验收里能在 JVM 上证明的部分：搜索命中简介/评价的摘要、命中高亮区间、
 * 高级条件计数、评分与读完年份格式化，以及 500 行展示模型的映射成本。
 */
class ShelfLogicTest {

    private fun row(
        id: Long = 1L,
        title: String = "惊鸿",
        author: String? = "某某某",
        intro: String? = null,
        review: String? = null,
        rating: Double? = 7.0,
        wordCount: Int? = 320_000,
        status: NovelStatus = NovelStatus.SERIALIZING,
        finishedAt: Long? = null,
        tags: List<String> = emptyList(),
    ) = ShelfRow(
        id = id,
        title = title,
        author = author,
        sourceName = "番茄小说",
        status = status,
        rating = rating,
        wordCount = wordCount,
        coverFile = null,
        coverUrl = null,
        intro = intro,
        review = review,
        createdAt = 0L,
        finishedAt = finishedAt,
        tags = tags,
    )

    @Test
    fun searchSnippetPrefersIntroOverReview() {
        val target = row(
            intro = "七年前，家族被灭，楚风带着宗门传承下山。",
            review = "评价也提到宗门，但简介优先。",
        )
        val snippet = searchSnippet(target, "宗门")
        assertNotNull(snippet)
        assertEquals(SearchHitField.INTRO, snippet!!.field)
        assertTrue(snippet.text.contains("宗门"))
    }

    @Test
    fun searchSnippetFallsBackToReview() {
        val target = row(
            intro = "七年前，家族被灭。",
            review = "前期爽点密集，后期宗门戏份太少。",
        )
        val snippet = searchSnippet(target, "宗门")
        assertNotNull(snippet)
        assertEquals(SearchHitField.REVIEW, snippet!!.field)
        assertTrue(snippet.text.contains("宗门"))
    }

    @Test
    fun searchSnippetReturnsNullWhenOnlyTitleOrAuthorMatches() {
        val target = row(title = "宗门", author = "宗门作者")
        assertNull(searchSnippet(target, "宗门"))
        assertNull(searchSnippet(target, "  "))
    }

    @Test
    fun searchSnippetFallsBackToTagWhenIntroAndReviewMiss() {
        val target = row(tags = listOf("宗门流", "仙侠"))
        val snippet = searchSnippet(target, "宗门")
        assertNotNull(snippet)
        assertEquals(SearchHitField.TAG, snippet!!.field)
        assertEquals("宗门流", snippet.text)
    }

    @Test
    fun tagSnippetIsOnlyProducedWhenKeywordMatchesTheTag() {
        val target = row(tags = listOf("宗门流"))
        assertNull(searchSnippet(target, "剑来"))
    }

    @Test
    fun snippetAroundKeepsContextAndAddsEllipsisOnTruncation() {
        val text = "很长的开头".repeat(10) + "宗门" + "很长的结尾".repeat(10)
        val snippet = snippetAround(text, "宗门", radius = 4)
        assertTrue(snippet.contains("宗门"))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
    }

    @Test
    fun snippetAroundCollapsesWhitespace() {
        val snippet = snippetAround("第一行\n\n第二行\t宗门", "宗门", radius = 100)
        assertTrue(snippet.contains("宗门"))
        assertTrue(!snippet.contains("\n"))
        assertTrue(!snippet.contains("\t"))
    }

    @Test
    fun highlightRangesFindsEveryHitIgnoringCase() {
        val ranges = highlightRanges("Abc abc ABC", "abc")
        assertEquals(3, ranges.size)
        assertEquals(0, ranges[0].first)
        assertEquals(2, ranges[0].last)
        assertEquals(8, ranges[2].first)
    }

    @Test
    fun highlightRangesHandlesChineseAndEmptyKeyword() {
        assertEquals(2, highlightRanges("宗门与宗门", "宗门").size)
        assertTrue(highlightRanges("宗门", null).isEmpty())
        assertTrue(highlightRanges("宗门", "  ").isEmpty())
    }

    @Test
    fun advancedOnlyConditionCountExcludesChips() {
        assertEquals(0, advancedOnlyConditionCount(NovelFilter(sourceIds = setOf(1L), status = NovelStatus.UNKNOWN, tagIds = setOf(1L))))
        assertEquals(1, advancedOnlyConditionCount(NovelFilter(ratingMin = 8.0)))
        assertEquals(2, advancedOnlyConditionCount(NovelFilter(ratingMin = 8.0, wordMin = 100_000)))
        assertEquals(3, advancedOnlyConditionCount(NovelFilter(ratingMin = 8.0, wordMin = 100_000, createdFrom = 1L)))
    }

    @Test
    fun advancedConditionCountCountsGroupsNotRawValues() {
        assertEquals(0, advancedConditionCount(NovelFilter()))
        assertEquals(
            1,
            advancedConditionCount(NovelFilter(wordMin = 100_000, wordMax = 500_000)),
        )
        assertEquals(
            6,
            advancedConditionCount(
                NovelFilter(
                    ratingMin = 8.0,
                    wordMin = 100_000,
                    createdFrom = 1L,
                    createdTo = 2L,
                    finishedYear = 2025,
                    tagIds = setOf(1L, 2L),
                    manualOnly = true,
                ),
            ),
        )
    }

    @Test
    fun ratingTextUsesOneDecimalOrEmpty() {
        assertEquals("8.5", ratingText(8.5))
        assertEquals("10.0", ratingText(10.0))
        assertEquals("", ratingText(null))
    }

    @Test
    fun finishedYearOptionsDescendFromNow() {
        val now = java.time.LocalDate.of(2026, 11, 24)
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val years = finishedYearOptions(now)
        assertEquals(10, years.size)
        assertEquals(2026, years.first())
        assertEquals(2017, years.last())
    }

    @Test
    fun mappingFiveHundredRowsStaysLinearAndFast() {
        val entities = (1..500).map { index ->
            NovelEntity(
                title = "书$index",
                titleNorm = "书$index",
                sourceId = 1L,
                createdAt = index.toLong(),
                updatedAt = index.toLong(),
            )
        }
        val started = System.nanoTime()
        val rows = entities.map { it.toShelfRow("番茄小说") }
        val hits = rows.count { searchSnippet(it, "宗门") != null }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(500, rows.size)
        assertEquals(0, hits)
        // 只做内存映射，不触碰数据库；500 行远低于 500ms。
        assertTrue("500 行映射耗时 " + elapsedMs + "ms", elapsedMs < 500)
    }
}