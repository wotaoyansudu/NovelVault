package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.model.NovelStatus
import java.sql.Connection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

class BackupImportTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun prepare() {
            BackupTestData.prepareDriver()
        }
    }

    private lateinit var db: Connection
    private lateinit var gateway: JdbcBackupGateway
    private lateinit var manager: BackupManager
    private val clock = FixedClock()

    @Before
    fun setUp() {
        db = BackupTestData.openDatabase()
        gateway = JdbcBackupGateway(db)
        manager = BackupManager(gateway, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun seed(document: BackupDocument) = runBlocking { manager.import(document, ImportStrategy.SKIP) }

    @Test
    fun csvUsesOriginalSnapshotEvenIfLibraryChanges() = runBlocking {
        manager.import(BackupTestData.document(listOf(BackupTestData.novel("快照中的书"))), ImportStrategy.SKIP)
        val snapshot = manager.exportDocument()
        gateway.clearAll()
        assertTrue(manager.exportCsv(snapshot).contains("快照中的书"))
        assertEquals(1, gateway.exportTagQueries)
    }

    @Test
    fun exportReadsAllTagsOnceAndPreservesOrderAndUntaggedBooks() = runBlocking {
        val books = (1..401).map { i ->
            BackupTestData.novel("书$i", tags = if (i % 2 == 0) emptyList() else listOf("Z", "A"))
        }
        manager.import(BackupTestData.document(books), ImportStrategy.SKIP)
        val result = manager.exportDocument()
        assertEquals(1, gateway.exportTagQueries)
        assertEquals(books.associate { it.title to it.tags.sorted() }, result.novels.associate { it.title to it.tags })
        assertEquals(com.deepseek.novelvault.BuildConfig.VERSION_NAME, result.app.versionName)
    }

    @Test
    fun readingMetadataRoundTrip() = runBlocking {
        val reading = com.deepseek.novelvault.data.db.Reading(5, 123, 500, true, "节奏")
        val book = BackupTestData.novel("进度").copy(reading = reading)
        manager.import(BackupTestData.document(listOf(book)), ImportStrategy.SKIP)
        val parsed = manager.parseJson(manager.exportJson())
        assertEquals(reading, parsed.novels.single().reading)
        gateway.clearAll()
        manager.import(parsed, ImportStrategy.SKIP)
        assertEquals(reading, gateway.novels().single().reading)
    }

    @Test
    fun roundTripKeepsAllFieldsForTwentyNovels() = runBlocking {
        val sources = listOf(
            BackupTestData.source("起点中文网", "qidian", 10, true),
            BackupTestData.source("番茄小说", "fanqie", 20, true),
            BackupTestData.source("刺猬猫", "ciweimao", 30, true),
        )
        val tagNames = listOf("仙侠", "系统流", "都市")
        val novels = (1..20).map { i ->
            BackupTestData.novel(
                title = "书" + i.toString().padStart(2, '0'),
                author = if (i % 2 == 0) "作者" + i else null,
                sourceName = sources[(i - 1) % sources.size].name,
                status = if (i % 2 == 0) NovelStatus.COMPLETED else NovelStatus.SERIALIZING,
                wordCount = if (i % 5 == 0) null else i * 12_345,
                coverUrl = if (i % 3 == 0) "https://example.com/cover/" + i + ".jpg" else null,
                introOfficial = "官方简介" + i,
                introCustom = if (i % 4 == 0) "自定义简介" + i else null,
                rating = if (i % 4 == 0) null else (i % 21) * 0.5,
                review = if (i % 6 == 0) "评价" + i + "\n第二行" else "评价" + i,
                tags = listOf(tagNames[i % tagNames.size]) + if (i % 2 == 0) listOf(tagNames[(i + 1) % tagNames.size]) else emptyList(),
                sourceBookId = if (i % 2 == 0) "book" + i else null,
                sourceUrl = if (i % 2 == 0) "https://example.com/book/" + i else null,
                manualEntry = i % 5 == 0,
                createdAt = 1_000L + i,
                updatedAt = 2_000L + i,
                lastReadAt = if (i % 3 == 0) 3_000L + i else null,
                finishedAt = if (i % 2 == 0) 4_000L + i else null,
            )
        }
        val original = BackupTestData.document(
            novels = novels,
            sources = sources,
            tags = tagNames.map { BackupTag(it) },
        )

        val firstImport = manager.import(original, ImportStrategy.SKIP)
        assertEquals(20, firstImport.created)
        assertEquals(3, firstImport.sourcesCreated)

        val exportedJson = manager.exportJson()
        val parsed = manager.parseJson(exportedJson)
        assertEquals(20, parsed.novels.size)

        gateway.clearAll()
        val secondImport = manager.importJson(exportedJson, ImportStrategy.SKIP)
        assertEquals(20, secondImport.created)

        val after = manager.exportDocument()
        assertEquals(parsed.novels, after.novels)
        assertEquals(parsed.sources, after.sources)
        assertEquals(parsed.tags, after.tags)
    }

    @Test
    fun 本地导出清空导入三策略闭环() = runBlocking {
        val original = BackupTestData.document(
            novels = listOf(
                BackupTestData.novel("甲", author = "作者", rating = 8.0, tags = listOf("仙侠"), introOfficial = "第一段\n第二段"),
                BackupTestData.novel("乙", author = null, status = NovelStatus.UNKNOWN, tags = listOf("系统流")),
            ),
            tags = listOf(BackupTag("仙侠"), BackupTag("系统流")),
        )
        manager.import(original, ImportStrategy.SKIP)
        val exported = manager.exportJson()

        // 清空 → 导入 SKIP：两本新建
        gateway.clearAll()
        assertEquals(2, manager.importJson(exported, ImportStrategy.SKIP).created)

        // 再导入 SKIP：两本跳过
        val skipped = manager.importJson(exported, ImportStrategy.SKIP)
        assertEquals(0, skipped.created)
        assertEquals(2, skipped.skipped)

        // OVERWRITE：两本更新，id/createdAt 保持
        val before = gateway.novels().associate { it.title to it.id }
        val changed = BackupTestData.document(
            novels = listOf(
                BackupTestData.novel("甲", author = "作者", rating = 9.5, tags = listOf("仙侠")),
                BackupTestData.novel("乙", author = null, status = NovelStatus.UNKNOWN, tags = listOf("系统流")),
            ),
            tags = listOf(BackupTag("仙侠"), BackupTag("系统流")),
        )
        val overwritten = manager.import(changed, ImportStrategy.OVERWRITE)
        assertEquals(2, overwritten.updated)
        val after = gateway.novels().associate { it.title to it.id }
        assertEquals(before, after)
        assertEquals(9.5, gateway.novels().single { it.title == "甲" }.rating!!, 0.0001)

        // 清空 → CREATE_NEW：两本新建
        gateway.clearAll()
        assertEquals(2, manager.importJson(exported, ImportStrategy.CREATE_NEW).created)
        assertEquals("第一段\n第二段", gateway.novels().single { it.title == "甲" }.introOfficial)
    }

    @Test
    fun skipStrategyLeavesExistingNovelUntouched() = runBlocking {
        seed(BackupTestData.document(listOf(BackupTestData.novel("旧书", author = "作者", rating = 8.0, tags = listOf("旧"), createdAt = 1_000L, updatedAt = 1_000L))))

        val conflict = BackupTestData.document(
            listOf(BackupTestData.novel("旧书", author = "作者", rating = 9.0, review = "新", tags = listOf("新"), createdAt = 9_999L, updatedAt = 9_999L)),
        )
        val result = manager.import(conflict, ImportStrategy.SKIP)

        assertEquals(1, result.skipped)
        assertEquals(0, result.created)
        val row = gateway.novels().single()
        assertEquals(8.0, row.rating!!, 0.0001)
        assertEquals(1_000L, row.createdAt)
        assertEquals(listOf("旧"), gateway.tagsOf(row.id).map { it.name })
    }

    @Test
    fun overwriteKeepsIdAndCreatedAtButReplacesOtherFields() = runBlocking {
        seed(BackupTestData.document(listOf(BackupTestData.novel("旧书", author = "作者", rating = 8.0, tags = listOf("旧"), createdAt = 1_000L, updatedAt = 1_000L))))
        val originalId = gateway.novels().single().id

        val conflict = BackupTestData.document(
            listOf(BackupTestData.novel("旧书", author = "作者", rating = 9.5, review = "新评价", tags = listOf("新"), createdAt = 9_999L, updatedAt = 9_999L)),
        )
        val result = manager.import(conflict, ImportStrategy.OVERWRITE)

        assertEquals(1, result.updated)
        val row = gateway.novels().single()
        assertEquals(originalId, row.id)
        assertEquals(1_000L, row.createdAt)
        assertEquals(9_999L, row.updatedAt)
        assertEquals(9.5, row.rating!!, 0.0001)
        assertEquals("新评价", row.review)
        assertEquals(listOf("新"), gateway.tagsOf(row.id).map { it.name })
    }

    @Test
    fun createNewFallsBackToSkipOnUniqueConflict() = runBlocking {
        seed(BackupTestData.document(listOf(BackupTestData.novel("旧书", author = "作者"))))
        val conflict = BackupTestData.document(listOf(BackupTestData.novel("旧书", author = "作者", rating = 7.0)))

        val result = manager.import(conflict, ImportStrategy.CREATE_NEW)
        assertEquals(1, result.skipped)
        assertEquals(1, gateway.novels().size)
    }

    @Test
    fun createNewInsertsWhenNotConflicting() = runBlocking {
        seed(BackupTestData.document(listOf(BackupTestData.novel("同名书", author = "作者甲"))))
        val another = BackupTestData.document(listOf(BackupTestData.novel("同名书", author = "作者乙")))

        val result = manager.import(another, ImportStrategy.CREATE_NEW)
        assertEquals(1, result.created)
        assertEquals(2, gateway.novels().size)
    }

    @Test
    fun invalidNovelRollsBackWholeImportWithReadableRowNumber() = runBlocking {
        val document = BackupTestData.document(
            listOf(
                BackupTestData.novel("第一本"),
                BackupTestData.novel("   "),
            ),
        )
        try {
            manager.import(document, ImportStrategy.SKIP)
            org.junit.Assert.fail("非法数据应中断导入")
        } catch (expected: BackupImportException) {
            assertEquals(2, expected.novelIndex)
            assertTrue(expected.message.orEmpty().contains("第 2 本"))
        }
        assertEquals(0, gateway.novels().size)
        assertEquals(0, gateway.sources().size)
    }

    @Test
    fun previewCountsValidConflictAndInvalid() = runBlocking {
        seed(BackupTestData.document(listOf(BackupTestData.novel("旧书", author = "作者"))))
        val document = BackupTestData.document(
            listOf(
                BackupTestData.novel("旧书", author = "作者"),
                BackupTestData.novel("新书"),
                BackupTestData.novel("   "),
            ),
        )

        val preview = manager.preview(document)
        assertEquals(1, preview.validCount)
        assertEquals(1, preview.conflictCount)
        assertEquals(1, preview.invalidCount)
        assertEquals(1, preview.issues.size)
    }

    @Test
    fun `未知状态导入落库为2且导出再导入不丢`() = runBlocking {
        val original = BackupTestData.document(
            novels = listOf(
                BackupTestData.novel("飞卢未知书", sourceName = "飞卢", status = NovelStatus.UNKNOWN),
                BackupTestData.novel("起点连载书", status = NovelStatus.SERIALIZING),
            ),
            sources = listOf(
                BackupTestData.source("起点中文网", "qidian", 10, true),
                BackupTestData.source("飞卢", "faloo", 40, true),
            ),
        )

        manager.import(original, ImportStrategy.SKIP)

        val rows = gateway.novels().associateBy { it.title }
        assertEquals("未知状态必须落库 2", 2, rows.getValue("飞卢未知书").status)
        assertEquals(0, rows.getValue("起点连载书").status)

        val exportedJson = manager.exportJson()
        val parsed = manager.parseJson(exportedJson)
        assertEquals(NovelStatus.UNKNOWN, parsed.novels.single { it.title == "飞卢未知书" }.status)

        gateway.clearAll()
        manager.importJson(exportedJson, ImportStrategy.SKIP)
        assertEquals(2, gateway.novels().single { it.title == "飞卢未知书" }.status)
        assertEquals(0, gateway.novels().single { it.title == "起点连载书" }.status)
    }
}
