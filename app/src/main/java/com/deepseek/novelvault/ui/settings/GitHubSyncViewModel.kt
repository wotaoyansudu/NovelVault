package com.deepseek.novelvault.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.backup.BackupDocument
import com.deepseek.novelvault.data.backup.BackupException
import com.deepseek.novelvault.data.backup.BackupManager
import com.deepseek.novelvault.data.backup.BackupPreview
import com.deepseek.novelvault.data.sync.GitHubSyncRepository
import com.deepseek.novelvault.data.sync.RepoIssue
import com.deepseek.novelvault.data.sync.RepoValidation
import com.deepseek.novelvault.data.sync.SyncConfig
import com.deepseek.novelvault.data.sync.SyncConnection
import com.deepseek.novelvault.data.sync.SyncError
import com.deepseek.novelvault.data.sync.SyncErrorKind
import com.deepseek.novelvault.data.sync.SyncResult
import com.deepseek.novelvault.data.sync.SyncState
import com.deepseek.novelvault.data.sync.SyncStateStore
import com.deepseek.novelvault.data.sync.TokenStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 上传成功后展示的当次结果（重启后以持久化的「上次同步」为准）。 */
data class GitHubUploadInfo(
    val sizeBytes: Int,
    val novelCount: Int,
    val commitSha: String?,
    val atMillis: Long,
)

/** 一次操作的结果，UI 按类型映射文案与颜色。 */
sealed interface GitHubSyncFeedback {
    data class Saved(val mask: String) : GitHubSyncFeedback
    data object Cleared : GitHubSyncFeedback
    data class Rejected(val issue: TokenIssue) : GitHubSyncFeedback

    /** 「仓库」输入保存成功（owner/repo 已落库）。 */
    data class RepoSaved(val repoFullName: String) : GitHubSyncFeedback
    data class RepoReset(val repoFullName: String) : GitHubSyncFeedback
    data class RepoRejected(val issue: RepoIssue) : GitHubSyncFeedback
    data class Connected(val connection: SyncConnection) : GitHubSyncFeedback
    data class Uploaded(val info: GitHubUploadInfo) : GitHubSyncFeedback
    data object NotUploaded : GitHubSyncFeedback
    data class Failed(val error: SyncError) : GitHubSyncFeedback
}

data class GitHubSyncUiState(
    val config: SyncConfig = SyncConfig(),
    val hasToken: Boolean = false,
    /** 只回显末 4 位；明文不进状态。 */
    val tokenMask: String? = null,
    val lastSync: SyncState? = null,
    val busy: GitHubSyncAction? = null,
    val feedback: GitHubSyncFeedback? = null,
    val lastUpload: GitHubUploadInfo? = null,
    /** 最近一次「测试连接/上传/恢复」成功时使用的仓库；用于「切换后尚未测试」中性提示。 */
    val testedRepoFullName: String? = null,
)

/** 「从仓库恢复」的结果：成功则直接带预览交给 SettingsScreen 复用导入对话框。 */
sealed interface RestoreOutcome {
    data class Ready(
        val document: BackupDocument,
        val preview: BackupPreview,
        val sourceLabel: String,
    ) : RestoreOutcome

    data class Message(val feedback: GitHubSyncFeedback) : RestoreOutcome
}

/**
 * 设置页「GitHub 备份」分组的 ViewModel（M6.6）。
 *
 * 只编排 data/sync 与 BackupManager，不直接碰网络/Keystore；失败一律走 SyncResult 信封，
 * 不给 UI 抛异常。三动作互斥（busy 非空时按钮禁用）。
 */
