package com.deepseek.novelvault.ui.manage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.data.repo.SourceRepository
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

data class SourceManageState(
    val loading: Boolean = true,
    val rows: List<SourceManageRow> = emptyList(),
)

@HiltViewModel
class SourceManageViewModel @Inject constructor(
    private val sourceRepository: SourceRepository,
) : ViewModel() {

    val state: StateFlow<SourceManageState> = sourceRepository.observeAllWithCount()
        .map { rows ->
            SourceManageState(loading = false, rows = rows.map { it.toManageRow() })
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SourceManageState())

    private val eventsChannel = Channel<ManageEvent>(Channel.BUFFERED)
    val events: Flow<ManageEvent> = eventsChannel.receiveAsFlow()

    fun move(id: Long, up: Boolean) = action { sourceRepository.move(id, up) }

    fun create(name: String, siteKey: String?) = action {
        sourceRepository.create(name = name, siteKey = siteKey)
    }

    fun rename(id: Long, name: String) = action {
        sourceRepository.rename(id, name)
    }

    fun delete(id: Long, migrateToSourceId: Long?) = action {
        sourceRepository.delete(id, migrateToSourceId)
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
