package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.data.db.withReading
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class PaperReadingTest {
    private val book = NovelEntity(title = "书", titleNorm = "书", sourceId = 1,
        createdAt = 1, updatedAt = 1, rating = 9.5, wordCount = 12345)

    @Test fun finishedAndReopened() {
        val done = book.withReading(Reading(3, 5, 100), 12)
        assertEquals(100, done.reading.chapter)
        assertEquals(12L, done.finishedAt)
        val pinned = done.withReading(done.reading.copy(pinned = true), 99)
        assertEquals(12L, pinned.finishedAt)
        assertEquals(12L, pinned.lastReadAt)
        assertNull(done.withReading(Reading(1, 5, 100), 20).finishedAt)
    }

    @Test fun droppedReasonClearedOnResume() {
        val dropped = book.withReading(Reading(5, reason = " 节奏 "), 2)
        assertEquals("节奏", dropped.reading.reason)
        assertNull(dropped.withReading(dropped.reading.copy(state = 1), 4).reading.reason)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidProgress() { book.withReading(Reading(1, 6, 5), 2) }

    @Test fun frequentTypesKeepAllLabelsIncludingUnused() {
        val counts = mapOf("校园" to 1, "奇幻" to 3, "冒险" to 2, "都市" to 1, "科幻" to 0)
        assertEquals(listOf("奇幻" to 3, "冒险" to 2, "校园" to 1, "都市" to 1, "科幻" to 0), frequentTypes(counts))
        assertEquals(0, frequentTypes(emptyMap()).size)
    }

    @Test fun annualReportCountsEarlierAdditionsFinishedThisYear() {
        val completed = book.withReading(Reading(3), 1735689600000L)
        val annual = libraryStats(listOf(completed), true, 2025, ZoneOffset.UTC)
        assertEquals(0, annual.count)
        assertEquals(1, annual.finished)
        assertEquals(12345L, annual.words)
        val all = libraryStats(listOf(completed, book.copy(rating = 0.5)), false, 2025, ZoneOffset.UTC)
        assertEquals(listOf(1,0,0,0,1), all.ratings)
    }
}
