package com.deepseek.novelvault.ui.manage

import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.SourceWithCount
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.repo.BuiltInSourceNotDeletableException
import com.deepseek.novelvault.data.repo.DuplicateSourceNameException
import com.deepseek.novelvault.data.repo.DuplicateTagNameException
import com.deepseek.novelvault.data.repo.SourceInUseException
import com.deepseek.novelvault.data.repo.TagValidationException
import org.junit.Assert.assertEquals
import org.junit.Test

/** 管理页纯逻辑：错误提示分类 + DAO 行映射（重名等冲突给可读提示，不崩溃）。 */
class ManageModelsTest {

    @Test
    fun 冲突异常映射为可读提示类型() {
        assertEquals(
            ManageErrorKind.DUPLICATE_SOURCE,
            manageErrorKind(DuplicateSourceNameException("起点")),
        )
        assertEquals(
            ManageErrorKind.DUPLICATE_TAG,
            manageErrorKind(DuplicateTagNameException("仙侠")),
        )
        assertEquals(
            ManageErrorKind.BUILT_IN_SOURCE,
            manageErrorKind(BuiltInSourceNotDeletableException(1L)),
        )
        assertEquals(
            ManageErrorKind.SOURCE_IN_USE,
            manageErrorKind(SourceInUseException(1L, 3)),
        )
        assertEquals(
            ManageErrorKind.TAG_INVALID,
            manageErrorKind(TagValidationException(emptyList())),
        )
        assertEquals(
            ManageErrorKind.EMPTY_NAME,
            manageErrorKind(IllegalArgumentException("来源名不能为空")),
        )
        assertEquals(
            ManageErrorKind.UNKNOWN_SITE_KEY,
            manageErrorKind(IllegalArgumentException("未知抓取器：x")),
        )
        assertEquals(
            ManageErrorKind.GENERIC,
            manageErrorKind(IllegalStateException("boom")),
        )
    }

    @Test
    fun 来源行映射保留数量与预置标记() {
        val row = SourceWithCount(
            source = SourceEntity(
                id = 7L,
                name = "自定义",
                siteKey = null,
                sortOrder = 70,
                builtIn = false,
            ),
            bookCount = 12,
        ).toManageRow()

        assertEquals(7L, row.id)
        assertEquals("自定义", row.name)
        assertEquals(12, row.bookCount)
        assertEquals(70, row.sortOrder)
        assertEquals(false, row.builtIn)
    }

    @Test
    fun 来源固定顺序_预置在前_自定义按创建序() {
        val rows = listOf(
            SourceManageRow(id = 9, name = "后建自定义", siteKey = null, sortOrder = 110, bookCount = 0, builtIn = false),
            SourceManageRow(id = 2, name = "番茄", siteKey = "fanqie", sortOrder = 20, bookCount = 3, builtIn = true),
            SourceManageRow(id = 8, name = "先建自定义", siteKey = null, sortOrder = 200, bookCount = 0, builtIn = false),
            SourceManageRow(id = 1, name = "起点", siteKey = "qidian", sortOrder = 10, bookCount = 5, builtIn = true),
            SourceManageRow(id = 3, name = "刺猬猫", siteKey = "ciweimao", sortOrder = 30, bookCount = 0, builtIn = true),
        )

        val sorted = sortManageSourceRows(rows)

        // 预置在前按 sort_order；自定义在后按 id（创建序），不被 sort_order 打乱。
        assertEquals(
            listOf("起点", "番茄", "刺猬猫", "先建自定义", "后建自定义"),
            sorted.map { it.name },
        )
    }

    @Test
    fun 来源固定顺序_同_sort_order_的预置来源按_id() {
        val rows = listOf(
            SourceManageRow(id = 12, name = "乙", siteKey = null, sortOrder = 10, bookCount = 0, builtIn = true),
            SourceManageRow(id = 11, name = "甲", siteKey = null, sortOrder = 10, bookCount = 0, builtIn = true),
        )
        assertEquals(listOf("甲", "乙"), sortManageSourceRows(rows).map { it.name })
    }

    @Test
    fun 标签行映射保留使用次数() {
        val row = TagWithCount(
            tag = TagEntity(id = 3L, name = "仙侠", createdAt = 1L),
            useCount = 9,
        ).toManageRow()

        assertEquals(3L, row.id)
        assertEquals("仙侠", row.name)
        assertEquals(9, row.useCount)
    }
}
