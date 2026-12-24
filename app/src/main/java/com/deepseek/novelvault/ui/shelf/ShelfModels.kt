package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.db.Reading
import androidx.annotation.StringRes
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.data.repo.NovelSortKey
import java.util.Locale

/**
 * 书架一行的展示模型。
 *
 * 只保留列表需要的字段：封面文件/外链、书名、作者、来源名、状态、评分、字数，
 * 以及搜索命中摘要需要的简介/评价/标签（L3：标签命中必须能看出为什么被搜到）。
 */
data class ShelfRow(
    val id: Long,
    val title: String,
    val author: String?,
    val sourceName: String,
    val status: NovelStatus,
    val rating: Double?,
    val wordCount: Int?,
    val coverFile: String?,
    val coverUrl: String?,
    val intro: String?,
    val review: String?,
    val createdAt: Long,
    val finishedAt: Long?,
    /** 仅当有关键词且命中的标签才随行下发（L3：标签命中要有可见载体）。 */
    val tags: List<String> = emptyList(),
    val reading: Reading = Reading(),
    val lastReadAt: Long? = null,
)

/** 书架的查询状态：关键词（回车后才生效）、已应用的筛选、排序。 */
data class ShelfQuery(
    val keyword: String? = null,
    val filter: NovelFilter = NovelFilter(),
    val sort: NovelSortKey = NovelSortKey.CREATED_DESC,
) {
    /** 仓库层只认一个 NovelFilter：把关键词合并进去（docs/02 §2.6）。 */
    fun toFilter(): NovelFilter = filter.copy(keyword = keyword)
}

/**
 * 高级筛选抽屉的草稿。
 *
 * 抽屉里的任何改动只写草稿，点「查看 N 本结果」才落到 [ShelfQuery]；
 * nowMillis 在打开抽屉时快照，用于「今天」与读完年份列表，避免抽屉里时间漂移。
 */
data class ShelfDraft(
    val filter: NovelFilter,
    val nowMillis: Long,
)

/** 书架整屏状态（docs/02 §6：每屏一个 StateFlow<XxxUiState>）。 */
data class ShelfUiState(
    val loading: Boolean = true,
    val sources: List<SourceEntity> = emptyList(),
    val tags: List<TagWithCount> = emptyList(),
    val novels: List<ShelfRow> = emptyList(),
    val sort: NovelSortKey = NovelSortKey.CREATED_DESC,
    val keyword: String? = null,
    val searchInput: String = "",
    val filter: NovelFilter = NovelFilter(),
    val selectedIds: Set<Long> = emptySet(),
    val draft: ShelfDraft? = null,
    /** 持久化标记：这个库是否曾经保存过书（见 [ShelfFirstLaunchStore]）。 */
    val hasEverHadData: Boolean = false,
) {
    val selectionMode: Boolean get() = selectedIds.isNotEmpty()

    /** 是否有搜索词或任一筛选条件生效。 */
    val conditionsActive: Boolean get() = keyword != null || !filter.isEmpty

    /** 全库为空：没有任何条件且结果为空（docs/03 §3 空态）。 */
    val libraryEmpty: Boolean get() = !loading && !conditionsActive && novels.isEmpty()

    /** 有条件但无结果（docs/03 §3 搜索无结果）。 */
    val noResults: Boolean get() = !loading && conditionsActive && novels.isEmpty()

    /**
     * 首启引导（M7.2）：只在「从未有过数据 + 当前空库」同时成立时出现，
     * 与普通空态互斥（引导优先，避免同页重复表达）。
     */
    val showFirstLaunchGuide: Boolean
        get() = shouldShowFirstLaunchGuide(
            hasEverHadData = hasEverHadData,
            libraryEmpty = libraryEmpty,
            loading = loading,
        )
}

/**
 * 首启引导双条件（docs/03 §3，纯函数、JVM 可测）：
 * ① 从未保存过任何书（[hasEverHadData] 为假）；② 当前书库为空且已完成加载。
 *
 * 任一不满足都不显示；一旦有过数据，标记永久为真，把书全删也只回到普通空态。
 */
fun shouldShowFirstLaunchGuide(
    hasEverHadData: Boolean,
    libraryEmpty: Boolean,
    loading: Boolean,
): Boolean = !loading && !hasEverHadData && libraryEmpty

/** 一次性事件（docs/02 §6：Toast/导航走 Channel，不进 UiState）。 */
sealed interface ShelfEvent {
    data class Deleted(val count: Int) : ShelfEvent
    data object ReadingFailed : ShelfEvent
    data object DeleteFailed : ShelfEvent
}

/** 搜索命中摘要来自哪个字段。 */
enum class SearchHitField { INTRO, REVIEW, TAG }

data class SearchSnippet(val field: SearchHitField, val text: String)

