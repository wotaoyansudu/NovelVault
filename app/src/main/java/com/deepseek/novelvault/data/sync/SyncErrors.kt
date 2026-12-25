package com.deepseek.novelvault.data.sync

/**
 * GitHub 同步的错误分类（用户决策 2026-11-25：仅手动上传、固定路径覆盖）。
 *
 * 数据层内部用 [SyncException] 跨函数传递原因，跨到调用方（设置页 / ViewModel）时
 * 统一翻译成 [SyncError] 值 —— 同步失败是日常状态，不该用异常表达。
 */
enum class SyncErrorKind {
    /** 没填 Token。 */
    NOT_CONFIGURED,

    /** 401：Token 无效 / 过期 / 无该仓库权限。 */
    UNAUTHORIZED,

    /** 403：Token 权限不足，或仓库只读。 */
    FORBIDDEN,

    /** 404：仓库不存在（读文件时的 404 另有含义，见 [NOT_UPLOADED]）。 */
    NOT_FOUND,

    /** 远端还没有备份（读取内容返回 404），不是故障。 */
    NOT_UPLOADED,

    /** 409 / 422：远端文件被改动，需要带最新 sha 重试。 */
    CONFLICT,

    /** 429：GitHub 限流。 */
    RATE_LIMITED,

    /** 网络不可达 / 超时 / DNS 失败。 */
    NETWORK,

    /** 响应不是预期的 JSON 或 base64。 */
    PARSE,

    /** 其它 HTTP 状态码（5xx 等）。 */
    HTTP,

    /** 兜底（本地异常等）。 */
    UNKNOWN,
}

/** 面向调用方的错误值：kind 决定 UI 图标/分支，message 直接可读。 */
data class SyncError(val kind: SyncErrorKind, val message: String)

/**
 * 同步层内部异常。只用于「跨函数传递失败原因」，不要漏到 UI：
 * [GitHubSyncRepository] 会把它翻译成 [SyncError] 放进 [SyncResult.Failure]。
 *
 * 刻意不携带请求体与 Token：异常文本会被写进日志/界面，绝不能包含机密。
 */
sealed class SyncException(message: String, val kind: SyncErrorKind) : Exception(message) {

    fun toError(): SyncError = SyncError(kind, message ?: kind.name)
}

/** 没配置 Token。 */
class SyncNotConfiguredException(detail: String) :
    SyncException("同步未配置：" + detail, SyncErrorKind.NOT_CONFIGURED)

/** 401。 */
class SyncUnauthorizedException :
    SyncException(
        "Token 无效或没有该仓库的权限（401）：请确认 Token 未过期，且能访问这个私有仓库",
        SyncErrorKind.UNAUTHORIZED,
    )

/** 403。 */
class SyncForbiddenException(detail: String = "") :
    SyncException(
        "没有该仓库的访问权限（403）：请确认 Token 勾选了 repo 权限" + detailSuffix(detail),
        SyncErrorKind.FORBIDDEN,
    )

/** 404（仓库/路径不存在）。 */
class SyncNotFoundException(detail: String = "") :
    SyncException(
        "仓库或文件不存在（404）：请检查 owner / repo 是否填对" + detailSuffix(detail),
        SyncErrorKind.NOT_FOUND,
    )

/** 409 / 422：文件已存在但没有（或带错）sha。 */
class SyncConflictException(val statusCode: Int) :
    SyncException(
        "远端文件冲突（" + statusCode + "）：文件已被其它设备更新，需要带上最新 sha 重试",
        SyncErrorKind.CONFLICT,
    )

/** 429。 */
class SyncRateLimitedException(val retryAfterSeconds: Long?) :
    SyncException(
        "GitHub 接口限流（429）" +
            if (retryAfterSeconds == null) "：请稍后重试" else "：请 " + retryAfterSeconds + " 秒后重试",
        SyncErrorKind.RATE_LIMITED,
    )

/** 网络失败（连接/超时/DNS）。 */
class SyncNetworkException(val reason: String) :
    SyncException("网络连接失败：" + reason, SyncErrorKind.NETWORK)

/** 响应无法解析（非 JSON、缺字段、非 base64）。 */
class SyncParseException(val detail: String) :
    SyncException("GitHub 返回内容无法解析：" + detail, SyncErrorKind.PARSE)

/** 其它非 2xx（主要是 5xx）。 */
class SyncHttpException(val statusCode: Int, detail: String) :
    SyncException(
        "GitHub 返回异常状态码 " + statusCode + (if (detail.isEmpty()) "" else "：" + detail),
        SyncErrorKind.HTTP,
    )

/** 远端还没有备份：GET 内容 404，语义上是「尚未上传」而不是错误。 */
class SyncNotUploadedException :
    SyncException("尚未上传：远端还没有备份，请先点「立即上传」", SyncErrorKind.NOT_UPLOADED)

/** 把 GitHub 的英文错误摘要附在中文提示后面（不是顶掉提示）。 */
private fun detailSuffix(detail: String): String =
    if (detail.isEmpty()) "" else "（" + detail + "）"
