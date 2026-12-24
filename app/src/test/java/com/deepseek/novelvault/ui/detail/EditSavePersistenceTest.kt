package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.FakeClock
import com.deepseek.novelvault.data.repo.FakeNovelDao
import com.deepseek.novelvault.data.repo.FakeNovelTagDao
import com.deepseek.novelvault.data.repo.FakeSourceDao
import com.deepseek.novelvault.data.repo.FakeTagDao
import com.deepseek.novelvault.data.repo.NovelRepository
import com.deepseek.novelvault.data.repo.RecordingCoverFileStore
import com.deepseek.novelvault.data.repo.RecordingTransactionRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新建/编辑保存路径：同一份 NovelFormState + persistNovelForm 走 repository.create/update。
 * 覆盖验收「EditScreen 新建模式：保存即插入」与「created_at 不变、updated_at/last_read_at 刷新」。
 */
class EditSavePersistenceTest {

    private lateinit var novelDao: FakeNovelDao
    private lateinit var sourceDao: FakeSourceDao
    private lateinit var clock: FakeClock
    private lateinit var repository: NovelRepository

    private fun setUp() {
        novelDao = FakeNovelDao()
        sourceDao = FakeSourceDao().apply {
            sources[2L] = SourceEntity(id = 2L, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true)
        }
        clock = FakeClock(now = 2_000L)
        repository = NovelRepository(
            novelDao = novelDao,
            novelTagDao = FakeNovelTagDao(),
            tagDao = FakeTagDao(),
            sourceDao = sourceDao,
            transactionRunner = RecordingTransactionRunner(),
            clock = clock,
            coverFileStore = RecordingCoverFileStore(),
        )
    }

    @Test
    fun 新建模式保存即插入且字段口径正确() = runBlocking {
        setUp()
        val prefilled = NovelDraft(
            title = "新书预填",
            sourceId = 2L,
            author = "作者",
            status = NovelStatus.UNKNOWN,
            wordCount = 123_456,
            coverUrl = "https://example.com/c.jpg",
            introOfficial = "官方简介",
            sourceBookId = "book-1",
            sourceUrl = "https://example.com/book/1",
            manualEntry = false,
            tags = listOf("仙侠"),
        )
        val form = NovelFormState.fromDraft(prefilled, novelId = null)
        assertTrue(form.isCreateMode)

        val outcome = persistNovelForm(form, repository)

        assertTrue(outcome is EditSaveOutcome.Saved)
        val saved = outcome as EditSaveOutcome.Saved
        assertTrue(saved.created)
        assertEquals(1L, saved.id)
        val entity = novelDao.novels.getValue(1L)
        assertEquals("新书预填", entity.title)
        assertEquals("作者", entity.author)
        assertEquals(NovelStatus.UNKNOWN.dbValue, entity.status)
        assertEquals(123_456, entity.wordCount)
        assertEquals("官方简介", entity.introOfficial)
        assertNull("新建预填不写我的改写", entity.introCustom)
        assertEquals("book-1", entity.sourceBookId)
        assertEquals(2_000L, entity.createdAt)
        assertEquals(2_000L, entity.updatedAt)
        assertEquals(2_000L, entity.lastReadAt)
    }

    @Test
    fun 编辑保存保留createdAt并刷新updatedAndLastRead() = runBlocking {
        setUp()
        novelDao.novels[9L] = NovelEntity(
            id = 9L,
            title = "旧书名",
            titleNorm = "旧书名",
            author = "作者",
            authorNorm = "作者",
            sourceId = 2L,
            status = NovelStatus.SERIALIZING.dbValue,
            createdAt = 1_000L,
            updatedAt = 1_000L,
            lastReadAt = 1_000L,
        )
        clock.now = 5_000L
        val form = NovelFormState.fromEntity(novelDao.novels.getValue(9L), emptyList())
            .onTitleChange("新书名")
            .onStatusChange(NovelStatus.COMPLETED)
            .onReviewChange("改完的评价")

        val outcome = persistNovelForm(form, repository)

        assertTrue(outcome is EditSaveOutcome.Saved)
        val entity = novelDao.novels.getValue(9L)
        assertEquals("新书名", entity.title)
        assertEquals("新书名", entity.titleNorm)
        assertEquals(NovelStatus.COMPLETED.dbValue, entity.status)
        assertEquals("改完的评价", entity.review)
        assertEquals("created_at 不变", 1_000L, entity.createdAt)
        assertEquals("updated_at 刷新", 5_000L, entity.updatedAt)
        assertEquals("last_read_at 刷新", 5_000L, entity.lastReadAt)
    }

    @Test
    fun 新建重名返回Duplicate且不写入() = runBlocking {
        setUp()
        val first = NovelFormState.fromDraft(
            NovelDraft(title = "同名书", sourceId = 2L, author = "作者"),
        )
        persistNovelForm(first, repository)
        val second = NovelFormState.fromDraft(
            NovelDraft(title = "《同名书》", sourceId = 2L, author = " 作者 "),
        )
        val outcome = persistNovelForm(second, repository)
        assertTrue(outcome is EditSaveOutcome.Duplicate)
        assertEquals(1, novelDao.novels.size)
    }
}
