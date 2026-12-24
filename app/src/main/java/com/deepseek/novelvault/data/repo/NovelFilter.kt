package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.model.NovelStatus

/** 排序键（docs/04 §5.1）：SQL 片段走白名单，绝不接受原始字符串。 */
enum class NovelSortKey(val sql: String) {
    RECENT_DESC("last_read_at DESC, created_at DESC"),
    CREATED_DESC("created_at DESC"),
    RATING_DESC("rating IS NULL, rating DESC"),
    WORD_DESC("word_count IS NULL, word_count DESC"),
    TITLE_ASC("title COLLATE NOCASE ASC"),
    FINISHED_DESC("finished_at IS NULL, finished_at DESC"),
}

/** 高级筛选条件（docs/03 §4 / docs/02 §2.6）。空集合与 null 都表示「不限」。 */
data class NovelFilter(
    val readingState: Int? = null,
    val keyword: String? = null,
    val sourceIds: Set<Long> = emptySet(),
    val status: NovelStatus? = null,
    val ratingMin: Double? = null,
    val wordMin: Int? = null,
    val wordMax: Int? = null,
    val createdFrom: Long? = null,
    val createdTo: Long? = null,
    val finishedYear: Int? = null,
    val manualOnly: Boolean = false,
    val tagIds: Set<Long> = emptySet(),
) {
    val isEmpty: Boolean
        get() = readingState == null && keyword.isNullOrBlank() &&
            sourceIds.isEmpty() &&
            status == null &&
            ratingMin == null &&
            wordMin == null &&
            wordMax == null &&
            createdFrom == null &&
            createdTo == null &&
            finishedYear == null &&
            !manualOnly &&
            tagIds.isEmpty()
}
