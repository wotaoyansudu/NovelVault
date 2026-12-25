package com.deepseek.novelvault.data.sync

import java.io.IOException
import java.net.URLEncoder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * GitHub Contents API 的抽象（用户决策 2026-11-25）。
 *
 * 只做 HTTP + JSON：不碰 SharedPreferences、不碰 Room、不写日志。
 * - 校验收仓库：[getRepo] → GET /repos/{owner}/{repo}
 * - 读文件：[getFile] → GET /repos/{owner}/{repo}/contents/{path}?ref={branch}（404 = 尚未上传，返回 null）
 * - 写文件：[putFile] → PUT /repos/{owner}/{repo}/contents/{path}（覆盖式，已有文件必须带 sha）
 *
 * 失败一律抛 [SyncException] 的子类，调用方据此翻译成 [SyncError]。
 */
interface GitHubApi {

    suspend fun getRepo(owner: String, repo: String): GitHubRepo

    /** 返回 null 表示远端还没有该文件（GitHub 的 404），语义是「尚未上传」。 */
    suspend fun getFile(owner: String, repo: String, path: String, branch: String): GitHubFile?

    suspend fun putFile(
        owner: String,
        repo: String,
        path: String,
        branch: String,
        message: String,
        base64Content: String,
        sha: String?,
    ): GitHubPutResult
}

/**
 * OkHttp 实现。
 *
 * @param tokenProvider 每次请求时取当前 Token（用户在设置里改了立即生效）；
 *   返回空表示未配置，直接抛 [SyncNotConfiguredException]，不会发出请求。
 */
