package com.deepseek.novelvault.ui.source

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelRepository
import com.deepseek.novelvault.data.repo.NovelSortKey
import com.deepseek.novelvault.data.repo.SourceRepository
import com.deepseek.novelvault.ui.shelf.ShelfRow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * 某来源的书籍视图：来源固定，可叠加状态/标签/排序。
 *
 * 进/出都由 [SourceBooksState] 的 open/close 驱动；每次 open 重建过滤条件，
 * 保证「返回来源列表后再进入不会残留上次筛选」（单测锁定该契约）。
 */
@HiltViewModel
class SourceBooksViewModel @Inject constructor(
    private val novelRepository: NovelRepository,
    private val sourceRepository: SourceRepository,
    tagDao: TagDao,
) : ViewModel() {

    private val state = MutableStateFlow(SourceBooksState())
    val filterState: StateFlow<SourceBooksState> = state

    val tags: StateFlow<List<TagWithCount>> =
        tagDao.allWithCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val source: StateFlow<SourceEntity?> = state
        .map { it.filter?.sourceId }
        .map { id -> id?.let { sourceRepository.byId(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    val sourceEntity: StateFlow<SourceEntity?> = source

    @OptIn(ExperimentalCoroutinesApi::class)
    val books: StateFlow<List<ShelfRow>> = combine(state, source) { current, sourceEntity -> current to sourceEntity }
        .flatMapLatest { (current, sourceEntity) ->
            val filter = current.filter
            if (filter == null) {
                flowOf(emptyList())
            } else {
                novelRepository.observeFiltered(filter.toNovelFilter(), filter.sort)
                    .map { novels -> novels.map { it.toShelfRow(sourceEntity?.name.orEmpty()) } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val count: StateFlow<Int?> = state
        .map { it.filter }
        .flatMapLatest { filter -> flowOf(filter?.let { novelRepository.count(it.toNovelFilter()) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun open(sourceId: Long) {
        state.update { it.open(sourceId) }
    }

    /** 详情页返回时不要重建筛选；只有来源变化/首次进入才重置。 */
    fun ensureOpen(sourceId: Long) {
        state.update { it.ensureOpen(sourceId) }
    }

    fun close() {
        state.value = state.value.close()
    }

    fun setStatus(status: NovelStatus?) {
        state.update { it.setStatus(status) }
    }

    fun toggleTag(tagId: Long) {
        state.update { it.toggleTag(tagId) }
    }

    fun clearTags() {
        state.update { it.clearTags() }
    }

    fun setSort(sort: NovelSortKey) {
        state.update { it.setSort(sort) }
    }

    private fun NovelEntity.toShelfRow(sourceName: String): ShelfRow = ShelfRow(
        id = id,
        title = title,
        author = author,
        sourceName = sourceName,
        status = NovelStatus.fromDb(status),
        rating = rating,
        wordCount = wordCount,
        coverFile = coverFile,
        coverUrl = coverUrl,
        intro = introOfficial,
        review = review,
        createdAt = createdAt,
        finishedAt = finishedAt,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}