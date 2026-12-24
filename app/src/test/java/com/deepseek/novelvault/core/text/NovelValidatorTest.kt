package com.deepseek.novelvault.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelValidatorTest {

    @Test
    fun blankTitleIsBlocking() {
        val result = NovelValidator.title("   ")
        assertEquals("", result.value)
        assertTrue(result.issues.hasBlocking)
        assertEquals("V-01", result.issues.first().code)
    }

    @Test
    fun titleIsTrimmedAndLengthLimited() {
        assertEquals("剑来", NovelValidator.title("  剑来 ").value)

        val exactly = "书".repeat(100)
        assertFalse(NovelValidator.title(exactly).issues.hasBlocking)

        val tooLong = "书".repeat(101)
        val result = NovelValidator.title(tooLong)
        assertTrue(result.issues.hasBlocking)
        assertEquals(100, result.value.length)
    }

    @Test
    fun titleTruncationDoesNotSplitSurrogatePairs() {
        val emoji = "\uD83D\uDE00".repeat(101)
        val result = NovelValidator.title(emoji)
        assertTrue(result.issues.hasBlocking)
        assertEquals(100, result.value.codePointCount(0, result.value.length))
    }

    @Test
    fun authorIsOptionalAndTruncatedAtSixty() {
        assertNull(NovelValidator.author(null).value)
        assertNull(NovelValidator.author("  ").value)
        assertEquals("小殇殇", NovelValidator.author(" 小殇殇 ").value)

        val sixty = "作".repeat(60)
        assertFalse(NovelValidator.author(sixty).issues.hasBlocking)
        val sixtyOne = NovelValidator.author("作".repeat(61))
        assertEquals(IssueSeverity.TRUNCATED, sixtyOne.issues.first().severity)
        assertEquals(60, sixtyOne.value?.length)
    }

    @Test
    fun wordCountRangeIsEnforced() {
        assertNull(NovelValidator.wordCount(null).value)
        assertEquals(0, NovelValidator.wordCount(0).value)
        assertEquals(100_000_000, NovelValidator.wordCount(100_000_000).value)

        assertTrue(NovelValidator.wordCount(-1).issues.hasBlocking)
        assertTrue(NovelValidator.wordCount(100_000_001).issues.hasBlocking)
    }

    @Test
    fun ratingSnapsToHalfStep() {
        assertNull(NovelValidator.rating(null).value)
        assertEquals(8.0, NovelValidator.rating(8.2).value!!, 0.0001)
        assertEquals(8.5, NovelValidator.rating(8.3).value!!, 0.0001)
        assertEquals(8.5, NovelValidator.rating(8.5).value!!, 0.0001)
        assertEquals(10.0, NovelValidator.rating(10.0).value!!, 0.0001)
    }

    @Test
    fun ratingOutsideRangeIsClampedWithWarning() {
        val result = NovelValidator.rating(11.0)
        assertEquals(10.0, result.value!!, 0.0001)
        assertEquals("V-04", result.issues.first().code)
        assertEquals(IssueSeverity.WARNING, result.issues.first().severity)
    }

    @Test
    fun reviewAndIntroAreTruncated() {
        assertNull(NovelValidator.review("  ").value)
        assertNull(NovelValidator.intro(null).value)

        val longReview = NovelValidator.review("评".repeat(10_001))
        assertEquals(10_000, longReview.value?.length)
        assertEquals("V-05", longReview.issues.first().code)

        val longIntro = NovelValidator.intro("介".repeat(5_001))
        assertEquals(5_000, longIntro.value?.length)
        assertEquals("V-06", longIntro.issues.first().code)
    }

    @Test
    fun coverUrlOnlyAcceptsHttpAndHttps() {
        assertEquals("https://example.com/a.jpg", NovelValidator.coverUrl(" https://example.com/a.jpg ").value)
        assertEquals("http://example.com/a.jpg", NovelValidator.coverUrl("http://example.com/a.jpg").value)
        assertNull(NovelValidator.coverUrl(null).value)

        val bad = NovelValidator.coverUrl("ftp://example.com/a.jpg")
        assertNull(bad.value)
        assertEquals("V-07", bad.issues.first().code)
    }

    @Test
    fun tagNameTrimsHashAndValidates() {
        assertEquals("仙侠", NovelValidator.tagName(" #仙侠 ").value)
        assertTrue(NovelValidator.tagName("  ").issues.hasBlocking)
        val longTag = NovelValidator.tagName("标".repeat(21))
        assertTrue(longTag.issues.hasBlocking)
        assertEquals(20, longTag.value.length)
    }

    @Test
    fun tagComparisonIgnoresWhitespaceAndCase() {
        assertEquals("系统流", NovelValidator.tagNameForCompare(" 系统 流 "))
        assertEquals(NovelValidator.tagNameForCompare("Tag"), NovelValidator.tagNameForCompare(" tag "))
    }

    @Test
    fun finishedAtInFutureIsWarningOnly() {
        val now = 1_000_000L
        val past = NovelValidator.finishedAt(now - 1, now)
        assertTrue(past.issues.isEmpty())
        val future = NovelValidator.finishedAt(now + 1, now)
        assertEquals("V-10", future.issues.first().code)
        assertEquals(IssueSeverity.WARNING, future.issues.first().severity)
        assertNull(NovelValidator.finishedAt(null, now).value)
    }

    @Test
    fun bookCountSuggestionAppearsAboveSoftLimit() {
        assertTrue(NovelValidator.bookCountSuggestion(3_000).isEmpty())
        assertEquals("V-11", NovelValidator.bookCountSuggestion(3_001).first().code)
    }
}