/**
 * 搜索命中摘要：简介 / 评价里第一次命中处的上下文。
 *
 * 书名与作者本身就展示在行内，直接高亮即可；简介/评价给上下文摘要；
 * 标签命中单独给一条「标签：xxx」摘要（L3：让用户看出命中原因）。
 */
fun searchSnippet(row: ShelfRow, keyword: String?): SearchSnippet? {
    val needle = keyword?.trim().orEmpty()
    if (needle.isEmpty()) return null
    row.intro?.let { intro ->
        if (intro.contains(needle, ignoreCase = true)) {
            return SearchSnippet(SearchHitField.INTRO, snippetAround(intro, needle))
        }
    }
    row.review?.let { review ->
        if (review.contains(needle, ignoreCase = true)) {
            return SearchSnippet(SearchHitField.REVIEW, snippetAround(review, needle))
        }
    }
    row.tags.firstOrNull { it.contains(needle, ignoreCase = true) }?.let { tag ->
        return SearchSnippet(SearchHitField.TAG, tag)
    }
    return null
}

/**
 * 取命中位置前后各 [radius] 个字符，压缩换行/连续空白，被截断的一侧补省略号。
 * 纯函数，方便直接对照「搜索宗门命中简介与评价」的验收。
 */
fun snippetAround(text: String, keyword: String, radius: Int = 16): String {
    val flat = text.replace(WHITESPACE, " ").trim()
    val index = flat.indexOf(keyword, ignoreCase = true)
    if (index < 0) {
        return if (flat.length > radius * 2) flat.take(radius * 2) + "…" else flat
    }
    val start = (index - radius).coerceAtLeast(0)
    val end = (index + keyword.length + radius).coerceAtMost(flat.length)
    return buildString {
        if (start > 0) append('…')
        append(flat.substring(start, end))
        if (end < flat.length) append('…')
    }
}

private val WHITESPACE = Regex("\\s+")

/** 高级条件计数（只算溢出菜单里的条件；来源/状态/标签已各自有 chip，不重复计入）。 */
fun advancedOnlyConditionCount(filter: NovelFilter): Int {
    var count = 0
    if (filter.ratingMin != null) count++
    if (filter.wordMin != null || filter.wordMax != null) count++
    if (filter.createdFrom != null || filter.createdTo != null) count++
    if (filter.finishedYear != null) count++
    if (filter.manualOnly) count++
    return count
}

/** 「筛选 N」角标：按条件组计数（来源、状态有自己的 chip，不重复计入）。 */
fun advancedConditionCount(filter: NovelFilter): Int {
    var count = 0
    if (filter.ratingMin != null) count++
    if (filter.wordMin != null || filter.wordMax != null) count++
    if (filter.createdFrom != null || filter.createdTo != null) count++
    if (filter.finishedYear != null) count++
    if (filter.tagIds.isNotEmpty()) count++
    if (filter.manualOnly) count++
    return count
}

/** 评分展示：未评分用文案，其余保留一位小数（docs/04 §4.3）。 */
fun ratingText(rating: Double?): String =
    if (rating == null) "" else String.format(Locale.ROOT, "%.1f", rating)

/** 排序菜单文案（docs/01 FR-BROWSE-05）。 */
@StringRes
fun sortLabelRes(sort: NovelSortKey): Int = when (sort) {
    NovelSortKey.RECENT_DESC -> R.string.recent_sort
    NovelSortKey.CREATED_DESC -> R.string.shelf_sort_created
    NovelSortKey.RATING_DESC -> R.string.shelf_sort_rating
    NovelSortKey.WORD_DESC -> R.string.shelf_sort_word
    NovelSortKey.TITLE_ASC -> R.string.shelf_sort_title
    NovelSortKey.FINISHED_DESC -> R.string.shelf_sort_finished
}

/** 读完年份下拉的候选：今年往下 10 年（docs/03 §4 示例 2026/2025/2024/…）。 */
fun finishedYearOptions(nowMillis: Long, span: Int = 10): List<Int> {
    val year = java.time.Instant.ofEpochMilli(nowMillis)
        .atZone(java.time.ZoneId.systemDefault())
        .year
    return (year downTo year - (span - 1)).toList()
}

/** novels 行 → 书架的展示行；来源名由调用方用 sources 映射补齐。 */
internal fun NovelEntity.toShelfRow(
    sourceName: String?,
    tags: List<String> = emptyList(),
): ShelfRow = ShelfRow(
    id = id,
    title = title,
    author = author,
    sourceName = sourceName ?: "—",
    status = NovelStatus.fromDb(status),
    rating = rating,
    wordCount = wordCount,
    coverFile = coverFile,
    coverUrl = coverUrl,
    intro = introCustom?.takeIf { it.isNotBlank() } ?: introOfficial?.takeIf { it.isNotBlank() },
    review = review?.takeIf { it.isNotBlank() },
    createdAt = createdAt,
    finishedAt = finishedAt,
        reading = reading,
    lastReadAt = lastReadAt,
    tags = tags,
)