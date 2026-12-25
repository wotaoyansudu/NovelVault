package com.deepseek.novelvault.data.sync

import com.deepseek.novelvault.core.time.Clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 同步仓库的单测：用 [FakeGitHubApi] 编排响应，验证
 * 「首次上传无 sha / 覆盖先 GET 再 PUT / 409 只重试一次 / 401 与 403 映射 /
 * 404 视为尚未上传 / lastSync 记录」。
 */
class GitHubSyncRepositoryTest {

    private val api = FakeGitHubApi()
    private val tokenStorage = InMemorySyncStore()
    private val cipher = AesGcmTokenCipher(JvmKeyStoreBackend(), "repo_test_alias")
    private val tokenStore = EncryptedTokenStore(tokenStorage, cipher)
    private val stateStorage = InMemorySyncStore()
    private val stateStore = PreferencesSyncStateStore(stateStorage)
    private val settings = PreferencesSyncSettings(InMemorySyncStore())
    private val now = 1_700_000_000_000L
    private val clock = Clock { now }
    private val repository = GitHubSyncRepository(api, settings, tokenStore, stateStore, clock)

    private val json = "{\"schemaVersion\":1,\"novels\":[]}"
    private val jsonSize = json.toByteArray(Charsets.UTF_8).size

    private fun remoteFile(sha: String) = GitHubFile(
        path = "novelvault/bookshelf.json",
        sha = sha,
        sizeBytes = jsonSize,
        base64Content = GitHubBase64.encode(json),
    )

    @Before
    fun setUp() {
        settings.updateRepoTarget("example-user/novelvault-data")
        tokenStore.saveToken("ghp_test_token")
    }

    @Test
    fun noRepositoryBlocksAllRemoteCallsEvenWithToken() = runBlocking {
        settings.reset()
        for (result in listOf(repository.testConnection(), repository.upload(json), repository.download())) {
            assertEquals(SyncErrorKind.NOT_CONFIGURED, result.errorOrNull()?.kind)
        }
        assertTrue(api.getRepoCalls.isEmpty())
        assertTrue(api.getFileCalls.isEmpty())
        assertTrue(api.putFileCalls.isEmpty())
    }

    // ---------- 上传 ----------

    @Test
    fun firstUploadDoesNotSendSha() {
        api.enqueueFile(null)
        api.enqueuePut(GitHubPutResult(commitSha = "commit-1", fileSha = "file-1", sizeBytes = jsonSize))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isSuccess)
        val upload = result.valueOrNull()!!
        assertEquals("commit-1", upload.commitSha)
        assertEquals("file-1", upload.fileSha)
        assertEquals(jsonSize, upload.sizeBytes)
        assertEquals(now, upload.syncedAtMillis)

