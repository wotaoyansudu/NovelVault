package com.deepseek.novelvault.data.model

import com.deepseek.novelvault.core.text.FieldIssue

/** 仓库层写操作的三种结果：已保存、重复书、校验未通过（docs/01 R-07/R-10）。 */
sealed class NovelSaveResult {
    data class Saved(val id: Long) : NovelSaveResult()

    data class Duplicate(val existingId: Long?) : NovelSaveResult()

    data class Invalid(val issues: List<FieldIssue>) : NovelSaveResult()
}
