package com.deepseek.novelvault.data.sync

import com.deepseek.novelvault.core.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * 同步操作的结果信封：失败是日常状态，不用异常跨层。
 *
 * UI 只需 when(result) { is Success -> ...; is Failure -> 展示 error.message }。
 */
sealed interface SyncResult<out T> {
    data class Success<T>(val value: T) : SyncResult<T>
    data class Failure(val error: SyncError) : SyncResult<Nothing>
}

val SyncResult<*>.isSuccess: Boolean get() = this is SyncResult.Success

val SyncResult<*>.isFailure: Boolean get() = this is SyncResult.Failure

fun SyncResult<*>.errorOrNull(): SyncError? = (this as? SyncResult.Failure)?.error

fun <T> SyncResult<T>.valueOrNull(): T? = (this as? SyncResult.Success)?.value

/** 上传结果：commit sha（可在 GitHub 上核对）+ 写入后的文件 sha + 字节数 + 完成时间。 */
data class SyncUploadResult(
    val commitSha: String?,
    val fileSha: String?,
    val sizeBytes: Int,
    val syncedAtMillis: Long,
)

/** 「测试连接」结果：能读到仓库即为成功（私有仓库要求 Token 有效）。 */
data class SyncConnection(
    val repoFullName: String,
    val private: Boolean,
    val defaultBranch: String?,
)

/**
 * GitHub 备份同步仓库（用户决策 2026-11-25：仅手动上传、固定路径覆盖、支持下载恢复）。
 *
 * 职责边界：
 * - 上传内容由调用方给出（通常是 BackupManager.exportJson() 的字符串），本层不碰 Room；
 * - 覆盖上传：先 GET 拿 sha，再带 sha PUT；若期间远端被改动（409/422）就重新取 sha 重试一次；
 * - 下载：404 表示「尚未上传」，返回 [SyncErrorKind.NOT_UPLOADED] 而不是异常；
 * - 每次同步把结果写进 [SyncStateStore]（时间 / 成败 / 大小 / 提示），供设置页展示。
 */
