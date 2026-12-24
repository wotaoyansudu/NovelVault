package com.deepseek.novelvault.ui.manage

import androidx.annotation.StringRes
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.db.SourceWithCount
import com.deepseek.novelvault.data.db.TagWithCount

/** 来源管理行。bookCount 来自 LEFT JOIN novels，和书架筛选/来源页同源。 */
data class SourceManageRow(
    val id: Long,
    val name: String,
    val siteKey: String?,
    val sortOrder: Int,
    val bookCount: Int,
    val builtIn: Boolean,
)

/** 标签管理行。useCount 来自 LEFT JOIN novel_tags。 */
data class TagManageRow(
    val id: Long,
    val name: String,
    val useCount: Int,
)

/**
 * 来源管理列表的固定顺序（用户确认：不提供上下移动）。
 *
 * - 预置来源在前，按 sort_order 原值（10/20/30…900）升序，同值按 id；
 * - 自定义来源排在所有预置来源之后，按创建顺序——sources 表没有 created_at，
 *   自增 id 就是创建序；sort_order 只用于预置来源的展示，不参与自定义来源排序。
 */
fun sortManageSourceRows(rows: List<SourceManageRow>): List<SourceManageRow> =
    rows.sortedWith(
        compareBy<SourceManageRow> { if (it.builtIn) 0 else 1 }
            .thenBy { if (it.builtIn) it.sortOrder else 0 }
            .thenBy { it.id },
    )

fun SourceWithCount.toManageRow(): SourceManageRow = SourceManageRow(
    id = source.id,
    name = source.name,
    siteKey = source.siteKey,
    sortOrder = source.sortOrder,
    bookCount = bookCount,
    builtIn = source.builtIn,
)

fun TagWithCount.toManageRow(): TagManageRow = TagManageRow(
    id = tag.id,
    name = tag.name,
    useCount = useCount,
)

/** 数据层异常 → 可读提示类型；UI 负责翻译成中文资源。 */
enum class ManageErrorKind {
    DUPLICATE_SOURCE,
    DUPLICATE_TAG,
    BUILT_IN_SOURCE,
    SOURCE_NOT_FOUND,
    SOURCE_IN_USE,
    TAG_INVALID,
    EMPTY_NAME,
    UNKNOWN_SITE_KEY,
    GENERIC,
}

fun manageErrorKind(error: Throwable): ManageErrorKind = when (error) {
    is com.deepseek.novelvault.data.repo.DuplicateSourceNameException -> ManageErrorKind.DUPLICATE_SOURCE
    is com.deepseek.novelvault.data.repo.DuplicateTagNameException -> ManageErrorKind.DUPLICATE_TAG
    is com.deepseek.novelvault.data.repo.BuiltInSourceNotDeletableException -> ManageErrorKind.BUILT_IN_SOURCE
    is com.deepseek.novelvault.data.repo.SourceNotFoundException -> ManageErrorKind.SOURCE_NOT_FOUND
    is com.deepseek.novelvault.data.repo.SourceInUseException -> ManageErrorKind.SOURCE_IN_USE
    is com.deepseek.novelvault.data.repo.TagValidationException -> ManageErrorKind.TAG_INVALID
    is IllegalArgumentException -> when {
        error.message?.contains("不能为空") == true -> ManageErrorKind.EMPTY_NAME
        error.message?.contains("未知抓取器") == true -> ManageErrorKind.UNKNOWN_SITE_KEY
        else -> ManageErrorKind.GENERIC
    }
    else -> ManageErrorKind.GENERIC
}

@StringRes
fun ManageErrorKind.messageRes(): Int = when (this) {
    ManageErrorKind.DUPLICATE_SOURCE -> R.string.manage_error_duplicate_source
    ManageErrorKind.DUPLICATE_TAG -> R.string.manage_error_duplicate_tag
    ManageErrorKind.BUILT_IN_SOURCE -> R.string.manage_error_builtin_source
    ManageErrorKind.SOURCE_NOT_FOUND -> R.string.manage_error_source_not_found
    ManageErrorKind.SOURCE_IN_USE -> R.string.manage_error_source_in_use
    ManageErrorKind.TAG_INVALID -> R.string.manage_error_tag_invalid
    ManageErrorKind.EMPTY_NAME -> R.string.manage_error_empty_name
    ManageErrorKind.UNKNOWN_SITE_KEY -> R.string.manage_error_unknown_site_key
    ManageErrorKind.GENERIC -> R.string.manage_error_generic
}
