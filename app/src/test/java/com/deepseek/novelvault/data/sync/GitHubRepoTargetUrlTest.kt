package com.deepseek.novelvault.data.sync

import com.deepseek.novelvault.core.time.Clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 「仓库可配置」的端到端 URL 断言（t30）：
 * 通过 [FakeHttpTransport] 检查测试连接 / 上传 / 下载三条链路都使用当前保存的
 * owner/repo，并验证非法值不会改变后续请求的 URL。
 */
class GitHubRepoTargetUrlTest {

    private val transport = FakeHttpTransport()
    private val tokenStore = EncryptedTokenStore(
        InMemorySyncStore(),
        AesGcmTokenCipher(JvmKeyStoreBackend(), "repo_url_test_alias"),
    )
    private val settings = PreferencesSyncSettings(InMemorySyncStore())
    private val stateStore = PreferencesSyncStateStore(InMemorySyncStore())
    private val clock = Clock { 1_700_000_000_000L }
    private val api = OkHttpGitHubApi(transport, tokenProvider = { tokenStore.readToken() })
    private val repository = GitHubSyncRepository(api, settings, tokenStore, stateStore, clock)

    @Before
    fun setUp() {
        tokenStore.saveToken("ghp_test_token")
    }

    @Test
    fun uploadUsesSavedRepoInUrls() = runBlocking {
        settings.updateRepoTarget("new-owner/new-repo")
        transport.enqueue(404, "")
        transport.enqueue(
            201,
            """{"content":{"sha":"file-sha","size":2},"commit":{"sha":"commit-sha"}}""",
        )

        val result = repository.upload("{}")

        assertTrue(result.isSuccess)
        assertEquals(2, transport.requests.size)
        assertEquals(
            "https://api.github.com/repos/new-owner/new-repo/contents/novelvault/bookshelf.json?ref=main",
            transport.requests[0].url,
        )
        assertEquals("GET", transport.requests[0].method)

        val put = transport.requests[1]
        assertEquals("PUT", put.method)
        assertEquals(
            "https://api.github.com/repos/new-owner/new-repo/contents/novelvault/bookshelf.json",
            put.url,
        )
        assertTrue("上传请求体应固定 branch=main", put.body!!.contains("\"branch\":\"main\""))
    }

    @Test
    fun testConnectionUsesSavedRepoInUrl() = runBlocking {
        settings.updateRepoTarget("another-owner/another-repo")
        transport.enqueue(
            200,
            """{"full_name":"another-owner/another-repo","private":true,"default_branch":"main"}""",
        )

        val result = repository.testConnection()

        assertTrue(result.isSuccess)
        assertEquals(
            "https://api.github.com/repos/another-owner/another-repo",
            transport.requests.single().url,
        )
    }

    @Test
    fun downloadUsesSavedRepoInUrl() = runBlocking {
        settings.updateRepoTarget("dl-owner/dl-repo")
        transport.enqueue(
            200,
            """{"sha":"abc","path":"novelvault/bookshelf.json","size":2,"content":"e30=","encoding":"base64"}""",
        )

        val result = repository.download()

        assertTrue(result.isSuccess)
        assertEquals("{}", result.valueOrNull())
        assertEquals(
            "https://api.github.com/repos/dl-owner/dl-repo/contents/novelvault/bookshelf.json?ref=main",
            transport.requests.single().url,
        )
    }

    @Test
    fun invalidTargetDoesNotChangeLaterRequestUrl() = runBlocking {
        settings.updateRepoTarget("valid-owner/valid-repo")

        val rejected = repository.updateRepoTarget("not a repo")

        assertEquals(RepoIssue.INVALID, rejected.issue)
        transport.enqueue(404, "")
        transport.enqueue(
            201,
            """{"content":{"sha":"f","size":2},"commit":{"sha":"c"}}""",
        )
        repository.upload("{}")
        assertTrue(
            transport.requests[0].url.contains("/repos/valid-owner/valid-repo/"),
        )
    }
}
