package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.core.time.Clock
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

class FixedClock(var now: Long = 1_000_000L) : Clock {
    override fun nowMillis(): Long = now
}

object BackupTestData {

    fun prepareDriver() {
        val temp = File("build/tmp/backup-sqlite").absoluteFile
        temp.mkdirs()
        System.setProperty("org.sqlite.tmpdir", temp.path)
        System.setProperty("java.io.tmpdir", temp.path)
        Class.forName("org.sqlite.JDBC")
    }

    fun openDatabase(): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        connection.createStatement().use { it.execute("PRAGMA foreign_keys = ON") }
        TestBackupSchema.create(connection)
        return connection
    }

    fun source(name: String, siteKey: String? = null, sortOrder: Int = 10, builtIn: Boolean = false): BackupSource =
        BackupSource(name = name, siteKey = siteKey, sortOrder = sortOrder, builtIn = builtIn)

    fun novel(
        title: String,
        author: String? = null,
        sourceName: String = "起点中文网",
        status: com.deepseek.novelvault.data.model.NovelStatus = com.deepseek.novelvault.data.model.NovelStatus.SERIALIZING,
        wordCount: Int? = null,
        coverUrl: String? = null,
        introOfficial: String? = null,
        introCustom: String? = null,
        rating: Double? = null,
        review: String? = null,
        tags: List<String> = emptyList(),
        sourceBookId: String? = null,
        sourceUrl: String? = null,
        manualEntry: Boolean = false,
        createdAt: Long = 1_000L,
        updatedAt: Long = 1_000L,
        lastReadAt: Long? = null,
        finishedAt: Long? = null,
    ): BackupNovel = BackupNovel(
        title = title,
        author = author,
        sourceName = sourceName,
        status = status,
        wordCount = wordCount,
        coverUrl = coverUrl,
        introOfficial = introOfficial,
        introCustom = introCustom,
        rating = rating,
        review = review,
        tags = tags,
        sourceBookId = sourceBookId,
        sourceUrl = sourceUrl,
        manualEntry = manualEntry,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastReadAt = lastReadAt,
        finishedAt = finishedAt,
    )

    fun document(
        novels: List<BackupNovel>,
        sources: List<BackupSource> = listOf(source("起点中文网", "qidian", 10, true)),
        tags: List<BackupTag> = emptyList(),
        schemaVersion: Int = BackupJson.SCHEMA_VERSION,
        exportedAt: Long = 2_000L,
    ): BackupDocument = BackupDocument(
        schemaVersion = schemaVersion,
        exportedAt = exportedAt,
        app = BackupApp(),
        sources = sources,
        tags = tags,
        novels = novels,
    )
}
