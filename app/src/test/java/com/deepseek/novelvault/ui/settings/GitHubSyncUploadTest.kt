package com.deepseek.novelvault.ui.settings

import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.sync.FakeHttpTransport
import com.deepseek.novelvault.data.sync.GitHubBase64
import com.deepseek.novelvault.data.sync.GitHubSyncRepository
import com.deepseek.novelvault.data.sync.InMemorySyncStore
import com.deepseek.novelvault.data.sync.OkHttpGitHubApi
import com.deepseek.novelvault.data.sync.PreferencesSyncSettings
import com.deepseek.novelvault.data.sync.PreferencesSyncStateStore
import com.deepseek.novelvault.data.sync.SyncErrorKind
import com.deepseek.novelvault.data.sync.SyncResult
import com.deepseek.novelvault.data.sync.TokenStore
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「GitHub 备份」上传/下载链路的假服务器测试（FakeHttpTransport，不碰真实网络）。
 *
 * 覆盖 captain 指定的收尾口径：
 * - 上传内容：PUT body 的 base64 解码后与导出的 JSON 完全一致；
 * - 路径 / 分支：固定 novelvault/bookshelf.json + main；
 * - sha 覆盖：覆盖上传必须带 sha，首次上传不能带；
 * - 409 冲突：重新 GET 拿最新 sha 后只重试一次；
 * - 401/403/404/网络错误的映射（真实网络不可达这些分支时，这是唯一可重复的证据）。
 */
class GitHubSyncUploadTest {

    private val json = """{"schemaVersion":1,"novels":[{"title":"宗门风云录"}]}"""

    private val now = 1_767_000_000_000L

    private class FakeTokenStore(private var token: String? = "ghp_" + "a".repeat(36)) : TokenStore {
        override fun hasToken(): Boolean = token != null
        override fun readToken(): String? = token
        override fun saveToken(token: String) {
            this.token = token
        }
        override fun clearToken() {
            token = null
        }
    }

    private data class Harness(
        val repo: GitHubSyncRepository,
        val transport: FakeHttpTransport,
        val store: InMemorySyncStore,
        val tokens: FakeTokenStore,
    )

    private fun harness(token: String? = "ghp_" + "a".repeat(36)): Harness {
        val transport = FakeHttpTransport()
        val store = InMemorySyncStore()
        val tokens = FakeTokenStore(token)
        val api = OkHttpGitHubApi(transport = transport, tokenProvider = { tokens.readToken() })
        val repo = GitHubSyncRepository(
            api = api,
            settings = PreferencesSyncSettings(store).apply { updateRepoTarget("example-user/novelvault-data") },
            tokenStore = tokens,
            stateStore = PreferencesSyncStateStore(store),
            clock = Clock { now },
        )
        return Harness(repo, transport, store, tokens)
    }

    private fun putOkBody(commitSha: String, fileSha: String, size: Int): String =
        """{"content":{"sha":"$commitSha-content","size":$size},"commit":{"sha":"$commitSha"}}""".replace("$commitSha-content", fileSha)

    private fun contentsOkBody(sha: String, content: String): String =
        """{"path":"novelvault/bookshelf.json","sha":"$sha","size":""" + content.length +
            ""","encoding":"base64","content":"$content"}"""

    private fun bodyOf(requestBody: String?): JsonObject = Json.parseToJsonElement(requestBody!!).jsonObject

    @Test
    fun `首次上传不带 sha 且内容与路径分支完全正确`() = runBlocking {
        val h = harness()
        h.transport.enqueue(404, """{"message":"Not Found"}""")
        h.transport.enqueue(201, putOkBody("commit-1", "file-1", json.toByteArray().size))

        val result = h.repo.upload(json)

        assertTrue(result is SyncResult.Success)
        assertEquals(2, h.transport.requests.size)
        val get = h.transport.requests[0]
        val put = h.transport.requests[1]

        val encodedPath = URLEncoder.encode("novelvault", "UTF-8") + "/" +
            URLEncoder.encode("bookshelf.json", "UTF-8")
        assertEquals(
            "https://api.github.com/repos/example-user/novelvault-data/contents/" + encodedPath + "?ref=main",
            get.url,
        )
        assertEquals("GET", get.method)
        assertEquals("https://api.github.com/repos/example-user/novelvault-data/contents/" + encodedPath, put.url)
        assertEquals("PUT", put.method)
        assertEquals("application/json; charset=utf-8", put.headers["Content-Type"])

        val payload = bodyOf(put.body)
        assertEquals("main", payload["branch"]?.jsonPrimitive?.content)
        assertEquals(json, GitHubBase64.decode(payload["content"]!!.jsonPrimitive.content))
        assertNull("首次上传不能带 sha", payload["sha"])
        assertTrue(payload["message"]!!.jsonPrimitive.content.contains("字节"))

        val success = result as SyncResult.Success
        assertEquals(json.toByteArray().size, success.value.sizeBytes)
        assertEquals("commit-1", success.value.commitSha)
        assertEquals("file-1", success.value.fileSha)
        assertEquals(now, h.store.getLong("sync_last_at", 0L))
        assertEquals(true, h.store.getBoolean("sync_last_success", false))
    }