class OkHttpGitHubApi(
    private val transport: HttpTransport,
    private val tokenProvider: () -> String?,
    private val baseUrl: String = DEFAULT_BASE_URL,
) : GitHubApi {

    override suspend fun getRepo(owner: String, repo: String): GitHubRepo {
        val response = call(HttpRequest("GET", repoUrl(owner, repo), requestHeaders()))
        requireSuccess(response, "读取仓库")
        val root = parseObject(response.body, "读取仓库")
        return GitHubRepo(
            fullName = root.stringOrNull("full_name") ?: (owner + "/" + repo),
            private = root.booleanOrFalse("private"),
            defaultBranch = root.stringOrNull("default_branch"),
        )
    }

    override suspend fun getFile(owner: String, repo: String, path: String, branch: String): GitHubFile? {
        val response = call(
            HttpRequest("GET", contentsUrl(owner, repo, path, branch), requestHeaders()),
        )
        // 404 在这里是「远端还没有备份」，由调用方翻译成「尚未上传」。
        if (response.code == 404) return null
        requireSuccess(response, "读取备份文件")
        val root = parseObject(response.body, "读取备份文件")

        val encoding = root.stringOrNull("encoding")
        if (encoding != null && encoding != "base64") {
            throw SyncParseException(
                "文件编码为 " + encoding + "（GitHub 只对 1MB 以内的文件返回内容），请改用更小的备份",
            )
        }
        val content = root.stringOrNull("content")
            ?: throw SyncParseException("读取备份文件：响应缺少 content 字段")
        val sha = root.stringOrNull("sha")
            ?: throw SyncParseException("读取备份文件：响应缺少 sha 字段")
        return GitHubFile(
            path = root.stringOrNull("path") ?: path,
            sha = sha,
            sizeBytes = root.intOrNull("size") ?: 0,
            base64Content = content,
        )
    }

    override suspend fun putFile(
        owner: String,
        repo: String,
        path: String,
        branch: String,
        message: String,
        base64Content: String,
        sha: String?,
    ): GitHubPutResult {
        val payload = buildJsonObject {
            put("message", message)
            put("content", base64Content)
            put("branch", branch)
            // 首次上传不能带 sha（GitHub 会 422）；覆盖上传必须带。
            if (!sha.isNullOrBlank()) put("sha", sha)
        }.toString()
        val response = call(
            HttpRequest("PUT", contentsUrl(owner, repo, path), requestHeaders(), payload),
        )
        requireSuccess(response, "上传备份文件")
        val root = parseObject(response.body, "上传备份文件")
        val content = root.objectOrNull("content")
        val commit = root.objectOrNull("commit")
        return GitHubPutResult(
            commitSha = commit?.stringOrNull("sha"),
            fileSha = content?.stringOrNull("sha"),
            sizeBytes = content?.intOrNull("size"),
        )
    }

    // ---------- 请求构造 ----------

    private fun requestHeaders(): Map<String, String> {
        val token = tokenProvider()?.trim().orEmpty()
        if (token.isEmpty()) throw SyncNotConfiguredException("请先在设置里填写 GitHub Token")
        return mapOf(
            "Accept" to ACCEPT_HEADER,
            "Authorization" to "Bearer " + token,
            "X-GitHub-Api-Version" to API_VERSION,
            "User-Agent" to USER_AGENT,
            "Content-Type" to "application/json; charset=utf-8",
        )
    }

    private fun repoUrl(owner: String, repo: String): String =
        baseUrl.trimEnd('/') + "/repos/" + segment(owner) + "/" + segment(repo)

    private fun contentsUrl(owner: String, repo: String, path: String, branch: String? = null): String {
        val encodedPath = path.split('/')
            .filter { it.isNotBlank() }
            .joinToString("/") { segment(it) }
        val url = repoUrl(owner, repo) + "/contents/" + encodedPath
        return if (branch.isNullOrBlank()) url else url + "?ref=" + segment(branch)
    }

    /** 逐段 URL 编码：owner/repo/branch 可能含空格或中文（路径允许中文文件名）。 */
    private fun segment(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

    private suspend fun call(request: HttpRequest): HttpResponse = try {
        transport.execute(request)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (sync: SyncException) {
        throw sync
    } catch (io: IOException) {
        throw SyncNetworkException(io.message ?: io.javaClass.simpleName)
    } catch (error: Exception) {
        throw SyncNetworkException(error.message ?: error.javaClass.simpleName)
    }

    // ---------- 状态码 → 错误类型 ----------

    private fun requireSuccess(response: HttpResponse, action: String) {
        if (response.code in 200..299) return
        val snippet = snippet(response.body)
        throw when (response.code) {
            401 -> SyncUnauthorizedException()
            403 -> SyncForbiddenException(snippet)
            404 -> SyncNotFoundException(snippet)
            409 -> SyncConflictException(response.code)
            422 -> SyncConflictException(response.code)
            429 -> SyncRateLimitedException(retryAfterSeconds(response))
            else -> SyncHttpException(response.code, action + (if (snippet.isEmpty()) "" else "：" + snippet))
        }
    }

    private fun retryAfterSeconds(response: HttpResponse): Long? =
        response.header("Retry-After")?.trim()?.toLongOrNull()

    /** 错误摘要：压成一行、截断，既方便展示也避免把整段响应带进界面。 */
    private fun snippet(body: String?): String =
        body?.trim()?.replace(WHITESPACE, " ")?.take(SNIPPET_LIMIT).orEmpty()

    // ---------- JSON ----------

    private fun parseObject(body: String?, action: String): JsonObject {
        val raw = body?.trim().orEmpty()
        if (raw.isEmpty()) throw SyncParseException(action + "：响应为空")
        return try {
            Json.parseToJsonElement(raw).jsonObject
        } catch (error: Exception) {
            throw SyncParseException(action + "：响应不是合法的 JSON")
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.intOrNull(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.booleanOrFalse(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false

    private fun JsonObject.objectOrNull(key: String): JsonObject? =
        this[key] as? JsonObject

    private fun HttpResponse.header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    companion object {
        const val DEFAULT_BASE_URL: String = "https://api.github.com"
        const val USER_AGENT: String = "NovelVault-Android"
        const val ACCEPT_HEADER: String = "application/vnd.github+json"
        const val API_VERSION: String = "2022-11-28"

        private const val SNIPPET_LIMIT = 160
        private val WHITESPACE = Regex("\\s+")
    }
}
