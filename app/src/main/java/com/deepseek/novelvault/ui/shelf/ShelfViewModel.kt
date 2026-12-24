package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.data.db.Reading
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.backup.BackupManager
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.data.repo.NovelRepository
import com.deepseek.novelvault.data.repo.NovelSortKey
import com.deepseek.novelvault.data.repo.SourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 书架的导出结果（导出 JSON 走 SAF，文件写入在 Screen 层）。 */
data class ShelfExport(val text: String, val novelCount: Int)

/**
 * 书架 ViewModel（docs/02 §6：每屏一个 StateFlow<XxxUiState>）。
 *
 * M2.5 纸书房：
 * - 删除「最近在读」数据流（数据层 Top5 保留但书架不再展示）；
 * - 搜索命中时对完整结果集做一次标签聚合（L3/F4：标签命中要有可见摘要，且不再限前 200 行、不逐行查询）；
 * - 批量删除按 200 分批在 IO 上执行（L2/L4）。
 */
@HiltViewModel
class ShelfViewModel @Inject constructor(
    private val novelRepository: NovelRepository,
    sourceRepository: SourceRepository,
    tagDao: TagDao,
    private val backupManager: BackupManager,
    private val clock: Clock,
    @ApplicationContext context: Context,
) : ViewModel() {

    private val sortStore: ShelfSortStore = ShelfSortStores.create(context)
    private val firstLaunchStore: ShelfFirstLaunchStore = ShelfFirstLaunchStores.create(context)

    /** 是否曾经有过数据：启动时从磁盘读一次，之后只在首次见到非空书库时置真。 */
    private val hasEverHadData = MutableStateFlow(firstLaunchStore.hasEverHadData())

    internal val preferences = context.getSharedPreferences("paper2", Context.MODE_PRIVATE)
    internal suspend fun annualTagCounts(ids: List<Long>): Map<String, Int> =
        novelRepository.tagsForNovels(ids).values.flatten().groupingBy { it }.eachCount()

    val library = novelRepository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val query = MutableStateFlow(ShelfQuery(
        filter = NovelFilter(sourceIds = preferences.getStringSet("sources", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()),
        sort = if (context.getSharedPreferences(ShelfSortStores.FILE_NAME, Context.MODE_PRIVATE).contains("shelf_sort")) sortStore.read() else NovelSortKey.RECENT_DESC,
    ))

    fun chooseSource(id: Long?) {
        query.update { it.copy(filter = it.filter.copy(sourceIds = setOfNotNull(id))) }
        clearSelection()
    }

    fun setReadingFilter(value: Int?) {
        query.update { it.copy(filter = it.filter.copy(readingState = value)) }
        clearSelection()
    }

    fun editSelected(change: (Reading) -> Reading) {
        val ids = selection.value
        viewModelScope.launch {
            runCatching { novelRepository.changeReading(ids, change) }
                .onSuccess { clearSelection() }
                .onFailure { eventsChannel.send(ShelfEvent.ReadingFailed) }
        }
    }

    private val searchInput = MutableStateFlow("")
    private val selection = MutableStateFlow<Set<Long>>(emptySet())
    private val draft = MutableStateFlow<ShelfDraft?>(null)
    private val loaded = MutableStateFlow(false)

    private val eventsChannel = Channel<ShelfEvent>(Channel.BUFFERED)
    val events: Flow<ShelfEvent> = eventsChannel.receiveAsFlow()

    private val sourcesFlow = sourceRepository.observeAll()
    private val tagsFlow = tagDao.allWithCount()
    private val sourcesById = sourcesFlow.map { sources -> sources.associateBy { it.id } }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val novelRows: Flow<List<ShelfRow>> =
        combine(query, sourcesById) { queryState, byId -> queryState to byId }
            .flatMapLatest { (queryState, byId) ->
                novelRepository.observeFiltered(queryState.toFilter(), queryState.sort)
                    .map { novels ->
                        withContext(Dispatchers.IO) {
                            val tagsById = novelRepository.tagsForNovels(novels.map { it.id })
                            novels.sortedByDescending { it.reading.pinned }.map { entity ->
                                entity.toShelfRow(byId[entity.sourceId]?.name, tagsById[entity.id].orEmpty())
                            }
                        }
                    }
                    .onEach { rows ->
                        loaded.value = true
                        // 只要书库出现过数据，就把「曾经有过数据」永久置真：
                        // 之后把书全删光也只回到普通空态，不再弹首启引导（docs/03 §3）。
                        if (rows.isNotEmpty()) markHasEverHadData()
                    }
            }

    private data class DataState(
        val sources: List<SourceEntity>,
        val tags: List<TagWithCount>,
        val novels: List<ShelfRow>,
        val loaded: Boolean,
        val hasEverHadData: Boolean,
    )

    private val dataState: Flow<DataState> =
        combine(sourcesFlow, tagsFlow, novelRows, loaded, hasEverHadData) {
                sources, tags, novels, isLoaded, everHadData ->
            DataState(sources, tags, novels, isLoaded, everHadData)
        }

    val uiState: StateFlow<ShelfUiState> =
        combine(query, searchInput, selection, draft, dataState) {
                queryState, input, selected, draftState, data ->
            ShelfUiState(
                loading = !data.loaded,
                sources = data.sources,
                tags = data.tags,
                novels = data.novels,
                sort = queryState.sort,
                keyword = queryState.keyword,
                searchInput = input,
                filter = queryState.filter,
                selectedIds = selected,
                draft = draftState,
                hasEverHadData = data.hasEverHadData,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShelfUiState())

    /** 高级筛选抽屉「查看 N 本结果」的实时计数。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    val sheetCount: StateFlow<Int?> =
        combine(draft, query) { draftState, queryState ->
            draftState?.filter?.copy(keyword = queryState.keyword)
        }.mapLatest { filter ->
            if (filter == null) null else runCatching { novelRepository.count(filter) }.getOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    // ---- 搜索（回车触发，不逐字搜索） ----

    fun onSearchInputChange(text: String) {
        searchInput.value = text
        if (text.isEmpty() && query.value.keyword != null) {
            query.update { it.copy(keyword = null) }
            selection.value = emptySet()
        }
    }

    fun commitSearch() {
        val keyword = searchInput.value.trim().ifEmpty { null }
        query.update { it.copy(keyword = keyword) }
        selection.value = emptySet()
    }

    fun clearSearch() {
        searchInput.value = ""
        if (query.value.keyword != null) {
            query.update { it.copy(keyword = null) }
            selection.value = emptySet()
        }
    }

    /** 无结果态的「清除筛选」：关键词与全部条件一起清掉，回到全库。 */
    fun clearAllConditions() {
        searchInput.value = ""
        query.update { it.copy(keyword = null, filter = NovelFilter()) }
        selection.value = emptySet()
    }

    // ---- 排序（持久化） ----

    fun setSort(sort: NovelSortKey) {
        if (query.value.sort == sort) return
        sortStore.save(sort)
        query.update { it.copy(sort = sort) }
    }

    // ---- 快速筛选（立即生效） ----

    fun setStatus(status: NovelStatus?) {
        query.update { it.copy(filter = it.filter.copy(status = status)) }
        selection.value = emptySet()
    }

    fun toggleSource(sourceId: Long) {
        query.update { queryState ->
            val ids = queryState.filter.sourceIds.toMutableSet()
            if (!ids.add(sourceId)) ids.remove(sourceId)
            queryState.copy(filter = queryState.filter.copy(sourceIds = ids))
        }
        selection.value = emptySet()
    }

    fun clearSources() {
        if (query.value.filter.sourceIds.isEmpty()) return
        query.update { it.copy(filter = it.filter.copy(sourceIds = emptySet())) }
        selection.value = emptySet()
    }

    fun toggleTag(tagId: Long) {
        query.update { queryState ->
            val ids = queryState.filter.tagIds.toMutableSet()
            if (!ids.add(tagId)) ids.remove(tagId)
            queryState.copy(filter = queryState.filter.copy(tagIds = ids))
        }
        selection.value = emptySet()
    }

    fun clearTags() {
        if (query.value.filter.tagIds.isEmpty()) return
        query.update { it.copy(filter = it.filter.copy(tagIds = emptySet())) }
        selection.value = emptySet()
    }

    // ---- 高级筛选抽屉（溢出菜单入口） ----

    fun openFilterSheet() {
        draft.value = ShelfDraft(filter = query.value.filter, nowMillis = clock.nowMillis())
    }

    fun updateDraftFilter(filter: NovelFilter) {
        draft.value = draft.value?.copy(filter = filter)
    }

    /** 只重置高级条件；来源/状态/标签是筛选行 chip 的维度，不能被面板重置带走。 */
    fun resetDraftFilter() {
        val chips = query.value.filter
        draft.value = draft.value?.copy(
            filter = NovelFilter(
                sourceIds = chips.sourceIds,
                status = chips.status,
                tagIds = chips.tagIds,
            ),
        )
    }

    fun dismissFilterSheet() {
        draft.value = null
    }

    fun applyFilter() {
        val filter = draft.value?.filter ?: return
        query.update { it.copy(filter = filter) }
        draft.value = null
        selection.value = emptySet()
    }

    // ---- 多选与批量删除（m2-logic-regression L2/L4） ----

    fun startSelection(novelId: Long) {
        selection.value = setOf(novelId)
    }

    fun toggleSelection(novelId: Long) {
        selection.value = selection.value.toMutableSet().apply {
            if (!add(novelId)) remove(novelId)
        }
    }

    /** 全选 / 反选：可见项全选中时再点即取消全选（允许全选，不做数量上限拦截）。 */
    fun selectAll(visibleIds: Collection<Long>) {
        val visible = visibleIds.toSet()
        selection.value = if (visible.isNotEmpty() && selection.value.containsAll(visible)) {
            emptySet()
        } else {
            visible
        }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    /** 当前选中的删除计划：>200 时 UI 需再弹一次强确认并按 200 分批。 */
    fun deletePlan(): DeletePlan = planDelete(selection.value)

    /**
     * 批量删除：按 200 分批、在 IO 上执行。
     *
     * 仓库层在事务里删书与标签关联、事务提交后再删封面文件；分页与 IO 调度放在这里，
     * 保证更早的 byIds/deleteByIds 每批 IN ≤200，且封面 File.delete 不回到主线程。
     */
    fun deleteSelected() {
        val ids = selection.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val result = runCatching {
                deleteNovelsInBatches(ids) { batch -> novelRepository.delete(batch) }
            }
            selection.value = emptySet()
            result
                .onSuccess { count -> eventsChannel.send(ShelfEvent.Deleted(count)) }
                .onFailure { eventsChannel.send(ShelfEvent.DeleteFailed) }
        }
    }

    // ---- 导出（溢出菜单；内容只含书籍档案，不含封面图片） ----

    suspend fun exportJson(): ShelfExport = withContext(Dispatchers.IO) {
        val document = backupManager.exportDocument()
        ShelfExport(text = backupManager.exportJson(document), novelCount = document.novels.size)
    }

    /** 首次见到非空书库：写盘并更新内存标记（只写一次）。 */
    private fun markHasEverHadData() {
        if (hasEverHadData.value) return
        firstLaunchStore.markHasEverHadData()
        hasEverHadData.value = true
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}