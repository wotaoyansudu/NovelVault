package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.db.Reading
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.model.NovelSaveResult
import com.deepseek.novelvault.data.repo.NovelRepository
import com.deepseek.novelvault.data.repo.SourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 详情页状态（docs/02 §6：每屏一个 StateFlow<XxxUiState>）。 */
data class DetailUiState(
    val loading: Boolean = true,
    val model: DetailUiModel? = null,
    val notFound: Boolean = false,
    val deleteConfirm: DeleteConfirmState? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

/** 详情页一次性事件（Toast/导航）。 */
sealed interface DetailEvent {
    data object Deleted : DetailEvent

    data object Updated : DetailEvent

    data object Restored : DetailEvent

    data class Failed(val message: String?) : DetailEvent
}

@HiltViewModel
class DetailViewModel @Inject constructor(
    private val novelRepository: NovelRepository,
    private val sourceRepository: SourceRepository,
    private val clock: Clock,
    private val tagDao: com.deepseek.novelvault.data.db.TagDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState

    private val eventsChannel = Channel<DetailEvent>(Channel.BUFFERED)
    val events: Flow<DetailEvent> = eventsChannel.receiveAsFlow()

    private var initialized = false
    private var novelId: Long? = null

    /** 由 DetailScreen 在进入时调用；重复调用无副作用。 */
    fun initialize(id: Long) {
        if (initialized) return
        initialized = true
        novelId = id
        viewModelScope.launch {
            novelRepository.observeById(id).collect { entity ->
                if (entity == null) {
                    _uiState.update { it.copy(loading = false, notFound = true, model = null) }
                } else {
                    val source = sourceRepository.byId(entity.sourceId)
                    val tags = novelRepository.tagsOf(id)
                    val model = entity.toDetailUiModel(source?.name, tags)
                    _uiState.update { it.copy(loading = false, notFound = false, model = model) }
                }
            }
        }
    }

    fun requestDelete() {
        val model = _uiState.value.model ?: return
        _uiState.update { it.copy(deleteConfirm = DeleteConfirmState.forNovel(model)) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(deleteConfirm = null) }
    }

    fun confirmDelete() {
        val id = novelId ?: return
        val confirm = _uiState.value.deleteConfirm ?: return
        if (!confirm.matches(id)) {
            _uiState.update { it.copy(deleteConfirm = null) }
            return
        }
        _uiState.update { it.copy(busy = true, deleteConfirm = null) }
        viewModelScope.launch {
            val result = runCatching { novelRepository.delete(listOf(id)) }
            _uiState.update { it.copy(busy = false) }
            result
                .onSuccess { count ->
                    if (count > 0) eventsChannel.send(DetailEvent.Deleted)
                    else eventsChannel.send(DetailEvent.Failed("这本书已经不存在"))
                }
                .onFailure { eventsChannel.send(DetailEvent.Failed(it.message)) }
        }
    }

    fun changeReading(change: (Reading) -> Reading) {
        val id = novelId ?: return
        viewModelScope.launch {
            runCatching { novelRepository.changeReading(setOf(id), change) }
                .onFailure { eventsChannel.send(DetailEvent.Failed(it.message)) }
        }
    }

    suspend fun tagNames() = tagDao.allWithCountOnce().map { it.tag.name }

    fun saveStars(stars: Double?) = updateRecord { it.copy(rating = stars?.times(2.0)) }
    fun saveNote(tags: List<String>, review: String) =
        updateRecord { it.copy(tags = tags, review = review.trim().ifEmpty { null }) }

    private fun updateRecord(change: (com.deepseek.novelvault.data.model.NovelDraft) -> com.deepseek.novelvault.data.model.NovelDraft) {
        val id = novelId ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val entity = novelRepository.byId(id) ?: error("这本书已经不存在")
                val draft = NovelFormState.fromEntity(entity, novelRepository.tagsOf(id)).toDraft()
                when (val result = novelRepository.update(id, change(draft))) {
                    is NovelSaveResult.Saved -> eventsChannel.send(DetailEvent.Updated)
                    is NovelSaveResult.Invalid -> error(result.issues.firstOrNull()?.message ?: "保存失败")
                    is NovelSaveResult.Duplicate -> error("这本书与另一本重复，未保存")
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                _uiState.update { it.copy(error = failure.message ?: "保存失败") }
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    /**
     * 详情页「恢复官方」：只把 intro_custom 清空，intro_official 原样保留。
     * 失败不崩溃，用 [DetailEvent.Failed] 提示。
     */
    fun restoreOfficialIntro() {
        val id = novelId ?: return
        viewModelScope.launch {
            val entity = novelRepository.byId(id)
            if (entity == null) {
                eventsChannel.send(DetailEvent.Failed("这本书已经不存在"))
                return@launch
            }
            val tags = novelRepository.tagsOf(id)
            val draft = NovelFormState.fromEntity(entity, tags).toDraft().copy(introCustom = null)
            when (val result = runCatching { novelRepository.update(id, draft) }.getOrNull()) {
                is NovelSaveResult.Saved -> eventsChannel.send(DetailEvent.Restored)
                is NovelSaveResult.Duplicate -> eventsChannel.send(DetailEvent.Failed("这本书与另一本重复，未恢复官方简介"))
                is NovelSaveResult.Invalid -> eventsChannel.send(
                    DetailEvent.Failed(result.issues.firstOrNull()?.message ?: "恢复失败"),
                )
                null -> eventsChannel.send(DetailEvent.Failed("恢复失败，请重试"))
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun nowMillis(): Long = clock.nowMillis()
}
