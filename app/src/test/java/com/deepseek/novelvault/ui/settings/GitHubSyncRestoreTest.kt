package com.deepseek.novelvault.ui.settings

import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.backup.BackupApp
import com.deepseek.novelvault.data.backup.BackupDocument
import com.deepseek.novelvault.data.backup.BackupGateway
import com.deepseek.novelvault.data.backup.BackupJson
import com.deepseek.novelvault.data.backup.BackupManager
import com.deepseek.novelvault.data.backup.BackupNovel
import com.deepseek.novelvault.data.backup.BackupSource
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.sync.FakeHttpTransport
import com.deepseek.novelvault.data.sync.GitHubBase64
import com.deepseek.novelvault.data.sync.GitHubSyncRepository
import com.deepseek.novelvault.data.sync.InMemorySyncStore
import com.deepseek.novelvault.data.sync.OkHttpGitHubApi
import com.deepseek.novelvault.data.sync.PreferencesSyncSettings
import com.deepseek.novelvault.data.sync.PreferencesSyncStateStore
import com.deepseek.novelvault.data.sync.SyncErrorKind
import com.deepseek.novelvault.data.sync.TokenStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「从 GitHub 恢复」的端到端编排测试（假服务器 + 假网关，不碰真实网络/Room）：
 * 404 → NOT_UPLOADED 空态；200 → 解析并产出 BackupPreview（交给既有导入对话框）；
 * 内容损坏 → PARSE 错误且不返回预览。
 */
class GitHubSyncRestoreTest {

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

    /** preview 只读 sources()；其它写方法在本用例中不应被调用。 */
    private class PreviewGateway : BackupGateway {
        override suspend fun <T> transaction(block: suspend () -> T): T = block()
        override suspend fun sources(): List<SourceEntity> = emptyList()
        override suspend fun tags(): List<TagEntity> = emptyList()
        override suspend fun novels(): List<NovelEntity> = emptyList()
        override suspend fun allTagNamesForExport() = emptyList<com.deepseek.novelvault.data.db.NovelTagName>()
        override suspend fun sourceByName(name: String): SourceEntity? = null
        override suspend fun insertSource(source: SourceEntity): Long = 0L
        override suspend fun maxSortOrder(): Int = 0
        override suspend fun tagByName(name: String): TagEntity? = null
        override suspend fun insertTag(tag: TagEntity): Long = 0L
        override suspend fun novelByDedup(
            titleNorm: String,
            authorNorm: String,
            sourceId: Long,
        ): NovelEntity? = null
        override suspend fun insertNovel(novel: NovelEntity): Long = 0L
        override suspend fun updateNovel(novel: NovelEntity) = Unit
        override suspend fun replaceTags(novelId: Long, tagIds: List<Long>) = Unit
    }

    private fun document(): BackupDocument = BackupDocument(
        schemaVersion = BackupJson.SCHEMA_VERSION,
        exportedAt = 1_000L,
        app = BackupApp(),
        sources = listOf(BackupSource("起点中文网", "qidian", 10, true)),
        tags = emptyList(),
        novels = listOf(
            BackupNovel(
                title = "宗门风云录",
                author = "夜南听风",
                sourceName = "起点中文网",
                status = NovelStatus.SERIALIZING,
                wordCount = 1_200_000,
                coverUrl = null,
                introOfficial = "少年在宗门废墟中醒来",
                introCustom = null,
                rating = 9.0,
                review = "宗门线写得最好",
                tags = emptyList(),
                sourceBookId = null,
                sourceUrl = null,
                manualEntry = false,
                createdAt = 1_000L,
                updatedAt = 1_000L,
                lastReadAt = null,
                finishedAt = null,
            ),
        ),
    )

    private fun viewModel(transport: FakeHttpTransport): GitHubSyncViewModel {
        val store = InMemorySyncStore()
        val tokens = FakeTokenStore()
        val api = OkHttpGitHubApi(transport, { tokens.readToken() })
        val repo = GitHubSyncRepository(
            api = api,
            settings = PreferencesSyncSettings(store).apply { updateRepoTarget("example-user/novelvault-data") },
            tokenStore = tokens,
            stateStore = PreferencesSyncStateStore(store),
            clock = Clock { 1_767_000_000_000L },
        )
        val backupManager = BackupManager(PreviewGateway(), Clock { 1_767_000_000_000L })
        return GitHubSyncViewModel(repo, tokens, PreferencesSyncStateStore(store), backupManager, Clock { 1L })
    }

    @Test
    fun `远端 404 时给出尚未上传空态而不是错误`() = runBlocking {
        val transport = FakeHttpTransport().enqueue(404, null)
        val outcome = viewModel(transport).restore()
        assertTrue(outcome is RestoreOutcome.Message)
        assertEquals(
            GitHubSyncFeedback.NotUploaded,
            (outcome as RestoreOutcome.Message).feedback,
        )
    }

    @Test
    fun `远端有备份时返回解析后的预览`() = runBlocking {
        val json = BackupJson.export(document())
        val body = """{"path":"novelvault/bookshelf.json","sha":"abc","size":""" + json.length +
            ""","encoding":"base64","content":""" + '"' + GitHubBase64.encode(json) + '"' + """}"""
        val transport = FakeHttpTransport().enqueue(200, body)
        val outcome = viewModel(transport).restore()
        assertTrue(outcome is RestoreOutcome.Ready)
        val ready = outcome as RestoreOutcome.Ready
        assertEquals(1, ready.document.novels.size)
        assertEquals(1, ready.preview.validCount)
        assertEquals(0, ready.preview.conflictCount)
        assertEquals(0, ready.preview.invalidCount)
        assertEquals(
            "GitHub · example-user/novelvault-data:novelvault/bookshelf.json",
            ready.sourceLabel,
        )
    }

    @Test
    fun `远端内容不是合法备份时报解析错误且不返回预览`() = runBlocking {
        val transport = FakeHttpTransport().enqueue(
            200,
            """{"path":"novelvault/bookshelf.json","sha":"abc","size":3,"encoding":"base64","content":""" +
                '"' + GitHubBase64.encode("not json") + '"' + """}""",
        )
        val outcome = viewModel(transport).restore()
        assertTrue(outcome is RestoreOutcome.Message)
        val feedback = (outcome as RestoreOutcome.Message).feedback
        assertTrue(feedback is GitHubSyncFeedback.Failed)
        assertEquals(
            SyncErrorKind.PARSE,
            (feedback as GitHubSyncFeedback.Failed).error.kind,
        )
    }
}
