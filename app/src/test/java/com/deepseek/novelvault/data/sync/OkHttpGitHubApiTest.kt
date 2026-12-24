package com.deepseek.novelvault.data.sync

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OkHttpGitHubApi 的单测：用 [FakeHttpTransport] 当假服务器，验证 URL / 方法 / 请求体 / 状态码映射。
 *
 * 覆盖 PUT（首次无 sha、覆盖带 sha）、GET 内容、GET 仓库，以及
 * 401 / 403 / 404 / 409 / 422 / 429 / 网络 / 解析 八类失败。
 */
class OkHttpGitHubApiTest {

    private val transport = FakeHttpTransport()

    private fun api(token: String? = "ghp_test_token"): OkHttpGitHubApi =
        OkHttpGitHubApi(transport = transport, tokenProvider = { token })

    private fun bodyOf(request: HttpRequest): JsonObject {
        val raw = request.body
        requireNotNull(raw) { "请求没有 body" }
        return Json.parseToJsonElement(raw).jsonObject
    }

    // ---------- GET /repos/{owner}/{repo} ----------

    @Test
    fun getRepoParsesResponseAndSendsExpectedRequest() = runBlocking {
        transport.enqueue(
            200,
            """{"full_name":"example-user/novelvault-data","private":true,"default_branch":"main"}""",
        )

        val repo = api().getRepo("example-user", "novelvault-data")

        assertEquals("example-user/novelvault-data", repo.fullName)
        assertTrue(repo.private)
        assertEquals("main", repo.defaultBranch)

        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://api.github.com/repos/example-user/novelvault-data", request.url)
        assertEquals("Bearer ghp_test_token", request.headers["Authorization"])
        assertEquals("application/vnd.github+json", request.headers["Accept"])
        assertEquals("2022-11-28", request.headers["X-GitHub-Api-Version"])
        assertEquals("NovelVault-Android", request.headers["User-Agent"])
        assertNull(request.body)
    }

    @Test
    fun getRepoWithoutTokenFailsBeforeAnyRequest() {
        val error = expectSyncException(SyncErrorKind.NOT_CONFIGURED) {
            api(token = null).getRepo("o", "r")
        }

        assertTrue(error.message!!.contains("Token"))
        assertTrue(transport.requests.isEmpty())
    }

    // ---------- GET /repos/{owner}/{repo}/contents/{path} ----------

    @Test
    fun getFileParsesBase64ContentAndSha() = runBlocking {
        transport.enqueue(
            200,
            """{"sha":"abc123","path":"novelvault/bookshelf.json","size":42,""" +
                """"content":"e30=","encoding":"base64"}""",
        )

        val file = api().getFile("o", "r", "novelvault/bookshelf.json", "main")

        assertEquals("abc123", file!!.sha)
        assertEquals("novelvault/bookshelf.json", file.path)
        assertEquals(42, file.sizeBytes)
        assertEquals("e30=", file.base64Content)
        assertEquals(
            "https://api.github.com/repos/o/r/contents/novelvault/bookshelf.json?ref=main",
            transport.requests.single().url,
        )
    }

    @Test
    fun getFileReturnsNullOn404() = runBlocking {
        transport.enqueue(404, """{"message":"Not Found"}""")

        assertNull(api().getFile("o", "r", "novelvault/bookshelf.json", "main"))
    }

    @Test
    fun getFileRejectsNonBase64Encoding() {
        transport.enqueue(
            200,
            """{"sha":"abc","path":"p","size":1048577,"encoding":"none"}""",
        )

        val error = expectSyncException(SyncErrorKind.PARSE) {
            api().getFile("o", "r", "novelvault/bookshelf.json", "main")
        }
        assertTrue(error.message!!.contains("1MB"))
    }

    @Test
    fun getFileRejectsBrokenJson() {
        transport.enqueue(200, "<html>502 Bad Gateway</html>")

        val error = expectSyncException(SyncErrorKind.PARSE) {
            api().getFile("o", "r", "novelvault/bookshelf.json", "main")
        }
        assertTrue(error.message!!.contains("JSON"))
    }

    @Test
    fun pathAndBranchAreUrlEncoded() = runBlocking {
        transport.enqueue(
            200,
            """{"sha":"s","path":"p","size":1,"content":"e30=","encoding":"base64"}""",
        )

        api().getFile("o", "r", "书架/bookshelf one.json", "feature/x")

        assertEquals(
            "https://api.github.com/repos/o/r/contents/" +
                "%E4%B9%A6%E6%9E%B6/bookshelf%20one.json?ref=feature%2Fx",
            transport.requests.single().url,
        )
    }

    // ---------- PUT /repos/{owner}/{repo}/contents/{path} ----------