    @Test
    fun `覆盖上传带远端 sha`() = runBlocking {
        val h = harness()
        h.transport.enqueue(200, contentsOkBody("old-sha", GitHubBase64.encode("old")))
        h.transport.enqueue(200, putOkBody("commit-2", "file-2", json.length))

        assertTrue(h.repo.upload(json) is SyncResult.Success)

        val put = h.transport.requests[1]
        assertEquals("old-sha", bodyOf(put.body)["sha"]?.jsonPrimitive?.content)
    }

    @Test
    fun `409 冲突重新取 sha 后只重试一次`() = runBlocking {
        val h = harness()
        h.transport.enqueue(404, null)
        h.transport.enqueue(409, """{"message":"sha mismatch"}""")
        h.transport.enqueue(200, contentsOkBody("new-sha", GitHubBase64.encode("remote")))
        h.transport.enqueue(200, putOkBody("commit-3", "file-3", json.length))

        val result = h.repo.upload(json)
        assertTrue(result is SyncResult.Success)

        assertEquals(4, h.transport.requests.size)
        assertEquals(listOf("GET", "PUT", "GET", "PUT"), h.transport.requests.map { it.method })
        assertEquals("new-sha", bodyOf(h.transport.requests[3].body)["sha"]?.jsonPrimitive?.content)
    }

    @Test
    fun `未保存 Token 时不会发出任何请求`() = runBlocking {
        val h = harness(token = null)
        val result = h.repo.upload(json)
        assertTrue(result is SyncResult.Failure)
        assertEquals(SyncErrorKind.NOT_CONFIGURED, (result as SyncResult.Failure).error.kind)
        assertTrue(h.transport.requests.isEmpty())
    }

    @Test
    fun `下载 404 映射为尚未上传空态`() = runBlocking {
        val h = harness()
        h.transport.enqueue(404, null)
        val result = h.repo.download()
        assertTrue(result is SyncResult.Failure)
        val kind = (result as SyncResult.Failure).error.kind
        assertEquals(SyncErrorKind.NOT_UPLOADED, kind)
        assertTrue(isNotUploaded(kind))
    }

    @Test
    fun `下载内容解码后与上传的 JSON 一致`() = runBlocking {
        val h = harness()
        val folded = GitHubBase64.encode(json).chunked(60).joinToString("\n")
        h.transport.enqueue(200, contentsOkBody("sha-x", folded))
        val result = h.repo.download()
        assertTrue(result is SyncResult.Success)
        assertEquals(json, (result as SyncResult.Success).value)
    }

    @Test
    fun `测试连接把 401 403 404 网络错误映射成不同分类`() = runBlocking {
        val cases = listOf(
            401 to SyncErrorKind.UNAUTHORIZED,
            403 to SyncErrorKind.FORBIDDEN,
            404 to SyncErrorKind.NOT_FOUND,
        )
        for ((code, expected) in cases) {
            val h = harness()
            h.transport.enqueue(code, """{"message":"..."}""")
            val result = h.repo.testConnection()
            assertTrue("code=" + code, result is SyncResult.Failure)
            assertEquals("code=" + code, expected, (result as SyncResult.Failure).error.kind)
        }

        val offline = harness()
        offline.transport.enqueueFailure(IOException("timeout"))
        val network = offline.repo.testConnection()
        assertTrue(network is SyncResult.Failure)
        assertEquals(SyncErrorKind.NETWORK, (network as SyncResult.Failure).error.kind)

        val ok = harness()
        ok.transport.enqueue(
            200,
            """{"full_name":"example-user/novelvault-data","private":true,"default_branch":"main"}""",
        )
        val connected = ok.repo.testConnection()
        assertTrue(connected is SyncResult.Success)
        assertEquals("example-user/novelvault-data", (connected as SyncResult.Success).value.repoFullName)
        assertTrue(connected.value.private)
        assertFalse(ok.transport.requests.first().headers["Authorization"].orEmpty().isBlank())
    }
}
