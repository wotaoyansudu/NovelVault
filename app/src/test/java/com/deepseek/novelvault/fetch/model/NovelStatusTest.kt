package com.deepseek.novelvault.fetch.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** M5.3：UNKNOWN 的落库值与双向映射（novels.status 是 INTEGER，2 可直接存，不需要迁移）。 */
class NovelStatusTest {

    @Test
    fun `落库值固定为 0 1 2`() {
        assertEquals(0, NovelStatus.SERIALIZING.dbValue)
        assertEquals(1, NovelStatus.FINISHED.dbValue)
        assertEquals(2, NovelStatus.UNKNOWN.dbValue)
    }

    @Test
    fun `statusFromInt 与 intFromStatus 双向一致`() {
        assertEquals(NovelStatus.SERIALIZING, statusFromInt(0))
        assertEquals(NovelStatus.FINISHED, statusFromInt(1))
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(2))

        assertEquals(0, intFromStatus(NovelStatus.SERIALIZING))
        assertEquals(1, intFromStatus(NovelStatus.FINISHED))
        assertEquals(2, intFromStatus(NovelStatus.UNKNOWN))

        NovelStatus.entries.forEach { status ->
            assertEquals(status, statusFromInt(intFromStatus(status)))
        }
    }

    @Test
    fun `越界与负数回落 UNKNOWN`() {
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(3))
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(99))
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(-1))
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(Int.MIN_VALUE))
        assertEquals(NovelStatus.UNKNOWN, statusFromInt(Int.MAX_VALUE))
    }
}