    @Test
    fun putFileSendsMessageContentBranchWithoutShaOnFirstUpload() = runBlocking {
        transport.enqueue(
            201,
            """{"content":{"sha":"file-sha","size":42},"commit":{"sha":"commit-sha"}}""",
        )

        val result = api().putFile(
            owner = "o",
            repo = "r",
            path = "novelvault/bookshelf.json",
            branch = "main",
            message = "NovelVault 书架备份",
            base64Content = "e30=",
            sha = null,
        )

        assertEquals("commit-sha", result.commitSha)
        assertEquals("file-sha", result.fileSha)
        assertEquals(42, result.sizeBytes ?: -1)

        val request = transport.requests.single()
        assertEquals("PUT", request.method)
        assertEquals("https://api.github.com/repos/o/r/contents/novelvault/bookshelf.json", request.url)

        val body = bodyOf(request)
        assertEquals("NovelVault 书架备份", body["message"]!!.jsonPrimitive.content)
        assertEquals("e30=", body["content"]!!.jsonPrimitive.content)
        assertEquals("main", body["branch"]!!.jsonPrimitive.content)
        assertFalse("首次上传不应带 sha", body.containsKey("sha"))
    }

    @Test
    fun putFileIncludesShaWhenOverwriting() = runBlocking {
        transport.enqueue(200, """{"content":{"sha":"new"},"commit":{"sha":"c2"}}""")

        api().putFile("o", "r", "novelvault/bookshelf.json", "main", "m", "e30=", "old-sha")

        val body = bodyOf(transport.requests.single())
        assertEquals("old-sha", body["sha"]!!.jsonPrimitive.content)
    }

    @Test
    fun putFileToleratesMissingContentAndCommit() = runBlocking {
        transport.enqueue(200, """{"content":null,"commit":null}""")

        val result = api().putFile("o", "r", "p", "main", "m", "e30=", null)

        assertNull(result.commitSha)
        assertNull(result.fileSha)
        assertNull(result.sizeBytes)
    }

    @Test
    fun putFileRejectsEmptyBodyOnSuccess() {
        transport.enqueue(200, null)

        expectSyncException(SyncErrorKind.PARSE) {
            api().putFile("o", "r", "p", "main", "m", "e30=", null)
        }
    }

    // ---------- 错误映射 ----------

    @Test
    fun maps401ToUnauthorizedWithReadableMessage() {
        transport.enqueue(401, """{"message":"Bad credentials"}""")

        val error = expectSyncException(SyncErrorKind.UNAUTHORIZED) { api().getRepo("o", "r") }
        assertTrue(error.message!!.contains("Token"))
        assertTrue(error.message!!.contains("401"))
    }

    @Test
    fun maps403ToForbidden() {
        transport.enqueue(403, """{"message":"Resource not accessible by personal access token"}""")

        val error = expectSyncException(SyncErrorKind.FORBIDDEN) { api().getRepo("o", "r") }
        assertTrue(error.message!!.contains("403"))
        assertTrue(error.message!!.contains("repo 权限"))
    }

    @Test
    fun maps404ToNotFound() {
        transport.enqueue(404, """{"message":"Not Found"}""")

        val error = expectSyncException(SyncErrorKind.NOT_FOUND) { api().getRepo("o", "r") }
        assertTrue(error.message!!.contains("404"))
        assertTrue(error.message!!.contains("owner"))
    }

    @Test
    fun maps409And422ToConflict() {
        transport.enqueue(409, """{"message":"Conflict"}""")
        expectSyncException(SyncErrorKind.CONFLICT) {
            api().putFile("o", "r", "p", "main", "m", "e30=", "stale-sha")
        }

        transport.enqueue(422, """{"message":"sha wasn't supplied"}""")
        expectSyncException(SyncErrorKind.CONFLICT) {
            api().putFile("o", "r", "p", "main", "m", "e30=", null)
        }
    }

    @Test
    fun maps429ToRateLimitedAndKeepsRetryAfter() {
        transport.enqueue(429, """{"message":"API rate limit exceeded"}""", mapOf("Retry-After" to "30"))

        val error = expectSyncException(SyncErrorKind.RATE_LIMITED) { api().getRepo("o", "r") }
        assertTrue(error.message!!.contains("429"))
        assertTrue(error.message!!.contains("30"))
        assertEquals(30L, (error as SyncRateLimitedException).retryAfterSeconds)
    }

    @Test
    fun mapsOtherStatusCodesToHttpError() {
        transport.enqueue(502, """{"message":"Bad Gateway"}""")

        val error = expectSyncException(SyncErrorKind.HTTP) { api().getRepo("o", "r") }
        assertEquals(502, (error as SyncHttpException).statusCode)
    }

    @Test
    fun mapsIoFailureToNetworkError() {
        transport.enqueueFailure(IOException("timeout"))

        val error = expectSyncException(SyncErrorKind.NETWORK) { api().getRepo("o", "r") }
        assertTrue(error.message!!.contains("timeout"))
    }

    @Test
    fun errorSnippetIsCompressedToOneLineAndTruncated() {
        val longMessage = "第一行" + "\n".repeat(5) + "x".repeat(500)
        transport.enqueue(403, longMessage)

        val error = expectSyncException(SyncErrorKind.FORBIDDEN) { api().getRepo("o", "r") }
        val message = error.message!!
        assertFalse(message.contains("\n"))
        assertTrue(message.length < 400)
    }
}
