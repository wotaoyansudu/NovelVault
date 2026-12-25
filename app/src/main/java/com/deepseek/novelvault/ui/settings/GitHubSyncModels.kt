package com.deepseek.novelvault.ui.settings

import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.sync.SyncConfig
import com.deepseek.novelvault.data.sync.SyncErrorKind
import com.deepseek.novelvault.data.sync.SyncState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 「GitHub 备份」分组的纯逻辑（docs/03 §11、docs/01 FR-DATA-06~09）。
 *
 * 这里刻意不碰 Android/Compose/协程：状态判定、Token 校验、按钮启用条件、时间与大小格式化
 * 都是纯函数，JVM 单测直接覆盖（本项目没有 Robolectric）。
 */

/** 同一时刻只允许一个同步动作（docs/03 §11「三动作互斥」）。 */
enum class GitHubSyncAction { TEST_CONNECTION, UPLOAD, RESTORE }

/** Token 草稿的校验结果。空与过短要分开提示，不能都叫「无效」。 */
enum class TokenIssue { NONE, EMPTY, TOO_SHORT }

/**
 * fine-grained PAT 一般 90+ 位、classic PAT 40 位；20 位是「明显手滑」的下限，
 * 不追求精确匹配格式（GitHub 会返回 401，比本地正则误判更好排查）。
 */
const val GITHUB_TOKEN_MIN_LENGTH: Int = 20

fun validateTokenDraft(raw: String?): TokenIssue {
    val trimmed = raw?.trim().orEmpty()
    return when {
        trimmed.isEmpty() -> TokenIssue.EMPTY
        trimmed.length < GITHUB_TOKEN_MIN_LENGTH -> TokenIssue.TOO_SHORT
        else -> TokenIssue.NONE
    }
}

/** 已保存的 Token 只回显末 4 位；明文永远不进 UI 状态。 */
fun maskTokenTail(token: String?): String? {
    val trimmed = token?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return "••••" + trimmed.takeLast(4)
}

/** 状态机：没有可解开的 Token 就是「未配置」（配置项本身有默认值，不会是空）。 */
enum class GitHubSyncStatus { NOT_CONFIGURED, READY }

fun githubSyncStatus(config: SyncConfig, hasToken: Boolean): GitHubSyncStatus =
    if (hasToken && config.isConfigured) GitHubSyncStatus.READY else GitHubSyncStatus.NOT_CONFIGURED

/** 三个动作 + Token 编辑/保存/清除的启用条件（纯函数，单测直接断言）。 */
data class GitHubSyncActions(
    val testConnection: Boolean,
    val upload: Boolean,
    val restore: Boolean,
    val saveToken: Boolean,
    val clearToken: Boolean,
)

fun githubSyncActions(
    hasToken: Boolean,
    config: SyncConfig,
    busy: GitHubSyncAction?,
    tokenIssue: TokenIssue,
): GitHubSyncActions {
    val idle = busy == null
    val ready = idle && hasToken && config.isConfigured
    return GitHubSyncActions(
        testConnection = ready,
        upload = ready,
        restore = ready,
        saveToken = idle && tokenIssue == TokenIssue.NONE,
        clearToken = idle && hasToken,
    )
}

/** 「12.4 KB」这类展示；上传结果与最近同步共用。 */
fun formatFileSize(bytes: Int): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> bytes.toString() + " B"
    bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}

/** 「11-25 18:40」；跨年补年份，避免「去年 11-25」和「今年」混在一起。 */
fun formatSyncTime(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val instant = Instant.ofEpochMilli(millis).atZone(zone)
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val pattern = if (instant.year == now.year) "MM-dd HH:mm" else "yyyy-MM-dd HH:mm"
    return DateTimeFormatter.ofPattern(pattern, Locale.ROOT).format(instant)
}

/** 最近一次同步的可读摘要（设置页状态行直接消费）。 */
data class SyncSummary(
    val timeText: String,
    val success: Boolean,
    val sizeText: String,
    val message: String,
)

fun summarizeLastSync(
    state: SyncState?,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): SyncSummary? {
    if (state == null) return null
    return SyncSummary(
        timeText = formatSyncTime(state.lastSyncAtMillis, nowMillis, zone),
        success = state.success,
        sizeText = formatFileSize(state.sizeBytes),
        message = state.message.trim(),
    )
}

/** 仓库文件页 URL：上传成功后「在 GitHub 打开」用。 */
fun githubFileUrl(config: SyncConfig): String =
    "https://github.com/" + config.owner + "/" + config.repo + "/blob/" + config.branch + "/" + config.path

/**
 * 恢复失败时是否按「尚未上传」空态处理（docs/01 FR-DATA-08：文件 404 是空态不是错误）。
 */
fun isNotUploaded(kind: SyncErrorKind): Boolean = kind == SyncErrorKind.NOT_UPLOADED

/** 错误分类 → 界面标签：401/403/404/网络必须一眼能区分（docs/03 §11 错误态）。 */
fun syncErrorLabelRes(kind: SyncErrorKind): Int = when (kind) {
    SyncErrorKind.NOT_CONFIGURED -> R.string.settings_github_error_not_configured
    SyncErrorKind.UNAUTHORIZED -> R.string.settings_github_error_unauthorized
    SyncErrorKind.FORBIDDEN -> R.string.settings_github_error_forbidden
    SyncErrorKind.NOT_FOUND -> R.string.settings_github_error_not_found
    SyncErrorKind.NOT_UPLOADED -> R.string.settings_github_error_not_uploaded
    SyncErrorKind.CONFLICT -> R.string.settings_github_error_conflict
    SyncErrorKind.RATE_LIMITED -> R.string.settings_github_error_rate_limited
    SyncErrorKind.NETWORK -> R.string.settings_github_error_network
    SyncErrorKind.PARSE -> R.string.settings_github_error_parse
    SyncErrorKind.HTTP -> R.string.settings_github_error_http
    SyncErrorKind.UNKNOWN -> R.string.settings_github_error_unknown
}