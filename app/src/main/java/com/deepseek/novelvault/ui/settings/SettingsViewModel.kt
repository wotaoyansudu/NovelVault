package com.deepseek.novelvault.ui.settings

import kotlinx.coroutines.flow.map
import com.deepseek.novelvault.data.repo.TagRepository
import com.deepseek.novelvault.data.repo.SourceRepository
import androidx.lifecycle.ViewModel
import com.deepseek.novelvault.data.backup.BackupDocument
import com.deepseek.novelvault.data.backup.BackupManager
import com.deepseek.novelvault.data.backup.BackupPreview
import com.deepseek.novelvault.data.backup.ImportResult
import com.deepseek.novelvault.data.backup.ImportStrategy
import com.deepseek.novelvault.data.maint.DataInspector
import com.deepseek.novelvault.data.maint.DataMaintenance
import com.deepseek.novelvault.data.maint.IssueReport
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class ExportPayload(val text: String, val novelCount: Int)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    sources: SourceRepository,
    tags: TagRepository,
    private val settingsStore: SettingsStore,
    private val backupManager: BackupManager,
    private val dataInspector: DataInspector,
    private val dataMaintenance: DataMaintenance,
) : ViewModel() {

    val sourceCount = sources.observeAll().map { it.size }
    val tagCount = tags.observeAllWithCount().map { it.size }
    val settings: StateFlow<AppSettings> = settingsStore.settings

    fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)

    fun setFontScale(scale: FontScale) = settingsStore.setFontScale(scale)

    fun setDynamicColor(enabled: Boolean) = settingsStore.setDynamicColor(enabled)

    suspend fun exportJson(): ExportPayload = withContext(Dispatchers.IO) {
        val document = backupManager.exportDocument()
        ExportPayload(backupManager.exportJson(document), document.novels.size)
    }

    suspend fun exportCsv(): ExportPayload = withContext(Dispatchers.IO) {
        val document = backupManager.exportDocument()
        ExportPayload(backupManager.exportCsv(document), document.novels.size)
    }

    suspend fun parse(text: String): BackupDocument = withContext(Dispatchers.IO) {
        backupManager.parseJson(text)
    }

    suspend fun preview(document: BackupDocument): BackupPreview = withContext(Dispatchers.IO) {
        backupManager.preview(document)
    }

    suspend fun import(document: BackupDocument, strategy: ImportStrategy): ImportResult =
        withContext(Dispatchers.IO) {
            backupManager.import(document, strategy)
        }

    suspend fun checkData(): IssueReport = withContext(Dispatchers.IO) {
        dataInspector.check()
    }

    suspend fun cleanOrphanTagLinks(): Int = withContext(Dispatchers.IO) {
        dataMaintenance.cleanOrphanTagLinks()
    }

    suspend fun cleanOrphanCovers(report: IssueReport): Int = withContext(Dispatchers.IO) {
        dataMaintenance.cleanOrphanCovers(report)
    }
}
