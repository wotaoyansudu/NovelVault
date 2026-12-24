package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.data.db.withReading
import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SimpleSQLiteQuery
import com.deepseek.novelvault.core.text.FieldIssue
import com.deepseek.novelvault.core.text.FieldResult
import com.deepseek.novelvault.core.text.IssueSeverity
import com.deepseek.novelvault.core.text.NovelValidator
import com.deepseek.novelvault.core.text.TextNormalizer
import com.deepseek.novelvault.core.text.hasBlocking
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.cover.CoverFileStore
import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.NovelTagDao
import com.deepseek.novelvault.data.db.NovelTagEntity
import com.deepseek.novelvault.data.db.SourceDao
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelSaveResult
import com.deepseek.novelvault.data.model.NovelStatus
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** 封面文件删除用的 IO 调度器限定符（m2-logic-regression L4）。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** 生产环境的 IO 调度器；单测直接给 [NovelRepository] 注入自己的 dispatcher 做断言。 */
@Module
@InstallIn(SingletonComponent::class)
object NovelRepositoryModule {
    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

/**
 * 小说仓库（docs/02 §2.5、docs/04 §2）。
 *
 * 规则：
 * - 所有写操作都在 [TransactionRunner] 事务内（书 + 标签关联）。
 * - created_at 只在 insert 写入；update 一定沿用 existing.createdAt。
 * - updated_at 每次写刷新；last_read_at 在新增与编辑保存时刷新（docs/04 §2 字段规则）。
 * - 删除封面文件在事务提交之后执行，失败只影响文件不影响数据。
 */
@Singleton
class NovelRepository @Inject constructor(
    private val novelDao: NovelDao,
    private val novelTagDao: NovelTagDao,
    private val tagDao: TagDao,
    private val sourceDao: SourceDao,
    private val transactionRunner: TransactionRunner,
    private val clock: Clock,
    private val coverFileStore: CoverFileStore,
    /** 事务提交后的封面删除必须离开主线程（L4：可注入，默认 Dispatchers.IO）。 */
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    fun observeAll(): Flow<List<NovelEntity>> = novelDao.all()

    /** 详情页实时观察单本：编辑保存后立即刷新，不必用 observeAll 整表过滤。 */
    fun observeById(id: Long): Flow<NovelEntity?> = novelDao.observeById(id)

    fun observeBySource(sourceId: Long, status: NovelStatus? = null): Flow<List<NovelEntity>> =
        novelDao.bySource(sourceId, status?.dbValue)

    fun observeRecentlyRead(limit: Int = 5): Flow<List<NovelEntity>> = novelDao.recentlyRead(limit)

    fun observeFiltered(
        filter: NovelFilter,
        sort: NovelSortKey = NovelSortKey.CREATED_DESC,
    ): Flow<List<NovelEntity>> {
        val clause = NovelQueryBuilder.selectSql(filter, sort)
        return novelDao.filter(SimpleSQLiteQuery(clause.sql, clause.args.toTypedArray()))
    }

    suspend fun filterOnce(
        filter: NovelFilter,
        sort: NovelSortKey = NovelSortKey.CREATED_DESC,
    ): List<NovelEntity> {
        val clause = NovelQueryBuilder.selectSql(filter, sort)
        return novelDao.filterOnce(SimpleSQLiteQuery(clause.sql, clause.args.toTypedArray()))
    }

    suspend fun count(filter: NovelFilter = NovelFilter()): Int {
        if (filter.isEmpty) return novelDao.count()
        val clause = NovelQueryBuilder.countSql(filter)
        return novelDao.count(SimpleSQLiteQuery(clause.sql, clause.args.toTypedArray()))
    }

    suspend fun byId(id: Long): NovelEntity? = novelDao.byId(id)

    suspend fun tagsOf(novelId: Long): List<TagEntity> = novelTagDao.tagsForNovel(novelId)

    /**
     * 批量标签聚合（F4）：给定书籍 id 集合，一次返回 Map<novelId, List<tagName>>。
     *
     * - 结果按 [TAG_QUERY_BATCH_SIZE]（200）分批，避免 SQLite 的 IN 绑定变量上限；
     * - 每个请求的 id 都有 key（没有标签给空 list），调用方可以无脑 get；
     * - 调用次数 = ceil(ids / 200)，而不是逐本查询（不是 N+1）。
     */
    suspend fun tagsForNovels(novelIds: Collection<Long>): Map<Long, List<String>> {
        if (novelIds.isEmpty()) return emptyMap()
        val ids = novelIds.distinct()
        val grouped = LinkedHashMap<Long, MutableList<String>>(ids.size)
        ids.forEach { grouped[it] = mutableListOf() }
        ids.chunked(TAG_QUERY_BATCH_SIZE).forEach { batch ->
            novelTagDao.tagNamesForNovels(batch).forEach { row ->
                grouped.getOrPut(row.novelId) { mutableListOf() }.add(row.tagName)
            }
        }
        return grouped.mapValues { (_, names) -> names.toList() }
    }

    /** 新增：校验 → 去重 → 事务写入书与标签。 */
    suspend fun create(draft: NovelDraft): NovelSaveResult {
        val validated = validate(draft)
        if (validated.issues.hasBlocking) return NovelSaveResult.Invalid(validated.issues)

        val titleNorm = TextNormalizer.normalizeTitle(validated.title)
        val authorNorm = TextNormalizer.normalizeAuthor(validated.author)
        val existing = novelDao.findByDedup(titleNorm, authorNorm, draft.sourceId)
        if (existing != null) return NovelSaveResult.Duplicate(existing.id)

        val now = clock.nowMillis()
        val entity = NovelEntity(
            title = validated.title,
            titleNorm = titleNorm,
            author = validated.author,
            authorNorm = authorNorm,
            sourceId = draft.sourceId,
            status = draft.status.dbValue,
            wordCount = validated.wordCount,
            coverUrl = validated.coverUrl,
            introOfficial = validated.introOfficial,
            introCustom = validated.introCustom,
            rating = validated.rating,
            review = validated.review,
            sourceBookId = draft.sourceBookId?.trim()?.ifEmpty { null },
            sourceUrl = draft.sourceUrl?.trim()?.ifEmpty { null },
            manualEntry = draft.manualEntry,
            createdAt = now,
            updatedAt = now,
            lastReadAt = now,
            finishedAt = validated.finishedAt,
            reading = Reading(state = if (validated.finishedAt == null) 0 else Reading.DONE),
        )

        return try {
            val id = transactionRunner.run {
                val newId = novelDao.insert(entity)
                syncTags(newId, validated.tags, now)
                newId
            }
            NovelSaveResult.Saved(id)
        } catch (conflict: SQLiteConstraintException) {
            NovelSaveResult.Duplicate(novelDao.findByDedup(titleNorm, authorNorm, draft.sourceId)?.id)
        }
    }

    /** 编辑保存：created_at 不变，updated_at / last_read_at 刷新，标签整体替换。 */
    suspend fun update(id: Long, draft: NovelDraft): NovelSaveResult {
        val existing = novelDao.byId(id) ?: throw NovelNotFoundException(id)
        val validated = validate(draft)
        if (validated.issues.hasBlocking) return NovelSaveResult.Invalid(validated.issues)

        val titleNorm = TextNormalizer.normalizeTitle(validated.title)
        val authorNorm = TextNormalizer.normalizeAuthor(validated.author)
        val duplicate = novelDao.findByDedup(titleNorm, authorNorm, draft.sourceId)
        if (duplicate != null && duplicate.id != id) return NovelSaveResult.Duplicate(duplicate.id)

        val now = clock.nowMillis()
        val updated = existing.copy(
            coverFile = existing.coverFile.takeIf { existing.coverUrl == validated.coverUrl },
            title = validated.title,
            titleNorm = titleNorm,
            author = validated.author,
            authorNorm = authorNorm,
            sourceId = draft.sourceId,
            status = draft.status.dbValue,
            wordCount = validated.wordCount,
            coverUrl = validated.coverUrl,
            introOfficial = validated.introOfficial,
            introCustom = validated.introCustom,
            rating = validated.rating,
            review = validated.review,
            sourceBookId = draft.sourceBookId?.trim()?.ifEmpty { null },
            sourceUrl = draft.sourceUrl?.trim()?.ifEmpty { null },
            manualEntry = draft.manualEntry,
            updatedAt = now,
            lastReadAt = now,
            finishedAt = validated.finishedAt,
            reading = when {
                validated.finishedAt != null -> existing.reading.copy(state = Reading.DONE, reason = null,
                    chapter = existing.reading.total.takeIf { it > 0 } ?: existing.reading.chapter)
                existing.finishedAt != null -> existing.reading.copy(state = Reading.READING)
                else -> existing.reading
            },
        )

        try {
            transactionRunner.run {
                novelDao.update(updated)
                syncTags(id, validated.tags, now)
            }
        } catch (conflict: SQLiteConstraintException) {
            return NovelSaveResult.Duplicate(novelDao.findByDedup(titleNorm, authorNorm, draft.sourceId)?.id)
        }
        return NovelSaveResult.Saved(id)
    }

    /** 「标记在读」：只刷新这一本的 last_read_at。 */
    suspend fun changeReading(ids: Set<Long>, change: (Reading) -> Reading) {
        transactionRunner.run {
            val now = clock.nowMillis()
            ids.chunked(500).forEach { batch ->
                novelDao.byIds(batch).forEach { novel ->
                    novelDao.update(novel.withReading(change(novel.reading), now))
                }
            }
        }
    }

    suspend fun markRead(id: Long) {
        if (novelDao.byId(id) == null) throw NovelNotFoundException(id)
        novelDao.setLastReadAt(id, clock.nowMillis())
    }

    /**
     * 批量删除：事务内删书（级联删关联），事务提交后再删封面文件。
     *
     * 封面 File.delete 可能涉及磁盘 IO，必须切到注入的 [ioDispatcher]，
     * 否则调用方在主线程时会阻塞 UI（m2-logic-regression L4）。
     */
    suspend fun delete(ids: List<Long>): Int {
        if (ids.isEmpty()) return 0
        val (coverFiles, deletedCount) = transactionRunner.run {
            val rows = novelDao.byIds(ids)
            val count = novelDao.deleteByIds(ids)
            val files = rows.mapNotNull { it.coverFile }.distinct()
            val shared = if (files.isEmpty()) emptyList() else novelDao.referencedCovers(files)
            (files - shared.toSet()) to count
        }
        withContext(ioDispatcher) {
            coverFiles.forEach { coverFileStore.delete(it) }
        }
        return deletedCount
    }

    private suspend fun syncTags(novelId: Long, requestedTags: List<String>, nowMillis: Long) {
        novelTagDao.deleteForNovel(novelId)

        val accepted = LinkedHashMap<String, String>()
        for (raw in requestedTags) {
            val sanitized = NovelValidator.tagName(raw)
            if (sanitized.issues.hasBlocking) continue
            val compareKey = NovelValidator.tagNameForCompare(sanitized.value)
            if (compareKey.isEmpty() || accepted.containsKey(compareKey)) continue
            accepted[compareKey] = sanitized.value
        }
        if (accepted.isEmpty()) return

        val existing = tagDao.byNames(accepted.values.toList())
            .associateBy { NovelValidator.tagNameForCompare(it.name) }
        for ((compareKey, displayName) in accepted) {
            val tagId = existing[compareKey]?.id ?: run {
                tagDao.insertIgnore(TagEntity(name = displayName, createdAt = nowMillis))
                tagDao.byName(displayName)?.id
            } ?: continue
            novelTagDao.insert(NovelTagEntity(novelId = novelId, tagId = tagId))
        }
    }

    private suspend fun validate(draft: NovelDraft): ValidatedNovel {
        val issues = mutableListOf<FieldIssue>()

        val title = issues.collect(NovelValidator.title(draft.title))
        val author = issues.collect(NovelValidator.author(draft.author))
        val wordCount = issues.collect(NovelValidator.wordCount(draft.wordCount))
        val rating = issues.collect(NovelValidator.rating(draft.rating))
        val review = issues.collect(NovelValidator.review(draft.review))
        val introOfficial = issues.collect(NovelValidator.intro(draft.introOfficial))
        val introCustom = issues.collect(NovelValidator.intro(draft.introCustom))
        val coverUrl = issues.collect(NovelValidator.coverUrl(draft.coverUrl))
        val finishedAt = issues.collect(NovelValidator.finishedAt(draft.finishedAt, clock.nowMillis()))

        for (rawTag in draft.tags) {
            issues += NovelValidator.tagName(rawTag).issues
        }

        if (draft.sourceId <= 0L || sourceDao.byId(draft.sourceId) == null) {
            issues += FieldIssue("V-08", "sourceId", "来源不存在", IssueSeverity.BLOCKING)
        }
        issues += NovelValidator.bookCountSuggestion(novelDao.count())

        return ValidatedNovel(
            title = title,
            author = author,
            wordCount = wordCount,
            rating = rating,
            review = review,
            introOfficial = introOfficial,
            introCustom = introCustom,
            coverUrl = coverUrl,
            finishedAt = finishedAt,
            tags = draft.tags,
            issues = issues,
        )
    }

    private fun <T> MutableList<FieldIssue>.collect(result: FieldResult<T>): T {
        addAll(result.issues)
        return result.value
    }

    private data class ValidatedNovel(
        val title: String,
        val author: String?,
        val wordCount: Int?,
        val rating: Double?,
        val review: String?,
        val introOfficial: String?,
        val introCustom: String?,
        val coverUrl: String?,
        val finishedAt: Long?,
        val tags: List<String>,
        val issues: List<FieldIssue>,
    )

    companion object {
        /** SQLite 单条语句的 IN 绑定变量批量上限（与删除分批一致）。 */
        const val TAG_QUERY_BATCH_SIZE: Int = 200
    }
}
