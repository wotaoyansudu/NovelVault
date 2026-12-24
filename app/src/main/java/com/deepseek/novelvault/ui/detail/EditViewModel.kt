package com.deepseek.novelvault.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus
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

/** 唯一冲突提示（FR-ADD-07 / FR-EDIT-02：提示「可能已存在」不崩溃）。 */
data class DuplicateNotice(val existingId: Long?)

/** 编辑/新建表单整屏状态。 */
data class EditUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val form: NovelFormState = NovelFormState(),
    val sources: List<SourceEntity> = emptyList(),
    val allTags: List<String> = emptyList(),
    val tagMessage: String? = null,
    val validation: NovelFormValidation = NovelFormValidation(),
    val baseline: NovelDraft? = null,
    val saving: Boolean = false,
    val duplicate: DuplicateNotice? = null,
    val saveError: String? = null,
) {
    val isCreateMode: Boolean get() = form.isCreateMode

    val hasChanges: Boolean get() = baseline != null && form.isDirty(baseline)

    val titleErrorVisible: Boolean
        get() = (form.titleTouched || form.submitAttempted) && validation.titleError != null


}

/** 保存成功事件：调用方决定回书架还是详情（M4 新建模式同样吃这里）。 */
sealed interface EditEvent {
    data class Saved(val id: Long, val created: Boolean) : EditEvent
}

@HiltViewModel
class EditViewModel @Inject constructor(
    private val novelRepository: NovelRepository,
    private val sourceRepository: SourceRepository,
    private val tagDao: TagDao,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditUiState())
    val uiState: StateFlow<EditUiState> = _uiState

    private val eventsChannel = Channel<EditEvent>(Channel.BUFFERED)
    val events: Flow<EditEvent> = eventsChannel.receiveAsFlow()

    private var initialized = false

    /**
     * 编辑模式：novelId != null，从 Room 读取；新建模式：novelId == null，用 [initial] 预填。
     * 新建且没有预填时选「其它」来源、状态未知、manualEntry=true（不猜连载/完结）。
     */
    fun initialize(novelId: Long?, initial: NovelDraft?) {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val sources = sourceRepository.all()
            val allTags = tagDao.allWithCountOnce().map { it.tag.name }
            if (novelId != null) {
                val entity = novelRepository.byId(novelId)
                if (entity == null) {
                    _uiState.value = EditUiState(
                        loading = false,
                        notFound = true,
                        sources = sources,
                        allTags = allTags,
                    )
                    return@launch
                }
                val tags = novelRepository.tagsOf(novelId)
                val form = NovelFormState.fromEntity(entity, tags)
                publishLoaded(form, sources, allTags)
            } else {
                val fallback = sources.firstOrNull { it.name.contains("其它") } ?: sources.firstOrNull()
                val seed = initial ?: NovelDraft(
                    title = "",
                    sourceId = fallback?.id ?: 0L,
                    status = NovelStatus.UNKNOWN,
                    manualEntry = true,
                )
                val withSource = if (seed.sourceId <= 0L) seed.copy(sourceId = fallback?.id ?: 0L) else seed
                publishLoaded(NovelFormState.fromDraft(withSource, novelId = null), sources, allTags)
            }
        }
    }

    private fun publishLoaded(form: NovelFormState, sources: List<SourceEntity>, allTags: List<String>) {
        _uiState.value = EditUiState(
            loading = false,
            form = form,
            sources = sources,
            allTags = allTags,
            validation = form.validate(sources, clock.nowMillis()),
            baseline = form.toDraft(),
        )
    }

    fun onTitleChange(value: String) = updateForm { it.onTitleChange(value) }

    fun onTitleBlur() = updateForm { it.onTitleBlur() }

    fun onAuthorChange(value: String) = updateForm { it.onAuthorChange(value) }

    fun onSourceChange(id: Long) = updateForm { it.onSourceChange(id) }

    fun onStatusChange(status: NovelStatus) = updateForm { it.onStatusChange(status) }

    fun onWordCountChange(value: String) = updateForm { it.onWordCountChange(value) }

    fun onRatingChange(value: Double?) = updateForm { it.setRating(value) }

    fun adjustRating(delta: Double) = updateForm { it.adjustRating(delta) }

    fun clearRating() = updateForm { it.clearRating() }

    fun onIntroChange(value: String) = updateForm { it.onIntroChange(value) }

    fun restoreOfficialIntro() = updateForm { it.restoreOfficialIntro() }

    fun onReviewChange(value: String) = updateForm { it.onReviewChange(value) }

    fun setFinishedAtFromPicker(pickerUtcMillis: Long) =
        updateForm { it.setFinishedAtFromPicker(pickerUtcMillis = pickerUtcMillis) }

    fun clearFinishedAt() = updateForm { it.clearFinishedAt() }

    fun toggleTag(name: String) {
        _uiState.update { state ->
            val (form, result) = state.form.addTag(name)
            val next = if (result == TagAddResult.Duplicate) state.form.removeTag(name) else form
            state.copy(
                form = next,
                allTags = if (result is TagAddResult.Added && result.tag !in state.allTags)
                    state.allTags + result.tag else state.allTags,
                tagMessage = when (result) {
                    TagAddResult.LimitReached -> "标签最多 20 个"
                    is TagAddResult.Invalid -> result.message
                    else -> null
                },
                validation = next.validate(state.sources, clock.nowMillis()),
            )
        }
    }

    fun dismissDuplicate() {
        _uiState.update { it.copy(duplicate = null) }
    }

    fun dismissSaveError() {
        _uiState.update { it.copy(saveError = null) }
    }

    /** 保存：新建走 create、编辑走 update；成功后发 [EditEvent.Saved]，由调用方决定去向。 */
    fun save() {
        val current = _uiState.value
        if (current.saving || current.loading || current.notFound) return
        val form = current.form.touchSubmit()
        val validation = form.validate(current.sources, clock.nowMillis())
        _uiState.update { it.copy(form = form, validation = validation) }
        if (!validation.canSave) return

        val draft = form.toDraft()
        _uiState.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            val outcome = runCatching {
                persistNovelForm(form, novelRepository)
            }.getOrElse { EditSaveOutcome.Failed(it.message) }

            when (outcome) {
                is EditSaveOutcome.Saved -> {
                    _uiState.update { it.copy(saving = false, baseline = draft) }
                    eventsChannel.send(EditEvent.Saved(outcome.id, outcome.created))
                }
                is EditSaveOutcome.Duplicate -> {
                    _uiState.update { it.copy(saving = false, duplicate = DuplicateNotice(outcome.existingId)) }
                }
                is EditSaveOutcome.Invalid -> {
                    _uiState.update {
                        it.copy(
                            saving = false,
                            saveError = outcome.issues.firstOrNull()?.message ?: "保存失败，请检查填写内容",
                        )
                    }
                }
                is EditSaveOutcome.Failed -> {
                    _uiState.update { it.copy(saving = false, saveError = outcome.message ?: "保存失败，请重试") }
                }
            }
        }
    }

    private fun updateForm(transform: (NovelFormState) -> NovelFormState) {
        _uiState.update { state ->
            val form = transform(state.form)
            state.copy(
                form = form,
                validation = form.validate(state.sources, clock.nowMillis()),
                tagMessage = state.tagMessage,
            )
        }
    }
}