@Singleton
class GitHubSyncRepository @Inject constructor(
    private val api: GitHubApi,
    private val settings: SyncSettings,
    private val tokenStore: TokenStore,
    private val stateStore: SyncStateStore,
    private val clock: Clock,
) {

    /** 当前配置快照（设置页保存后立即生效）。 */
    val config: SyncConfig get() = settings.config.value

    /** 只更新 owner/repo；非法/空值由 [SyncSettings.updateRepoTarget] 拒绝且不落库。 */
    fun updateRepoTarget(rawRepoFullName: String): RepoValidation =
        settings.updateRepoTarget(rawRepoFullName)

    /** 清除仓库地址，重置分支与路径。 */
    fun resetRepoTarget() {
        settings.reset()
    }

    /** 上次同步结果；从未同步过返回 null。 */
    fun lastSync(): SyncState? = stateStore.read()

    /**
     * 覆盖式上传：[json] 是完整备份文本（UTF-8）。
     *
     * 首次上传（远端无文件）不带 sha；已有文件先 GET 拿 sha 再 PUT。
     * 409/422 说明两次请求之间远端被其它设备改过：重新 GET 拿最新 sha，只重试一次。
     */
    suspend fun upload(json: String): SyncResult<SyncUploadResult> {
        val sizeBytes = json.toByteArray(Charsets.UTF_8).size
        return translate(recordState = true, sizeBytes = sizeBytes) {
            val config = requireConfiguredTarget()
            val base64 = GitHubBase64.encode(json)
            val message = commitMessage(sizeBytes)

            val sha = api.getFile(config.owner, config.repo, config.path, config.branch)?.sha
            val written = try {
                putFile(config, message, base64, sha)
            } catch (conflict: SyncConflictException) {
                val latestSha = api.getFile(config.owner, config.repo, config.path, config.branch)?.sha
                putFile(config, message, base64, latestSha)
            }

            val syncedAt = clock.nowMillis()
            stateStore.write(
                SyncState(
                    lastSyncAtMillis = syncedAt,
                    success = true,
                    sizeBytes = sizeBytes,
                    message = "已上传 " + sizeBytes + " 字节到 " + config.repoFullName + ":" + config.path,
                ),
            )
            SyncUploadResult(
                commitSha = written.commitSha,
                fileSha = written.fileSha,
                sizeBytes = sizeBytes,
                syncedAtMillis = syncedAt,
            )
        }
    }

    /**
     * 下载远端备份文本（交给导入流程解析）。
     *
     * 远端没有文件时返回 [SyncResult.Failure]，kind 是 [SyncErrorKind.NOT_UPLOADED]，
     * 文案即「尚未上传」——调用方据此提示「先上传一次」，不需要区分异常类型。
     */
    suspend fun download(): SyncResult<String> = translate(recordState = true, sizeBytes = 0) {
        val config = requireConfiguredTarget()
        val file = api.getFile(config.owner, config.repo, config.path, config.branch)
            ?: throw SyncNotUploadedException()
        val text = GitHubBase64.decode(file.base64Content)
        if (text.isBlank()) throw SyncParseException("远端备份内容为空")

        val sizeBytes = text.toByteArray(Charsets.UTF_8).size
        val syncedAt = clock.nowMillis()
        stateStore.write(
            SyncState(
                lastSyncAtMillis = syncedAt,
                success = true,
                sizeBytes = sizeBytes,
                message = "已从 " + config.repoFullName + ":" + config.path + " 下载 " + sizeBytes + " 字节",
            ),
        )
        text
    }

    /**
     * 测试连接：GET 仓库详情（私有仓库必须 Token 有效）。
     *
     * 不写 lastSync：这只是一次探活，不应覆盖「上次同步」的语义。
     */
    suspend fun testConnection(): SyncResult<SyncConnection> =
        translate(recordState = false, sizeBytes = 0) {
            val config = requireConfiguredTarget()
            val repo = api.getRepo(config.owner, config.repo)
            SyncConnection(
                repoFullName = repo.fullName,
                private = repo.private,
                defaultBranch = repo.defaultBranch,
            )
        }

    // ---------- 内部 ----------

    private suspend fun putFile(
        config: SyncConfig,
        message: String,
        base64Content: String,
        sha: String?,
    ): GitHubPutResult = api.putFile(
        owner = config.owner,
        repo = config.repo,
        path = config.path,
        branch = config.branch,
        message = message,
        base64Content = base64Content,
        sha = sha,
    )

    private fun requireConfiguredTarget(): SyncConfig {
        val target = config
        if (!target.isConfigured) throw SyncNotConfiguredException("请先保存自己的 GitHub 备份仓库")
        if (!tokenStore.hasToken()) {
            throw SyncNotConfiguredException("请先在设置里填写 GitHub Token")
        }
        return target
    }

    private fun commitMessage(sizeBytes: Int): String =
        "NovelVault 书架备份 " +
            TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(clock.nowMillis()).atZone(ZoneOffset.UTC)) +
            "（" + sizeBytes + " 字节）"

    private suspend fun <T> translate(
        recordState: Boolean,
        sizeBytes: Int,
        block: suspend () -> T,
    ): SyncResult<T> = try {
        SyncResult.Success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (sync: SyncException) {
        fail(sync.toError(), sizeBytes, recordState)
    } catch (error: Exception) {
        fail(
            SyncError(
                kind = SyncErrorKind.UNKNOWN,
                message = "同步失败：" + (error.message ?: error.javaClass.simpleName),
            ),
            sizeBytes,
            recordState,
        )
    }

    private fun <T> fail(error: SyncError, sizeBytes: Int, recordState: Boolean): SyncResult<T> {
        if (recordState) {
            stateStore.write(
                SyncState(
                    lastSyncAtMillis = clock.nowMillis(),
                    success = false,
                    sizeBytes = sizeBytes,
                    message = error.message,
                ),
            )
        }
        return SyncResult.Failure(error)
    }

    companion object {
        private val TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.ROOT)
    }
}
