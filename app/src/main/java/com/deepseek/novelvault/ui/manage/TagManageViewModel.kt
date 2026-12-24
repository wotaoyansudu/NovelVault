package com.deepseek.novelvault.ui.manage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.data.repo.TagRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TagManageState(
    val loading: Boolean = true,
    val bookCount: Int = 0,
    val rows: List<TagManageRow> = emptyList(),
)

@HiltViewModel
class TagManageViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    novelRepository: com.deepseek.novelvault.data.repo.NovelRepository,
) : ViewModel() {

    val state: StateFlow<TagManageState> = tagRepository.observeAllWithCount()
        .map { rows -> TagManageState(loading = false, bookCount = novelRepository.count(), rows = rows.map { it.toManageRow() }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TagManageState())

    private val eventsChannel = Channel<ManageEvent>(Channel.BUFFERED)
    val events: Flow<ManageEvent> = eventsChannel.receiveAsFlow()

    fun create(name: String) = action { tagRepository.create(name) }

    fun rename(id: Long, name: String) = action {
        tagRepository.rename(id, name)
    }

    fun merge(from: Long, into: Long) = action {
        tagRepository.merge(from, into)
    }

    fun delete(id: Long) = action {
        tagRepository.delete(id)
    }

    private fun action(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { eventsChannel.send(ManageEvent.Error(manageErrorKind(it))) }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
