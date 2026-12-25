package com.deepseek.novelvault.data.sync

import java.util.Base64

/** GET /repos/{owner}/{repo} 的结果（用于「测试连接」）。 */
data class GitHubRepo(
    val fullName: String,
    val private: Boolean,
    val defaultBranch: String?,
)

/**
 * GET /repos/{owner}/{repo}/contents/{path} 的结果。
 *
 * [base64Content] 保持 GitHub 原样（可能带换行），解码交给 [GitHubBase64]。
 */
data class GitHubFile(
    val path: String,
    val sha: String,
    val sizeBytes: Int,
    val base64Content: String,
)

/** PUT 的结果：commit sha 用于在 GitHub 上核对，fileSha 是写入后的 blob sha。 */
data class GitHubPutResult(
    val commitSha: String?,
    val fileSha: String?,
    val sizeBytes: Int?,
)

/**
 * GitHub Contents API 的 base64 编解码（UTF-8）。
 *
 * 用 java.util.Base64 而不是 android.util.Base64：minSdk 26 已有前者，
 * 且 JVM 单测能直接跑（本项目没有 Robolectric）。
 * 解码用 MIME 解码器：GitHub 对较长内容会按 60 字符折行。
 */
object GitHubBase64 {

    private val encoder = Base64.getEncoder()
    private val mimeDecoder = Base64.getMimeDecoder()

    fun encode(text: String): String = encoder.encodeToString(text.toByteArray(Charsets.UTF_8))

    fun decode(encoded: String): String = String(decodeBytes(encoded), Charsets.UTF_8)

    fun decodeBytes(encoded: String): ByteArray = try {
        mimeDecoder.decode(encoded)
    } catch (error: IllegalArgumentException) {
        throw SyncParseException("内容不是合法的 base64")
    }
}
