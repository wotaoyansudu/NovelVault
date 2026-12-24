package com.deepseek.novelvault.core.text

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun wordCountNullShowsDash() {
        assertEquals("—", Formatters.formatWordCount(null))
    }

    @Test
    fun wordCountBelowTenThousandUsesGrouping() {
        assertEquals("0 字", Formatters.formatWordCount(0))
        assertEquals("8,540 字", Formatters.formatWordCount(8_540))
        assertEquals("9,999 字", Formatters.formatWordCount(9_999))
    }

    @Test
    fun wordCountAtLeastTenThousandUsesWanWithOneDecimalTruncated() {
        assertEquals("1.0 万字", Formatters.formatWordCount(10_000))
        assertEquals("1,234.5 万字", Formatters.formatWordCount(12_345_678))
        assertEquals("10,000.0 万字", Formatters.formatWordCount(100_000_000))
    }

    @Test
    fun ratingFormatting() {
        assertEquals("未评分", Formatters.formatRating(null))
        assertEquals("0.0 / 10", Formatters.formatRating(0.0))
        assertEquals("8.5 / 10", Formatters.formatRating(8.5))
        assertEquals("10.0 / 10", Formatters.formatRating(10.0))
    }

    @Test
    fun starsForNullRatingAreAllEmpty() {
        val stars = Formatters.starRating(null)
        assertEquals(0, stars.fullStars)
        assertFalse(stars.hasHalfStar)
        assertEquals(5, stars.emptyStars)
    }

    @Test
    fun starsForEightPointFive() {
        val stars = Formatters.starRating(8.5)
        assertEquals(4, stars.fullStars)
        assertTrue(stars.hasHalfStar)
        assertEquals(0, stars.emptyStars)
    }

    @Test
    fun starsForPerfectAndWholeRatings() {
        val perfect = Formatters.starRating(10.0)
        assertEquals(5, perfect.fullStars)
        assertFalse(perfect.hasHalfStar)

        val eight = Formatters.starRating(8.0)
        assertEquals(4, eight.fullStars)
        assertFalse(eight.hasHalfStar)
        assertEquals(1, eight.emptyStars)
    }

    @Test
    fun starsForNineAndSeven() {
        assertTrue(Formatters.starRating(9.0).hasHalfStar)
        assertEquals(4, Formatters.starRating(9.0).fullStars)
        assertEquals(3, Formatters.starRating(7.0).fullStars)
        assertTrue(Formatters.starRating(7.0).hasHalfStar)
    }

    @Test
    fun dateFormattingUsesGivenZone() {
        assertEquals("2026-11-24", Formatters.formatDate(millis(2026, 11, 24, 21, 10), zone))
        assertEquals("2026-11-24 21:10", Formatters.formatDateTime(millis(2026, 11, 24, 21, 10), zone))
    }

    @Test
    fun relativeReadTodayAndYesterday() {
        val now = millis(2026, 11, 24, 22, 0)
        assertEquals("今天 21:10", Formatters.formatRelativeRead(now, millis(2026, 11, 24, 21, 10), zone))
        assertEquals("昨天 09:30", Formatters.formatRelativeRead(now, millis(2026, 11, 23, 9, 30), zone))
        assertEquals("2026-11-20", Formatters.formatRelativeRead(now, millis(2026, 11, 20, 8, 0), zone))
    }

    @Test
    fun updatedAgoShowsDaysThenDate() {
        val now = millis(2026, 11, 24, 12, 0)
        assertEquals("今天", Formatters.formatUpdatedAgo(now, millis(2026, 11, 24, 8, 0), zone))
        assertEquals("3 天前", Formatters.formatUpdatedAgo(now, millis(2026, 11, 21, 8, 0), zone))
        assertEquals("2026-11-15", Formatters.formatUpdatedAgo(now, millis(2026, 11, 15, 8, 0), zone))
    }
}
