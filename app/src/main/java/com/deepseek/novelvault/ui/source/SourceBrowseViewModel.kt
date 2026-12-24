package com.deepseek.novelvault.ui.source

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.repo.SourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** 来源列表：所有来源（含 0 本）按 sort_order 排序，带本数与最近封面。 */
@HiltViewModel
class SourceBrowseViewModel @Inject constructor(
    sourceRepository: SourceRepository,
    novelDao: NovelDao,
) : ViewModel() {

    val rows: StateFlow<List<SourceRow>> =
        combine(sourceRepository.observeAll(), novelDao.all()) { sources, novels ->
            sourceRows(sources, novels)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}