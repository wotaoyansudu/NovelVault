package com.deepseek.novelvault.ui.source

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.data.repo.NovelSortKey

/**
 * 「按来源浏览」的纯逻辑（FR-BROWSE-06）。
 *
 * 计数、排序、最近封面、「仅手动」标记、进入来源后的筛选状态机都放在这里，
 * Composable 只消费，JVM 单测直接断言（不依赖 Compose/Room）。
 */
data class SourceRow(
    val id: Long,
    val name: String,
    val siteKey: String?,
    val sortOrder: Int,
    val bookCount: Int,
    /** 纯分类来源（site_key 为空）只能手动录入，列表上要标注「仅手动」。 */
    val manualOnly: Boolean,
    /** 该来源最近一本有封面的书：优先本地文件，其次外链；没有则为 null（显示首字占位）。 */
    val coverFile: String?,
    val coverUrl: String?,
)

/**
 * 来源列表聚合：按 sort_order（再按 id）排序，每行带本数与最近封面。
 * 0 本的来源同样保留一行（空来源引导要能点进去）。
 */
fun sourceRows(sources: List<SourceEntity>, novels: List<NovelEntity>): List<SourceRow> {
    val bySource = novels.groupBy { it.sourceId }
    return sources
        .sortedWith(compareBy({ it.sortOrder }, { it.id }))
        .map { source ->
            val books = bySource[source.id].orEmpty()
            val latest = books.maxByOrNull { it.createdAt }
            val coverFile = latest?.coverFile?.takeIf { it.isNotBlank() }
            val coverUrl = if (coverFile == null) latest?.coverUrl?.takeIf { it.isNotBlank() } else null
            SourceRow(
                id = source.id,
                name = source.name,
                siteKey = source.siteKey,
                sortOrder = source.sortOrder,
                bookCount = books.size,
                manualOnly = source.siteKey == null,
                coverFile = coverFile,
                coverUrl = coverUrl,
            )
        }
}

/** 来源页当前显示列表还是某个来源的书。 */
data class SourceBrowseState(val selectedSourceId: Long? = null) {
    val showingBooks: Boolean get() = selectedSourceId != null

    fun select(sourceId: Long): SourceBrowseState = copy(selectedSourceId = sourceId)

    /** 返回来源列表：必须回到干净状态，不能把来源筛选残留到下一次进入。 */
    fun backToList(): SourceBrowseState = SourceBrowseState()
}

/**
 * 进入某个来源后的筛选状态（来源固定，可叠加状态/标签/排序）。
 *
 * 每次 [SourceBooksState.open] 都构造全新过滤条件——这就是「返回后筛选不残留」的契约：
 * 上一次的 status/tagIds/sort 不会带进下一次进入。
 */
data class SourceBooksFilter(
    val sourceId: Long,
    val status: NovelStatus? = null,
    val tagIds: Set<Long> = emptySet(),
    val sort: NovelSortKey = NovelSortKey.CREATED_DESC,
) {
    fun toNovelFilter(): NovelFilter = NovelFilter(
        sourceIds = setOf(sourceId),
        status = status,
        tagIds = tagIds,
    )
}

data class SourceBooksState(val filter: SourceBooksFilter? = null) {
    val showingBooks: Boolean get() = filter != null

    fun open(sourceId: Long): SourceBooksState = SourceBooksState(SourceBooksFilter(sourceId))

    /**
     * 仅在来源变化时重建筛选；从详情页返回时 sourceId 相同，保留状态/标签/排序。
     * 从列表重新进入（先 close）时 filter 为 null，会得到全新条件。
     */
    fun ensureOpen(sourceId: Long): SourceBooksState =
        if (filter?.sourceId == sourceId) this else open(sourceId)

    fun close(): SourceBooksState = SourceBooksState()

    fun setStatus(status: NovelStatus?): SourceBooksState =
        copy(filter = filter?.copy(status = status))

    fun toggleTag(tagId: Long): SourceBooksState {
        val current = filter ?: return this
        val next = current.tagIds.toMutableSet().apply { if (!add(tagId)) remove(tagId) }
        return copy(filter = current.copy(tagIds = next))
    }

    fun clearTags(): SourceBooksState = copy(filter = filter?.copy(tagIds = emptySet()))

    fun setSort(sort: NovelSortKey): SourceBooksState = copy(filter = filter?.copy(sort = sort))
}