package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.cover.CoverFileStore
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelSaveResult
import com.deepseek.novelvault.data.model.NovelStatus
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RepositoryTest {

    private val novelDao = FakeNovelDao()
    private val sourceDao = FakeSourceDao()
    private val tagDao = FakeTagDao()
    private val novelTagDao = FakeNovelTagDao()
    private val events = mutableListOf<String>()
    private val transactions = RecordingTransactionRunner(events)
    private val covers = RecordingCoverFileStore(events)
    private val clock = FakeClock(1_000L)

    private fun repository() = NovelRepository(
        novelDao = novelDao,
        novelTagDao = novelTagDao,
        tagDao = tagDao,
        sourceDao = sourceDao,
        transactionRunner = transactions,
        clock = clock,
        coverFileStore = covers,
    )

    private fun seedSource(id: Long = 1L): SourceEntity =
        SourceEntity(id = id, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true)
            .also { sourceDao.sources[id] = it }

    private fun draft(
        title: String = "剑来",
        author: String? = "烽火戏诸侯",
        sourceId: Long = 1L,
        tags: List<String> = emptyList(),
    ) = NovelDraft(title = title, author = author, sourceId = sourceId, tags = tags)

    @Test
    fun sharedCoverSurvivesUntilLastBookIsDeleted() = runBlocking {
        val repo = repository()
        for (id in 1L..2L) {
            novelDao.novels[id] = NovelEntity(
                id = id, title = "书$id", titleNorm = "书$id", sourceId = 1L,
                coverFile = "shared.jpg", createdAt = 1L, updatedAt = 1L,
            )
        }
        repo.delete(listOf(1L))
        assertTrue(covers.deleted.isEmpty())
        repo.delete(listOf(2L))
        assertEquals(listOf("shared.jpg"), covers.deleted)
    }

    @Test
    fun editingOnlyDropsLocalCoverWhenUrlChanges() = runBlocking {
        seedSource()
        val repo = repository()
        val original = draft().copy(coverUrl = "https://example.com/a.jpg")
        repo.create(original)
        novelDao.novels[1L] = novelDao.byId(1L)!!.copy(coverFile = "old.jpg")
        repo.update(1L, original.copy(rating = 5.0))
        assertEquals("old.jpg", novelDao.byId(1L)!!.coverFile)
        repo.update(1L, original.copy(coverUrl = "https://example.com/b.jpg"))
        assertEquals(null, novelDao.byId(1L)!!.coverFile)
    }

    @Test
    fun createNormalizesAndFillsTimestamps() = runBlocking {
        seedSource()
        val result = repository().create(draft(title = "  剑来 ", author = " 烽火戏诸侯 ", tags = listOf(" 仙侠 ", "#仙侠")))

        assertTrue(result is NovelSaveResult.Saved)
        val entity = novelDao.byId(1L)!!
        assertEquals("剑来", entity.title)
        assertEquals("剑来", entity.titleNorm)
        assertEquals("烽火戏诸侯", entity.author)
        assertEquals("烽火戏诸侯", entity.authorNorm)
        assertEquals(NovelStatus.SERIALIZING.dbValue, entity.status)
        assertEquals(1_000L, entity.createdAt)
        assertEquals(1_000L, entity.updatedAt)
        assertEquals(1_000L, entity.lastReadAt)
        assertTrue(entity.manualEntry)
        assertEquals(1, transactions.runs)
        assertEquals(1, novelTagDao.links.size)
        assertEquals(1, tagDao.tags.size)
    }

    @Test
    fun createRejectsBlankTitleWithoutWriting() = runBlocking {
        seedSource()
        val result = repository().create(draft(title = "   "))

        assertTrue(result is NovelSaveResult.Invalid)
        assertEquals(0, novelDao.insertCalls)
        assertEquals(0, transactions.runs)
    }

    @Test
    fun createRejectsMissingSource() = runBlocking {
        val result = repository().create(draft(sourceId = 99L))
        assertTrue(result is NovelSaveResult.Invalid)
        assertTrue((result as NovelSaveResult.Invalid).issues.any { it.code == "V-08" })
        assertEquals(0, novelDao.insertCalls)
    }

    @Test
    fun createReportsDuplicateWithExistingId() = runBlocking {
        seedSource()
        val repo = repository()
        repo.create(draft())
        val duplicate = repo.create(draft(title = " 剑来 "))

        assertTrue(duplicate is NovelSaveResult.Duplicate)
        assertEquals(1L, (duplicate as NovelSaveResult.Duplicate).existingId)
        assertEquals(1, novelDao.insertCalls)
    }

    @Test
    fun updateKeepsCreatedAtAndRefreshesUpdatedAndLastRead() = runBlocking {
        seedSource()
        val repo = repository()
        repo.create(draft())
        clock.now = 2_000L

        val result = repo.update(1L, draft(title = "剑来（修订）"))
        assertTrue(result is NovelSaveResult.Saved)

        val entity = novelDao.byId(1L)!!
        assertEquals("剑来（修订）", entity.title)
        assertEquals(1_000L, entity.createdAt)
        assertEquals(2_000L, entity.updatedAt)
        assertEquals(2_000L, entity.lastReadAt)
    }

    @Test
    fun updateReplacesTags() = runBlocking {
        seedSource()
        val repo = repository()
        repo.create(draft(tags = listOf("仙侠", "修真")))
        assertEquals(2, tagDao.tags.size)

        repo.update(1L, draft(tags = listOf("都市")))
        assertEquals(3, tagDao.tags.size)
        assertEquals(1, novelTagDao.countForNovel(1L))
    }

    @Test
    fun updateReportsDuplicateOfAnotherNovel() = runBlocking {
        seedSource()
        val repo = repository()
        repo.create(draft(title = "书一", author = "作者一"))
        repo.create(draft(title = "书二", author = "作者二"))

        val result = repo.update(2L, draft(title = "书一", author = "作者一"))
        assertTrue(result is NovelSaveResult.Duplicate)
        assertEquals(1L, (result as NovelSaveResult.Duplicate).existingId)
    }

    @Test
    fun updateMissingNovelThrows() = runBlocking {
        seedSource()
        try {
            repository().update(42L, draft())
            fail("应当抛出 NovelNotFoundException")
        } catch (expected: NovelNotFoundException) {
            assertEquals(42L, expected.novelId)
        }
    }

    @Test
    fun markReadOnlyRefreshesLastReadAt() = runBlocking {
        seedSource()
        val repo = repository()
        repo.create(draft())
        clock.now = 9_000L

        repo.markRead(1L)
        val entity = novelDao.byId(1L)!!
        assertEquals(9_000L, entity.lastReadAt)
        assertEquals(1_000L, entity.updatedAt)
    }

    @Test
    fun deleteRemovesCoverFilesAfterTransactionCommit() = runBlocking {
        seedSource()
        novelDao.novels[1L] = NovelEntity(
            id = 1L,
            title = "剑来",
            titleNorm = "剑来",
            author = "烽火",
            authorNorm = "烽火",
            sourceId = 1L,
            coverFile = "cover-1.jpg",
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )

        val deleted = repository().delete(listOf(1L))
        assertEquals(1, deleted)
        assertEquals(listOf("cover-1.jpg"), covers.deleted)
        assertEquals(
            listOf("transaction:start", "transaction:end", "cover:cover-1.jpg"),
            events,
        )
        assertFalse(novelDao.novels.containsKey(1L))
    }

    /**
     * L4：事务提交后的封面删除必须走注入的 IO dispatcher（不在调用线程/主线程执行）。
     * 200 本一次性删除，断言全部 200 次 delete 都发生在注入的单线程 dispatcher 上。
     */
    @Test
    fun deleteRunsCoverDeletionOnInjectedIoDispatcher() {
        val caller = Thread.currentThread().name
        val coverThreads = mutableListOf<String>()
        val store = object : CoverFileStore {
            override fun fileNameFor(url: String): String = "cover.jpg"

            override fun delete(fileName: String): Boolean {
                coverThreads += Thread.currentThread().name
                return true
            }
        }
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "cover-io") }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            seedSource()
            for (index in 1..200) {
                novelDao.novels[index.toLong()] = NovelEntity(
                    id = index.toLong(),
                    title = "测试书 " + index,
                    titleNorm = "测试书" + index,
                    sourceId = 1L,
                    coverFile = "cover-" + index + ".jpg",
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                )
            }
            val repo = NovelRepository(
                novelDao = novelDao,
                novelTagDao = novelTagDao,
                tagDao = tagDao,
                sourceDao = sourceDao,
                transactionRunner = transactions,
                clock = clock,
                coverFileStore = store,
                ioDispatcher = dispatcher,
            )

            val deleted = runBlocking { repo.delete((1L..200L).toList()) }

            assertEquals(200, deleted)
            assertEquals(200, coverThreads.size)
            assertTrue("封面删除必须全部在 cover-io 上执行，实际 " + coverThreads.toSet(),
                coverThreads.all { it.startsWith("cover-io") })
            assertTrue("封面删除不能回到调用线程 " + caller, coverThreads.none { it == caller })
        } finally {
            dispatcher.close()
            executor.shutdown()
        }
    }

    @Test
    fun sourceCreateTrimsNameAndAppendsSortOrder() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "起点中文网", siteKey = "qidian", sortOrder = 10, builtIn = true)
        val repo = SourceRepository(sourceDao, novelDao, transactions)

        val id = repo.create("  自定义站 " , siteKey = " ", sortOrder = null)
        val created = sourceDao.byId(id)!!
        assertEquals("自定义站", created.name)
        assertEquals(null, created.siteKey)
        assertEquals(20, created.sortOrder)
        assertFalse(created.builtIn)
    }

    @Test
    fun sourceCreateRejectsDuplicateAndUnknownSiteKey() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true)
        val repo = SourceRepository(sourceDao, novelDao, transactions)

        try {
            repo.create("番茄小说")
            fail("重名来源应被拒绝")
        } catch (expected: DuplicateSourceNameException) {
            assertEquals("番茄小说", expected.name)
        }

        try {
            repo.create("新站", siteKey = "unknown")
            fail("未知抓取器应被拒绝")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
    }

    @Test
    fun builtInSourceCannotBeDeleted() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "起点中文网", siteKey = "qidian", sortOrder = 10, builtIn = true)
        try {
            SourceRepository(sourceDao, novelDao, transactions).delete(1L)
            fail("预置来源不可删除")
        } catch (expected: BuiltInSourceNotDeletableException) {
            assertEquals(1L, expected.sourceId)
        }
    }

    @Test
    fun deletingSourceWithBooksRequiresMigration() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "自定义", siteKey = null, sortOrder = 20, builtIn = false)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "其它", siteKey = null, sortOrder = 999, builtIn = true)
        novelDao.novels[7L] = NovelEntity(
            id = 7L, title = "剑来", titleNorm = "剑来", authorNorm = "",
            sourceId = 1L, createdAt = 1L, updatedAt = 1L,
        )
        val repo = SourceRepository(sourceDao, novelDao, transactions)

        try {
            repo.delete(1L)
            fail("有书且未指定迁移目标时应拒绝")
        } catch (expected: SourceInUseException) {
            assertEquals(1, expected.bookCount)
        }

        repo.delete(1L, migrateToSourceId = 2L)
        assertEquals(2L, novelDao.novels[7L]!!.sourceId)
        assertFalse(sourceDao.sources.containsKey(1L))
        assertEquals(1, transactions.runs)
    }

    @Test
    fun tagMergeMovesLinksAndDeletesSourceTagInTransaction() = runBlocking {
        tagDao.tags[1L] = TagEntity(id = 1L, name = "仙侠", createdAt = 1L)
        tagDao.tags[2L] = TagEntity(id = 2L, name = "修真", createdAt = 1L)
        tagDao.links += 1L to 1L
        tagDao.links += 2L to 1L
        tagDao.links += 1L to 2L

        TagRepository(tagDao, transactions).merge(1L, 2L)

        assertEquals(1, transactions.runs)
        assertEquals(1, tagDao.moveCalls)
        assertFalse(tagDao.tags.containsKey(1L))
        assertEquals(setOf(1L to 2L, 2L to 2L), tagDao.links)
    }

    @Test
    fun tagRenameRejectsDuplicateAndBlank() = runBlocking {
        tagDao.tags[1L] = TagEntity(id = 1L, name = "仙侠", createdAt = 1L)
        tagDao.tags[2L] = TagEntity(id = 2L, name = "修真", createdAt = 1L)
        val repo = TagRepository(tagDao, transactions)

        try {
            repo.rename(1L, "修真")
            fail("重名标签应被拒绝")
        } catch (expected: DuplicateTagNameException) {
            assertEquals("修真", expected.name)
        }

        try {
            repo.rename(1L, "   ")
            fail("空标签名应被拒绝")
        } catch (expected: TagValidationException) {
            assertTrue(expected.issues.any { it.code == "V-09" })
        }

        repo.rename(1L, " #修仙 ")
        assertEquals("修仙", tagDao.tags[1L]!!.name)
    }
}
