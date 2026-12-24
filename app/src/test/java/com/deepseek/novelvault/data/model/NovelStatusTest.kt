package com.deepseek.novelvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 落库值口径（docs/04 §2、§5.1）：0 连载 / 1 完结 / 2 未知；
 * 脏值一律「未知」，绝不静默回落成「连载」。
 */
class NovelStatusTest {

    @Test
    fun `落库值与文档一致且无重复`() {
        assertEquals(0, NovelStatus.SERIALIZING.dbValue)
        assertEquals(1, NovelStatus.COMPLETED.dbValue)
        assertEquals(2, NovelStatus.UNKNOWN.dbValue)
        assertEquals(3, NovelStatus.entries.size)
        assertEquals(3, NovelStatus.entries.map { it.dbValue }.toSet().size)
        NovelStatus.entries.forEach { status -> assertEquals(status.dbValue, status.toDb()) }
    }

    @Test
    fun `fromDb认0到2`() {
        assertEquals(NovelStatus.SERIALIZING, NovelStatus.fromDb(0))
        assertEquals(NovelStatus.COMPLETED, NovelStatus.fromDb(1))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromDb(2))
    }

    @Test
    fun `fromDb对脏值一律回落未知`() {
        for (value in listOf(3, 4, 99, -1, -99, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(
                "fromDb(" + value + ") 不应猜成连载/完结",
                NovelStatus.UNKNOWN,
                NovelStatus.fromDb(value),
            )
        }
        assertNotEquals(NovelStatus.SERIALIZING, NovelStatus.fromDb(99))
    }

    @Test
    fun `toDb与fromDb往返一致`() {
        NovelStatus.entries.forEach { status ->
            assertEquals(status, NovelStatus.fromDb(status.toDb()))
        }
    }

    @Test
    fun `fromLabel大小写不敏感`() {
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel("UNKNOWN"))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel("unknown"))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel("  Unknown  "))
        assertEquals(NovelStatus.SERIALIZING, NovelStatus.fromLabel("SERIALIZING"))
        assertEquals(NovelStatus.SERIALIZING, NovelStatus.fromLabel("serializing"))
        assertEquals(NovelStatus.COMPLETED, NovelStatus.fromLabel("Completed"))
    }

    @Test
    fun `fromLabel对缺失与未知字符串回落未知而不是连载`() {
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel(null))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel(""))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel("   "))
        assertEquals(NovelStatus.UNKNOWN, NovelStatus.fromLabel("SEPIA"))
        assertNotEquals(NovelStatus.SERIALIZING, NovelStatus.fromLabel("SEPIA"))
    }
}
