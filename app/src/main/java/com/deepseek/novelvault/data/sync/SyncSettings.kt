package com.deepseek.novelvault.data.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 同步目标配置（用户决策 2026-11-25：仓库 example-user/novelvault-data、固定路径覆盖）。
 *
 * 默认值就是已建好的私密仓库与固定路径，设置页打开时天然填好，用户一般不用改。
 */
data class SyncConfig(
    val owner: String = DEFAULT_OWNER,
    val repo: String = DEFAULT_REPO,
    val branch: String = DEFAULT_BRANCH,
    /** 固定覆盖路径，不允许以 "/" 开头（GitHub 的路径不加前导斜杠）。 */
    val path: String = DEFAULT_PATH,
) {
    val repoFullName: String get() = owner + "/" + repo

    val isConfigured: Boolean
        get() = GitHubRepoTarget.isValid(owner, repo) &&
            branch.isNotBlank() && path.isNotBlank()

    companion object {
        const val DEFAULT_OWNER: String = "example-user"
        const val DEFAULT_REPO: String = "novelvault-data"
        const val DEFAULT_BRANCH: String = "main"
        const val DEFAULT_PATH: String = "novelvault/bookshelf.json"

        val DEFAULT_REPO_FULL_NAME: String = DEFAULT_OWNER + "/" + DEFAULT_REPO
    }
}

/** 配置持久化接口（与 ui/settings 的 SettingsStore 同套路：接口 + 键值存储 + 编解码）。 */
interface SyncSettings {
    val config: StateFlow<SyncConfig>

    fun update(owner: String, repo: String, branch: String, path: String)

    /**
     * 只改 owner/repo（设置页「仓库」输入框）；校验失败不落库，返回具体 issue。
     * 分支与路径本轮仍固定，不在这里开放。
     */
    fun updateRepoTarget(rawRepoFullName: String): RepoValidation

    fun reset()
}

/** 编解码 + 归一化：空值回落到默认，路径去掉多余斜杠。 */
object SyncSettingsCodec {
    const val KEY_OWNER: String = "sync_owner"
    const val KEY_REPO: String = "sync_repo"
    const val KEY_BRANCH: String = "sync_branch"
    const val KEY_PATH: String = "sync_path"

    fun normalize(config: SyncConfig): SyncConfig = SyncConfig(
        owner = config.owner.trim().ifBlank { SyncConfig.DEFAULT_OWNER },
        repo = config.repo.trim().ifBlank { SyncConfig.DEFAULT_REPO },
        branch = config.branch.trim().ifBlank { SyncConfig.DEFAULT_BRANCH },
        path = config.path.trim().trim('/').ifBlank { SyncConfig.DEFAULT_PATH },
    )
}

/** SharedPreferences 实现：构造时读一次，之后靠内存 StateFlow 保持同步。 */
class PreferencesSyncSettings(
    private val storage: SyncKeyValueStore,
) : SyncSettings {

    private val state = MutableStateFlow(readFromStorage())

    override val config: StateFlow<SyncConfig> = state.asStateFlow()

    override fun update(owner: String, repo: String, branch: String, path: String) {
        val next = SyncSettingsCodec.normalize(SyncConfig(owner, repo, branch, path))
        storage.putString(SyncSettingsCodec.KEY_OWNER, next.owner)
        storage.putString(SyncSettingsCodec.KEY_REPO, next.repo)
        storage.putString(SyncSettingsCodec.KEY_BRANCH, next.branch)
        storage.putString(SyncSettingsCodec.KEY_PATH, next.path)
        state.value = next
    }

    override fun updateRepoTarget(rawRepoFullName: String): RepoValidation {
        val validation = GitHubRepoTarget.validate(rawRepoFullName)
        if (!validation.isValid) return validation
        val current = state.value
        val next = current.copy(owner = validation.owner, repo = validation.repo)
        storage.putString(SyncSettingsCodec.KEY_OWNER, next.owner)
        storage.putString(SyncSettingsCodec.KEY_REPO, next.repo)
        state.value = next
        return validation
    }

    override fun reset() {
        update(
            SyncConfig.DEFAULT_OWNER,
            SyncConfig.DEFAULT_REPO,
            SyncConfig.DEFAULT_BRANCH,
            SyncConfig.DEFAULT_PATH,
        )
    }

    private fun readFromStorage(): SyncConfig = SyncSettingsCodec.normalize(
        SyncConfig(
            owner = storage.getString(SyncSettingsCodec.KEY_OWNER) ?: SyncConfig.DEFAULT_OWNER,
            repo = storage.getString(SyncSettingsCodec.KEY_REPO) ?: SyncConfig.DEFAULT_REPO,
            branch = storage.getString(SyncSettingsCodec.KEY_BRANCH) ?: SyncConfig.DEFAULT_BRANCH,
            path = storage.getString(SyncSettingsCodec.KEY_PATH) ?: SyncConfig.DEFAULT_PATH,
        ),
    )
}
