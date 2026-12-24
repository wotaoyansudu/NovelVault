package com.deepseek.novelvault.ui.components

import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** L1 回归：UNKNOWN 必须是「未知」的独立三态，绝不能落到「完结」分支。 */
class StatusBadgeSpecTest {

    @Test
    fun `连载是实心文案与样式`() {
        val spec = statusBadgeSpec(NovelStatus.SERIALIZING)
        assertEquals(R.string.shelf_status_serializing, spec.labelRes)
        assertEquals(StatusBadgeStyle.SERIALIZING, spec.style)
    }

    @Test
    fun `完结是描边文案与样式`() {
        val spec = statusBadgeSpec(NovelStatus.COMPLETED)
        assertEquals(R.string.shelf_status_completed, spec.labelRes)
        assertEquals(StatusBadgeStyle.COMPLETED, spec.style)
    }

    @Test
    fun `未知绝不能被当成完结`() {
        val unknown = statusBadgeSpec(NovelStatus.UNKNOWN)
        assertEquals(R.string.shelf_status_unknown, unknown.labelRes)
        assertEquals(StatusBadgeStyle.UNKNOWN, unknown.style)
        assertNotEquals(StatusBadgeStyle.COMPLETED, unknown.style)
        assertNotEquals(R.string.shelf_status_completed, unknown.labelRes)
    }

    @Test
    fun `三态文案与样式两两不同`() {
        val specs = NovelStatus.entries.map { statusBadgeSpec(it) }
        assertEquals(3, specs.size)
        assertEquals(3, specs.map { it.labelRes }.toSet().size)
        assertEquals(3, specs.map { it.style }.toSet().size)
    }
}