@HiltViewModel
class GitHubSyncViewModel @Inject constructor(
    private val repository: GitHubSyncRepository,
    private val tokenStore: TokenStore,
    private val stateStore: SyncStateStore,
    private val backupManager: BackupManager,
    private val clock: Clock,
) : ViewModel() {

    private val _state = MutableStateFlow(GitHubSyncUiState())

    val state: StateFlow<GitHubSyncUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** 重新读配置 / Token 掩码 / 上次同步（打开设置页或每次操作后调用）。 */
    fun refresh() {
        val token = tokenStore.readToken()
        _state.update {
            it.copy(
                config = repository.config,
                hasToken = token != null,
                tokenMask = maskTokenTail(token),
                lastSync = repository.lastSync(),
            )
        }
    }

    fun saveToken(raw: String): TokenIssue {
        val issue = validateTokenDraft(raw)
        if (issue != TokenIssue.NONE) {
            _state.update { it.copy(feedback = GitHubSyncFeedback.Rejected(issue)) }
            return issue
        }
        tokenStore.saveToken(raw.trim())
        refresh()
        val mask = maskTokenTail(tokenStore.readToken()).orEmpty()
        _state.update {
            it.copy(feedback = GitHubSyncFeedback.Saved(mask), lastUpload = null)
        }
        return TokenIssue.NONE
    }

    /**
     * 保存「仓库」输入。校验失败时只回传 issue、不落库，调用方据此把输入框回退到
     * 上次有效值并展示可读提示；成功则刷新状态行（顶部「已配置 · owner/repo」）。
     */
    fun saveRepo(rawRepoFullName: String): RepoValidation {
        if (_state.value.busy != null) {
            return RepoValidation(RepoIssue.INVALID)
        }
        val validation = repository.updateRepoTarget(rawRepoFullName)
        if (validation.isValid) {
            refresh()
            _state.update {
                it.copy(feedback = GitHubSyncFeedback.RepoSaved(repository.config.repoFullName))
            }
        } else {
            _state.update { it.copy(feedback = GitHubSyncFeedback.RepoRejected(validation.issue)) }
        }
        return validation
    }

    /** 恢复默认仓库并立即反映到状态行。 */
    fun resetRepo() {
        if (_state.value.busy != null) return
        repository.resetRepoTarget()
        refresh()
        _state.update {
            it.copy(feedback = GitHubSyncFeedback.RepoReset(repository.config.repoFullName))
        }
    }

    /** 清除密文 + Keystore 密钥 + 上次同步记录（docs/03 §11）。 */
    fun clearToken() {
        if (_state.value.busy != null) return
        tokenStore.clearToken()
        stateStore.clear()
        refresh()
        _state.update {
            it.copy(feedback = GitHubSyncFeedback.Cleared, lastUpload = null)
        }
    }

    fun dismissFeedback() {
        _state.update { it.copy(feedback = null) }
    }

    /** 供恢复流程把「尚未上传 / 解析失败」等结果回填到状态行。 */
    fun showFeedback(feedback: GitHubSyncFeedback) {
        _state.update { it.copy(feedback = feedback) }
    }

    fun testConnection() = runAction(GitHubSyncAction.TEST_CONNECTION) {
        when (val result = repository.testConnection()) {
            is SyncResult.Success -> _state.update {
                it.copy(
                    feedback = GitHubSyncFeedback.Connected(result.value),
                    testedRepoFullName = repository.config.repoFullName,
                )
            }
            is SyncResult.Failure -> _state.update {
                it.copy(feedback = GitHubSyncFeedback.Failed(result.error))
            }
        }
    }

    /** 导出当前书架 JSON（不含封面图片）→ 覆盖上传 → 记录当次结果。 */
    fun upload() = runAction(GitHubSyncAction.UPLOAD) {
        val document = withContext(Dispatchers.IO) { backupManager.exportDocument() }
        val json = withContext(Dispatchers.IO) { backupManager.exportJson(document) }
        when (val result = repository.upload(json)) {
            is SyncResult.Success -> {
                val info = GitHubUploadInfo(
                    sizeBytes = result.value.sizeBytes,
                    novelCount = document.novels.size,
                    commitSha = result.value.commitSha,
                    atMillis = result.value.syncedAtMillis,
                )
                _state.update {
                    it.copy(
                        feedback = GitHubSyncFeedback.Uploaded(info),
                        lastUpload = info,
                        lastSync = repository.lastSync(),
                        testedRepoFullName = repository.config.repoFullName,
                    )
                }
            }
            is SyncResult.Failure -> _state.update {
                it.copy(
                    feedback = GitHubSyncFeedback.Failed(result.error),
                    lastSync = repository.lastSync(),
                )
            }
        }
    }

    /**
     * 下载 → 解析 → 预览。404 由数据层翻译成 NOT_UPLOADED，这里显示为中性提示，
     * 不当作错误（docs/01 FR-DATA-08）。
     */
    suspend fun restore(): RestoreOutcome {
        if (_state.value.busy != null) {
            return RestoreOutcome.Message(
                GitHubSyncFeedback.Failed(
                    SyncError(SyncErrorKind.UNKNOWN, "有同步操作正在进行，请稍后重试"),
                ),
            )
        }
        _state.update { it.copy(busy = GitHubSyncAction.RESTORE, feedback = null) }
        return try {
            when (val result = repository.download()) {
                is SyncResult.Success -> {
                    _state.update { it.copy(testedRepoFullName = repository.config.repoFullName) }
                    parseAndPreview(result.value)
                }
                is SyncResult.Failure -> RestoreOutcome.Message(
                    if (isNotUploaded(result.error.kind)) {
                        GitHubSyncFeedback.NotUploaded
                    } else {
                        GitHubSyncFeedback.Failed(result.error)
                    },
                )
            }
        } finally {
            _state.update {
                it.copy(busy = null, lastSync = repository.lastSync())
            }
        }
    }

    private suspend fun parseAndPreview(text: String): RestoreOutcome {
        val document = try {
            withContext(Dispatchers.IO) { backupManager.parseJson(text) }
        } catch (error: BackupException) {
            return RestoreOutcome.Message(
                GitHubSyncFeedback.Failed(
                    SyncError(SyncErrorKind.PARSE, error.message ?: "备份内容无法解析"),
                ),
            )
        }
        val preview = withContext(Dispatchers.IO) { backupManager.preview(document) }
        val config = repository.config
        return RestoreOutcome.Ready(
            document = document,
            preview = preview,
            sourceLabel = "GitHub · " + config.repoFullName + ":" + config.path,
        )
    }

    private fun runAction(action: GitHubSyncAction, block: suspend () -> Unit) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = action, feedback = null) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    /** 保留给未来「上传条数」展示；当前上传成功后已由 [GitHubUploadInfo] 携带。 */
    fun nowMillis(): Long = clock.nowMillis()
}