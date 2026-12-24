package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.core.text.NovelValidator
import com.deepseek.novelvault.core.text.TextNormalizer
import com.deepseek.novelvault.core.text.hasBlocking
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelStatus
import java.io.File
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 导出/导入引擎（docs/02 §5、docs/04 §7）。不含 UI，文件以 [File] 传入。
 *
 * 导入全程在 [BackupGateway.transaction] 内执行：任一本书非法或写入失败都会抛出
 * [BackupImportException]（带 1-based 行号），事务回滚，不产生半截数据。
 */
@Singleton
class BackupManager @Inject constructor(
    private val gateway: BackupGateway,
    private val clock: Clock,
) {

    // ---------- 导出 ----------

    // 只在同一个数据库快照中读取，JSON/CSV 编码和文件写入在事务外完成。
    suspend fun exportDocument(): BackupDocument = gateway.transaction {
        val sources = gateway.sources().sortedWith(compareBy({ it.sortOrder }, { it.id }))
        val sourceNames = sources.associate { it.id to it.name }
        val tagsByNovel = gateway.allTagNamesForExport().groupBy({ it.novelId }, { it.tagName })
        val novels = gateway.novels().map { entity ->
            entity.toBackupNovel(
                sourceName = sourceNames[entity.sourceId].orEmpty(),
                tags = tagsByNovel[entity.id].orEmpty(),
            )
        }
        val tags = gateway.tags().map { BackupTag(it.name) }.sortedBy { it.name }
        BackupDocument(
            schemaVersion = BackupJson.SCHEMA_VERSION,
            exportedAt = clock.nowMillis(),
            app = BackupApp(BackupJson.APP_NAME, com.deepseek.novelvault.BuildConfig.VERSION_NAME),
            sources = sources.map { BackupSource(it.name, it.siteKey, it.sortOrder, it.builtIn) },
            tags = tags,
            novels = novels,
        )
    }

    fun exportJson(document: BackupDocument): String = BackupJson.export(document)

    suspend fun exportJson(): String = exportJson(exportDocument())

    suspend fun exportJsonTo(file: File): BackupDocument {
        val document = exportDocument()
        writeText(file, exportJson(document))
        return document
    }

    fun exportCsv(document: BackupDocument, zone: ZoneId = ZoneId.systemDefault()): String =
        BackupCsvExporter.export(document.novels, zone)

    suspend fun exportCsv(zone: ZoneId = ZoneId.systemDefault()): String =
        exportCsv(exportDocument(), zone)

    suspend fun exportCsvTo(file: File, zone: ZoneId = ZoneId.systemDefault()) {
        writeText(file, exportCsv(zone))
    }

    // ---------- 解析 / 预览 ----------

    fun parseJson(text: String): BackupDocument = BackupJson.parse(text)

    fun readJson(file: File): BackupDocument = parseJson(file.readText(Charsets.UTF_8))

    suspend fun preview(document: BackupDocument): BackupPreview {
        val issues = mutableListOf<BackupIssue>()
        var valid = 0
        var conflict = 0
        var invalid = 0
        val sourcesByName = gateway.sources().associateBy { it.name }

        document.novels.forEachIndexed { index, novel ->
            val row = index + 1
            val title = novel.title.trim()
            val sourceName = novel.sourceName.trim()
            when {
                title.isEmpty() -> {
                    invalid += 1
                    issues += BackupIssue(row, "书名不能为空")
                }
                sourceName.isEmpty() -> {
                    invalid += 1
                    issues += BackupIssue(row, "来源不能为空")
                }
                else -> {
                    val source = sourcesByName[sourceName]
                    val existing = source?.let {
                        gateway.novelByDedup(
                            TextNormalizer.normalizeTitle(title),
                            TextNormalizer.normalizeAuthor(novel.author),
                            it.id,
                        )
                    }
                    if (existing != null) conflict += 1 else valid += 1
                }
            }
        }
        return BackupPreview(validCount = valid, conflictCount = conflict, invalidCount = invalid, issues = issues)
    }

    // ---------- 导入 ----------

    suspend fun importJson(text: String, strategy: ImportStrategy): ImportResult =
        import(parseJson(text), strategy)

    suspend fun importJsonFrom(file: File, strategy: ImportStrategy): ImportResult =
        import(readJson(file), strategy)

    suspend fun import(document: BackupDocument, strategy: ImportStrategy): ImportResult =
        gateway.transaction {
            val now = clock.nowMillis()
            val sourceIds = LinkedHashMap<String, Long>()
            val tagIds = LinkedHashMap<String, Long>()
            var sourcesCreated = 0
            var tagsCreated = 0

            for (source in document.sources) {
                val name = source.name.trim()
                if (name.isEmpty()) throw BackupParseException("备份中存在空来源名")
                if (sourceIds.containsKey(name)) continue
                val existing = gateway.sourceByName(name)
                sourceIds[name] = if (existing != null) {
                    existing.id
                } else {
                    sourcesCreated += 1
                    gateway.insertSource(
                        SourceEntity(
                            name = name,
                            siteKey = source.siteKey,
                            sortOrder = source.sortOrder,
                            builtIn = source.builtIn,
                        ),
                    )
                }
            }

            for (tag in document.tags) {
                ensureTag(tag.name, tagIds, now) { tagsCreated += 1 }
            }

            var created = 0
            var updated = 0
            var skipped = 0

            document.novels.forEachIndexed { index, novel ->
                val row = index + 1

                val title = NovelValidator.title(novel.title)
                if (title.issues.hasBlocking) throw BackupImportException(row, "书名不能为空")
                val author = NovelValidator.author(novel.author)
                val wordCount = NovelValidator.wordCount(novel.wordCount)
                if (wordCount.issues.hasBlocking) throw BackupImportException(row, "字数越界")
                val rating = NovelValidator.rating(novel.rating)
                val review = NovelValidator.review(novel.review).value
                val introOfficial = NovelValidator.intro(novel.introOfficial).value
                val introCustom = NovelValidator.intro(novel.introCustom).value
                val coverUrl = NovelValidator.coverUrl(novel.coverUrl).value
                val sourceUrl = NovelValidator.coverUrl(novel.sourceUrl).value

                val sourceName = novel.sourceName.trim()
                if (sourceName.isEmpty()) throw BackupImportException(row, "来源不能为空")
                val sourceId = sourceIds[sourceName] ?: run {
                    sourcesCreated += 1
                    gateway.insertSource(
                        SourceEntity(
                            name = sourceName,
                            siteKey = null,
                            sortOrder = gateway.maxSortOrder() + 10,
                            builtIn = false,
                        ),
                    ).also { sourceIds[sourceName] = it }
                }

                val titleNorm = TextNormalizer.normalizeTitle(title.value)
                val authorNorm = TextNormalizer.normalizeAuthor(author.value)
                val resolvedTagIds = novel.tags.map { rawTag ->
                    val sanitized = NovelValidator.tagName(rawTag)
                    if (sanitized.issues.hasBlocking) throw BackupImportException(row, "标签名非法：" + rawTag)
                    ensureTag(sanitized.value, tagIds, now) { tagsCreated += 1 }
                }.distinct()

                val existing = gateway.novelByDedup(titleNorm, authorNorm, sourceId)
                if (strategy == ImportStrategy.SKIP && existing != null) {
                    skipped += 1
                    return@forEachIndexed
                }
                if (strategy == ImportStrategy.OVERWRITE && existing != null) {
                    gateway.updateNovel(
                        buildEntity(
                            id = existing.id,
                            title = title.value,
                            titleNorm = titleNorm,
                            author = author.value,
                            authorNorm = authorNorm,
                            sourceId = sourceId,
                            status = novel.status,
                            wordCount = wordCount.value,
                            coverFile = existing.coverFile.takeIf { existing.coverUrl == coverUrl },
                            coverUrl = coverUrl,
                            introOfficial = introOfficial,
                            introCustom = introCustom,
                            rating = rating.value,
                            review = review,
                            sourceBookId = novel.sourceBookId,
                            sourceUrl = sourceUrl,
                            manualEntry = novel.manualEntry,
                            createdAt = existing.createdAt,
                            updatedAt = novel.updatedAt,
                            lastReadAt = novel.lastReadAt,
                            finishedAt = novel.finishedAt,
                            reading = novel.reading,
                        ),
                    )
                    gateway.replaceTags(existing.id, resolvedTagIds)
                    updated += 1
                    return@forEachIndexed
                }

                val entity = buildEntity(
                    id = 0L,
                    title = title.value,
                    titleNorm = titleNorm,
                    author = author.value,
                    authorNorm = authorNorm,
                    sourceId = sourceId,
                    status = novel.status,
                    wordCount = wordCount.value,
                    coverFile = null,
                    coverUrl = coverUrl,
                    introOfficial = introOfficial,
                    introCustom = introCustom,
                    rating = rating.value,
                    review = review,
                    sourceBookId = novel.sourceBookId,
                    sourceUrl = sourceUrl,
                    manualEntry = novel.manualEntry,
                    createdAt = if (novel.createdAt > 0L) novel.createdAt else now,
                    updatedAt = if (novel.updatedAt > 0L) novel.updatedAt else now,
                    lastReadAt = novel.lastReadAt,
                    finishedAt = novel.finishedAt,
                    reading = novel.reading,
                )

                val newId = try {
                    gateway.insertNovel(entity)
                } catch (error: Exception) {
                    // CREATE_NEW 被唯一索引挡住时按 docs/02 §5.2 降级为跳过。
                    val duplicate = gateway.novelByDedup(titleNorm, authorNorm, sourceId)
                    if (duplicate != null) {
                        skipped += 1
                        return@forEachIndexed
                    }
                    throw BackupImportException(row, "写入失败：" + (error.message ?: error.javaClass.simpleName))
                }
                gateway.replaceTags(newId, resolvedTagIds)
                created += 1
            }

            ImportResult(
                created = created,
                updated = updated,
                skipped = skipped,
                invalid = 0,
                sourcesCreated = sourcesCreated,
                tagsCreated = tagsCreated,
            )
        }

    private suspend fun ensureTag(
        rawName: String,
        tagIds: MutableMap<String, Long>,
        now: Long,
        onCreated: () -> Unit,
    ): Long {
        val sanitized = NovelValidator.tagName(rawName)
        if (sanitized.issues.hasBlocking) throw BackupParseException("标签名非法：" + rawName)
        val name = sanitized.value
        tagIds[name]?.let { return it }
        gateway.tagByName(name)?.let { existing ->
            tagIds[name] = existing.id
            return existing.id
        }
        val id = gateway.insertTag(TagEntity(name = name, createdAt = now))
        if (id <= 0L) throw BackupParseException("标签写入失败：" + name)
        tagIds[name] = id
        onCreated()
        return id
    }

    private fun buildEntity(
        id: Long,
        title: String,
        titleNorm: String,
        author: String?,
        authorNorm: String,
        sourceId: Long,
        status: NovelStatus,
        wordCount: Int?,
        coverFile: String?,
        coverUrl: String?,
        introOfficial: String?,
        introCustom: String?,
        rating: Double?,
        review: String?,
        sourceBookId: String?,
        sourceUrl: String?,
        manualEntry: Boolean,
        createdAt: Long,
        updatedAt: Long,
        lastReadAt: Long?,
        finishedAt: Long?,
        reading: com.deepseek.novelvault.data.db.Reading,
    ): NovelEntity = NovelEntity(
        id = id,
        title = title,
        titleNorm = titleNorm,
        author = author,
        authorNorm = authorNorm,
        sourceId = sourceId,
        status = status.dbValue,
        wordCount = wordCount,
        coverFile = coverFile,
        coverUrl = coverUrl,
        introOfficial = introOfficial,
        introCustom = introCustom,
        rating = rating,
        review = review,
        sourceBookId = sourceBookId,
        sourceUrl = sourceUrl,
        manualEntry = manualEntry,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastReadAt = lastReadAt,
        finishedAt = finishedAt,
        reading = reading,
    )

    private fun NovelEntity.toBackupNovel(sourceName: String, tags: List<String>): BackupNovel = BackupNovel(
        title = title,
        author = author,
        sourceName = sourceName,
        status = NovelStatus.fromDb(status),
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
        reading = reading,
    )

    private fun writeText(file: File, text: String) {
        file.absoluteFile.parentFile?.mkdirs()
        file.writeText(text, Charsets.UTF_8)
    }
}
