package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.model.NovelStatus
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelQueryBuilderTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    @Test
    fun emptyFilterBecomesOneEqualsOne() {
        val clause = NovelQueryBuilder.where(NovelFilter(), zone)
        assertEquals("1=1", clause.sql)
        assertTrue(clause.args.isEmpty())
    }

    @Test
    fun keywordSearchesFiveColumnsWithFiveArguments() {
        val clause = NovelQueryBuilder.where(NovelFilter(keyword = " 宗门 "), zone)
        assertTrue(clause.sql.contains("title LIKE ?"))
        assertTrue(clause.sql.contains("IFNULL(review, '') LIKE ?"))
        assertTrue(clause.sql.contains("novel_tags"))
        assertEquals(5, clause.args.size)
        assertTrue(clause.args.all { it == "%宗门%" })
    }

    @Test
    fun sourceStatusAndRatingFilters() {
        val clause = NovelQueryBuilder.where(
            NovelFilter(
                sourceIds = setOf(1L, 2L),
                status = NovelStatus.COMPLETED,
                ratingMin = 8.0,
            ),
            zone,
        )
        assertEquals("source_id IN (?,?) AND status = ? AND (rating IS NOT NULL AND rating >= ?)", clause.sql)
        assertEquals(listOf<Any?>(1L, 2L, 1, 8.0), clause.args)
    }

    @Test
    fun wordRangeAndCreatedRangeFilters() {
        val clause = NovelQueryBuilder.where(
            NovelFilter(wordMin = 100_000, wordMax = 5_000_000, createdFrom = 10L, createdTo = 20L),
            zone,
        )
        assertEquals(
            "(word_count IS NOT NULL AND word_count >= ?) AND (word_count IS NOT NULL AND word_count <= ?) AND created_at >= ? AND created_at <= ?",
            clause.sql,
        )
        assertEquals(listOf<Any?>(100_000, 5_000_000, 10L, 20L), clause.args)
    }

    @Test
    fun finishedYearUsesZoneAwareRange() {
        val clause = NovelQueryBuilder.where(NovelFilter(finishedYear = 2026), zone)
        assertEquals("finished_at BETWEEN ? AND ?", clause.sql)
        val start = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        assertEquals(listOf<Any?>(start, end), clause.args)
    }

    @Test
    fun manualOnlyAndTagFilters() {
        val clause = NovelQueryBuilder.where(
            NovelFilter(manualOnly = true, tagIds = setOf(3L, 4L)),
            zone,
        )
        assertEquals("manual_entry = 1 AND id IN (SELECT novel_id FROM novel_tags WHERE tag_id IN (?,?))", clause.sql)
        assertEquals(listOf<Any?>(3L, 4L), clause.args)
    }

    @Test
    fun allConditionsAreJoinedWithAnd() {
        val clause = NovelQueryBuilder.where(
            NovelFilter(
                keyword = "剑",
                sourceIds = setOf(2L),
                status = NovelStatus.SERIALIZING,
                ratingMin = 7.0,
                wordMin = 1,
                wordMax = 2,
                createdFrom = 3L,
                createdTo = 4L,
                finishedYear = 2026,
                manualOnly = true,
                tagIds = setOf(5L),
            ),
            zone,
        )
        assertEquals(15, clause.args.size)
        assertTrue(clause.sql.contains("manual_entry = 1"))
        assertTrue(clause.sql.contains("FROM novel_tags WHERE tag_id IN (?)"))
    }

    @Test
    fun sortSqlIsWhitelisted() {
        assertEquals("created_at DESC", NovelSortKey.CREATED_DESC.sql)
        assertEquals("rating IS NULL, rating DESC", NovelSortKey.RATING_DESC.sql)
        assertEquals("word_count IS NULL, word_count DESC", NovelSortKey.WORD_DESC.sql)
        assertEquals("title COLLATE NOCASE ASC", NovelSortKey.TITLE_ASC.sql)
        assertEquals("finished_at IS NULL, finished_at DESC", NovelSortKey.FINISHED_DESC.sql)
    }

    @Test
    fun selectAndCountSqlAppendOrderAndWhere() {
        val select = NovelQueryBuilder.selectSql(NovelFilter(keyword = "剑"), NovelSortKey.TITLE_ASC, zone)
        assertTrue(select.sql.startsWith("SELECT * FROM novels WHERE "))
        assertTrue(select.sql.endsWith(" ORDER BY title COLLATE NOCASE ASC"))

        val count = NovelQueryBuilder.countSql(NovelFilter(manualOnly = true), zone)
        assertEquals("SELECT COUNT(*) FROM novels WHERE manual_entry = 1", count.sql)
    }
}