        assertEquals(1, api.getFileCalls.size)
        val put = api.putFileCalls.single()
        assertNull("首次上传不能带 sha", put.sha)
        assertEquals(GitHubBase64.encode(json), put.base64Content)
        assertEquals("example-user", put.owner)
        assertEquals("novelvault-data", put.repo)
        assertEquals("main", put.branch)
        assertEquals("novelvault/bookshelf.json", put.path)
        assertTrue("commit message 应含中文说明", put.message.contains("书架备份"))
    }

    @Test
    fun uploadPayloadIsUtf8Base64OfJson() {
        val chinese = "{\"title\":\"三体\"}"
        api.enqueueFile(null)
        api.enqueuePut(GitHubPutResult(null, null, null))

        runBlocking { repository.upload(chinese) }

        val sent = api.putFileCalls.single().base64Content
        assertEquals(chinese, GitHubBase64.decode(sent))
    }

    @Test
    fun overwriteUploadFetchesShaFirstThenPutsIt() {
        api.enqueueFile(remoteFile("old-sha"))
        api.enqueuePut(GitHubPutResult("commit-2", "new-sha", jsonSize))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isSuccess)
        assertEquals(1, api.getFileCalls.size)
        assertEquals("old-sha", api.putFileCalls.single().sha)
    }

    @Test
    fun conflictRetriesOnceWithFreshSha() {
        api.enqueueFile(remoteFile("old-sha"))
        api.enqueueFile(remoteFile("new-sha"))
        api.enqueuePut(Result.failure(SyncConflictException(409)))
        api.enqueuePut(GitHubPutResult("commit-3", "new-sha", jsonSize))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isSuccess)
        assertEquals(listOf("old-sha", "new-sha"), api.putFileCalls.map { it.sha })
        assertEquals(2, api.getFileCalls.size)
        assertEquals(2, api.putFileCalls.size)
    }

    @Test
    fun conflictOn422AlsoRetriesOnce() {
        api.enqueueFile(null)
        api.enqueuePut(Result.failure(SyncConflictException(422)))
        api.enqueueFile(remoteFile("created-by-other-device"))
        api.enqueuePut(GitHubPutResult("commit-4", "file-4", jsonSize))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isSuccess)
        assertEquals(listOf(null, "created-by-other-device"), api.putFileCalls.map { it.sha })
    }

    @Test
    fun conflictTwiceGivesUpAfterSingleRetry() {
        api.enqueueFile(null)
        api.enqueueFile(remoteFile("moved-on"))
        api.enqueuePut(Result.failure(SyncConflictException(409)))
        api.enqueuePut(Result.failure(SyncConflictException(409)))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isFailure)
        assertEquals(SyncErrorKind.CONFLICT, result.errorOrNull()!!.kind)
        assertEquals("只允许重试一次", 2, api.putFileCalls.size)
        assertEquals(2, api.getFileCalls.size)

        val state = repository.lastSync()!!
        assertFalse(state.success)
        assertEquals(jsonSize, state.sizeBytes)
    }

    @Test
    fun unauthorizedUploadIsReportedAsTokenProblem() {
        api.enqueueFile(null)
        api.enqueuePut(Result.failure(SyncUnauthorizedException()))

        val result = runBlocking { repository.upload(json) }

        assertTrue(result.isFailure)
        val error = result.errorOrNull()!!
        assertEquals(SyncErrorKind.UNAUTHORIZED, error.kind)
        assertTrue(error.message.contains("Token"))

        val state = repository.lastSync()!!
        assertFalse(state.success)
        assertEquals(jsonSize, state.sizeBytes)
        assertEquals(now, state.lastSyncAtMillis)
    }

    @Test
    fun forbiddenUploadIsReportedAsPermissionProblem() {
        api.enqueueFile(Result.failure(SyncForbiddenException()))

        val result = runBlocking { repository.upload(json) }

        assertEquals(SyncErrorKind.FORBIDDEN, result.errorOrNull()!!.kind)
        assertFalse(repository.lastSync()!!.success)
    }

    @Test
    fun networkErrorDuringUploadIsReportedAsNetwork() {
        api.enqueueFile(Result.failure(SyncNetworkException("timeout")))

        val result = runBlocking { repository.upload(json) }

        assertEquals(SyncErrorKind.NETWORK, result.errorOrNull()!!.kind)
    }

    @Test
    fun uploadWithoutTokenFailsFastWithoutAnyRequest() {
        tokenStore.clearToken()

        val result = runBlocking { repository.upload(json) }

        assertEquals(SyncErrorKind.NOT_CONFIGURED, result.errorOrNull()!!.kind)
        assertTrue(api.getFileCalls.isEmpty())
        assertTrue(api.putFileCalls.isEmpty())
    }

    @Test
    fun customConfigDrivesRequestFields() {
        settings.update("me", "my-data", "dev", "/backup/shelf.json/")
        api.enqueueFile(null)
        api.enqueuePut(GitHubPutResult("c", "f", jsonSize))

        runBlocking { repository.upload(json) }

        val call = api.getFileCalls.single()
        assertEquals("me", call.owner)
        assertEquals("my-data", call.repo)
        assertEquals("dev", call.branch)
        assertEquals("backup/shelf.json", call.path)
    }

    // ---------- 下载 ----------

    @Test
    fun downloadReturnsTextAndRecordsState() {
        api.enqueueFile(remoteFile("abc"))

        val result = runBlocking { repository.download() }

        assertTrue(result.isSuccess)
        assertEquals(json, result.valueOrNull())
        assertEquals("novelvault/bookshelf.json", api.getFileCalls.single().path)

        val state = repository.lastSync()!!
        assertTrue(state.success)
        assertEquals(now, state.lastSyncAtMillis)
        assertEquals(jsonSize, state.sizeBytes)
        assertTrue(state.message.contains("下载"))
    }

    @Test
    fun downloadReturnsNotUploadedInsteadOfThrowing() {
        api.enqueueFile(null)

        // 不抛异常：404 是「尚未上传」这一可预期状态。
        val result = runBlocking { repository.download() }

        assertTrue(result.isFailure)
        val error = result.errorOrNull()!!
        assertEquals(SyncErrorKind.NOT_UPLOADED, error.kind)
        assertTrue(error.message.contains("尚未上传"))

        val state = repository.lastSync()!!
        assertFalse(state.success)
        assertEquals(0, state.sizeBytes)
        assertTrue(state.message.contains("尚未上传"))
    }

    @Test
    fun downloadRejectsCorruptedBase64Payload() {
        api.enqueueFile(
            GitHubFile(
                path = "novelvault/bookshelf.json",
                sha = "abc",
                sizeBytes = 10,
                base64Content = "%%%not-base64%%%",
            ),
        )

        val result = runBlocking { repository.download() }

        assertEquals(SyncErrorKind.PARSE, result.errorOrNull()!!.kind)
    }

    @Test
    fun forbiddenDownloadIsReported() {
        api.enqueueFile(Result.failure(SyncForbiddenException()))

        val result = runBlocking { repository.download() }

        assertEquals(SyncErrorKind.FORBIDDEN, result.errorOrNull()!!.kind)
        assertFalse(repository.lastSync()!!.success)
    }

    // ---------- 测试连接 ----------

    @Test
    fun testConnectionReturnsRepoInfo() {
        api.enqueueRepo(GitHubRepo("example-user/novelvault-data", private = true, defaultBranch = "main"))

        val result = runBlocking { repository.testConnection() }

        assertTrue(result.isSuccess)
        val connection = result.valueOrNull()!!
        assertEquals("example-user/novelvault-data", connection.repoFullName)
        assertTrue(connection.private)
        assertEquals("main", connection.defaultBranch)
        assertEquals(listOf("example-user" to "novelvault-data"), api.getRepoCalls)
        assertNull("探活不应写 lastSync", repository.lastSync())
    }

    @Test
    fun testConnectionFailureIsReportedWithoutTouchingLastSync() {
        api.enqueueRepo(Result.failure(SyncForbiddenException()))

        val result = runBlocking { repository.testConnection() }

        assertEquals(SyncErrorKind.FORBIDDEN, result.errorOrNull()!!.kind)
        assertNull(repository.lastSync())
    }

    @Test
    fun testConnectionWithoutTokenFailsFast() {
        tokenStore.clearToken()

        val result = runBlocking { repository.testConnection() }

        assertEquals(SyncErrorKind.NOT_CONFIGURED, result.errorOrNull()!!.kind)
        assertTrue(api.getRepoCalls.isEmpty())
    }

    // ---------- lastSync ----------

    @Test
    fun lastSyncIsReadableFromAnotherRepositoryInstance() {
        api.enqueueFile(null)
        api.enqueuePut(GitHubPutResult("commit-5", "file-5", jsonSize))
        runBlocking { repository.upload(json) }

        val settingsPage = GitHubSyncRepository(api, settings, tokenStore, stateStore, clock)
        val state = settingsPage.lastSync()

        assertNotNull(state)
        assertEquals(now, state!!.lastSyncAtMillis)
        assertTrue(state.success)
        assertEquals(jsonSize, state.sizeBytes)
        assertTrue(state.message.contains("上传"))
    }

    @Test
    fun lastSyncIsNullBeforeAnySync() {
        assertNull(repository.lastSync())
    }
}
