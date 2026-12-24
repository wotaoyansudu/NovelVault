package com.deepseek.novelvault.ui.add

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.repo.SourceRepository
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.site.BookLinks
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 添加页 ViewModel（M4）：来源/关键词/链接 + 搜索与解析编排。
 *
 * 网络与映射逻辑都在 [AddBookController]（纯函数、有单测），这里只做状态与协程生命周期，
 * 与 ShelfViewModel/EditViewModel 的分工一致。
 */
@HiltViewModel
class AddBookViewModel @Inject constructor(
    private val controller: AddBookController,
    private val sourceRepository: SourceRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AddBookUiState())
    val state: StateFlow<AddBookUiState> = _state

    /** 预填完成 → 打开新建表单（携带 NovelDraft，不经过 nav 参数）。 */
    private val _openForm = Channel<NovelDraft>(Channel.BUFFERED)
    val openForm: Flow<NovelDraft> = _openForm.receiveAsFlow()

    private var searchJob: Job? = null
    private var prefillJob: Job? = null

    /** 详情/解析失败时保留降级草稿，「手动填写」优先用它（比空表单多带字段）。 */
    private var fallbackDraft: NovelDraft? = null

    init {
        loadSources()
    }

    private fun loadSources() {
        viewModelScope.launch {
            val sources = sourceRepository.all().map { AddSourceOption.of(it.id, it.name, it.siteKey) }
            _state.update { current ->
                current.copy(
                    sources = sources,
                    loadingSources = false,
                )
            }
        }
    }

    fun selectSource(sourceId: Long?) {
        searchJob?.cancel()
        prefillJob?.cancel()
        fallbackDraft = null
        _state.update {
            it.copy(
                selectedSourceId = sourceId,
                candidates = emptyList(),
                failure = null,
                searching = false,
                keywordBlank = false,
            )
        }
    }

    fun updateKeyword(text: String) {
        searchJob?.cancel()
        prefillJob?.cancel()
        fallbackDraft = null
        _state.update {
            it.copy(keyword = text, searching = false, keywordBlank = false, failure = null, candidates = emptyList())
        }
    }

    fun updateLink(text: String) {
        _state.update { it.copy(link = text, failure = null) }
    }

    fun search() {
        val current = _state.value
        if (current.mode != AddBookMode.SEARCH) return
        if (current.keyword.isBlank()) {
            _state.update { it.copy(keywordBlank = true) }
            return
        }
        searchJob?.cancel()
        prefillJob?.cancel()
        fallbackDraft = null
        val input = current.keyword.trim()
        val fanqieId = current.selectedSource?.siteKey == "fanqie" && input.matches(Regex("[0-9]{6,}"))
        if (input.contains("://") || fanqieId) {
            val book = BookLinks.parse(if (fanqieId) "https://fanqienovel.com/page/$input" else input)
            if (book == null || (current.selectedSourceId != null && current.selectedSource?.siteKey != book.siteKey) ||
                sourceIdForSite(book.siteKey) == null
            ) {
                _state.update {
                    it.copy(
                        searching = false,
                        failure = AddFailure(
                            AddFailureKind.INVALID_LINK,
                            "请粘贴与所选来源匹配的作品详情链接，或切换到全部来源",
                            canRetry = false,
                            canFillManually = false,
                        ),
                    )
                }
            } else {
                selectCandidate(book)
            }
            return
        }
        _state.update {
            it.copy(searching = true, streaming = false, candidates = emptyList(), failure = null, keywordBlank = false)
        }
        searchJob = viewModelScope.launch {
            val start = SystemClock.elapsedRealtime()
            var first = true
            val outcome = controller.search(current.choice, current.keyword) { partial ->
                if (first) {
                    Log.d("NovelSearch", "firstMs=${SystemClock.elapsedRealtime() - start}")
                    first = false
                }
                _state.update { it.copy(candidates = partial, streaming = true) }
            }
            Log.d("NovelSearch", "searchMs=${SystemClock.elapsedRealtime() - start} hits=${outcome.candidates.size}")
            _state.update {
                it.copy(searching = false, streaming = false, candidates = outcome.candidates, failure = outcome.failure)
            }
        }
    }

    fun supplementFanqie() {
        val current = _state.value
        if (current.searching || "fanqie" !in AddBookModes.searchTargets(current.choice)) return
        _state.update { it.copy(searching = true, streaming = it.candidates.isNotEmpty(), failure = null) }
        searchJob = viewModelScope.launch {
            val extra = controller.supplementFanqie(current.keyword)
            val merged = CandidateMerger.merge(listOf(SiteSearchResult("fanqie", extra + current.candidates)), current.keyword)
            _state.update {
                it.copy(searching = false, streaming = false, candidates = merged,
                    failure = if (extra.isEmpty()) AddFailure(AddFailureKind.EMPTY,
                        "未能从番茄官网核实更多匹配作品", canRetry = false, canFillManually = true) else null)
            }
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        prefillJob?.cancel()
        _state.update { it.copy(searching = false, streaming = false) }
    }

    fun selectCandidate(candidate: BookCandidate) {
        searchJob?.cancel()
        val current = _state.value
        val sourceId = current.selectedSourceId ?: sourceIdForSite(candidate.siteKey) ?: return
        prefillJob?.cancel()
        _state.update { it.copy(searching = true, streaming = false, failure = null) }
        prefillJob = viewModelScope.launch {
            val start = SystemClock.elapsedRealtime()
            val outcome = controller.prefillFromCandidate(sourceId, candidate)
            Log.d("NovelSearch", "detailMs=${SystemClock.elapsedRealtime() - start} ok=${outcome.failure == null}")
            _state.update { it.copy(searching = false, streaming = false) }
            if (outcome.failure == null) {
                _openForm.send(outcome.draft)
            } else {
                fallbackDraft = outcome.draft
                _state.update { it.copy(failure = outcome.failure) }
            }
        }
    }

    fun parseLink() {
        val current = _state.value
        if (current.mode != AddBookMode.PASTE_LINK) return
        if (!current.linkLooksValid) {
            fallbackDraft = null
            _state.update {
                it.copy(searching = false, failure = AddFailures.invalidLink(current.sourceName))
            }
            return
        }
        val sourceId = current.selectedSourceId ?: return
        prefillJob?.cancel()
        _state.update { it.copy(searching = true, streaming = false, failure = null) }
        prefillJob = viewModelScope.launch {
            try {
                val draft = controller.prefillFromLink(sourceId, current.link)
                _state.update { it.copy(searching = false, streaming = false) }
                _openForm.send(draft)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: FetchError) {
                fallbackDraft = DraftPrefill.manual(sourceId, "")
                _state.update {
                    it.copy(
                        searching = false,
                        failure = AddFailures.fromError(
                            error = error,
                            mode = AddBookMode.PASTE_LINK,
                            sourceName = current.sourceName,
                            keyword = current.keyword,
                        ),
                    )
                }
            }
        }
    }

    /** 失败态的「重试」：按当前模式重跑搜索或解析。 */
    fun retry() {
        when (_state.value.mode) {
            AddBookMode.SEARCH -> search()
            AddBookMode.PASTE_LINK -> parseLink()
            AddBookMode.MANUAL_ONLY -> Unit
        }
    }

    /** 失败态的「换个关键词」：清掉失败并保留输入框内容，让用户改词。 */
    fun changeKeyword() {
        _state.update { it.copy(failure = null, candidates = emptyList(), keywordBlank = false) }
    }

    /** 「手动填写」：优先用降级草稿（候选/详情已取到的字段），否则用关键词预填书名。 */
    fun openManualForm() {
        cancelSearch()
        val current = _state.value
        val sourceId = current.selectedSourceId
            ?: current.sources.firstOrNull()?.id
            ?: return
        val draft = fallbackDraft ?: DraftPrefill.manual(sourceId, current.keyword)
        fallbackDraft = null
        viewModelScope.launch { _openForm.send(draft) }
    }

    private fun sourceIdForSite(siteKey: String?): Long? =
        _state.value.sources.firstOrNull { it.siteKey == siteKey }?.id
}
