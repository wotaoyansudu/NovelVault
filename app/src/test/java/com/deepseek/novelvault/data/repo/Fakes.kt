package com.deepseek.novelvault.data.repo

import androidx.sqlite.db.SupportSQLiteQuery
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.cover.CoverFileStore
import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.NovelTagDao
import com.deepseek.novelvault.data.db.NovelTagEntity
import com.deepseek.novelvault.data.db.NovelTagName
import com.deepseek.novelvault.data.db.SourceDao
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.SourceWithCount
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.db.TagWithCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeNovelDao : NovelDao {
    val novels = linkedMapOf<Long, NovelEntity>()
    var nextId = 1L
    var insertCalls = 0
    var updateCalls = 0
    var deleteCalls = 0

    override suspend fun byId(id: Long): NovelEntity? = novels[id]

    override fun observeById(id: Long): Flow<NovelEntity?> = MutableStateFlow(novels[id])

    override suspend fun byIds(ids: List<Long>): List<NovelEntity> = ids.mapNotNull { novels[it] }

    override suspend fun referencedCovers(names: List<String>): List<String> =
        novels.values.mapNotNull { it.coverFile }.filter { it in names }.distinct()

    override fun all(): Flow<List<NovelEntity>> = MutableStateFlow(novels.values.toList())

    override fun bySource(sourceId: Long, status: Int?): Flow<List<NovelEntity>> =
        MutableStateFlow(novels.values.filter { it.sourceId == sourceId && (status == null || it.status == status) })

    override fun recentlyRead(limit: Int): Flow<List<NovelEntity>> = MutableStateFlow(emptyList())

    override fun filter(query: SupportSQLiteQuery): Flow<List<NovelEntity>> = MutableStateFlow(emptyList())

    override suspend fun filterOnce(query: SupportSQLiteQuery): List<NovelEntity> = novels.values.toList()

    override suspend fun count(query: SupportSQLiteQuery): Int = novels.size

    override suspend fun findByDedup(titleNorm: String, authorNorm: String, sourceId: Long): NovelEntity? =
        novels.values.firstOrNull {
            it.titleNorm == titleNorm && it.authorNorm == authorNorm && it.sourceId == sourceId
        }

    override suspend fun insert(novel: NovelEntity): Long {
        insertCalls += 1
        val id = if (novel.id == 0L) nextId++ else novel.id
        novels[id] = novel.copy(id = id)
        return id
    }

    override suspend fun update(novel: NovelEntity) {
        updateCalls += 1
        novels[novel.id] = novel
    }

    override suspend fun deleteByIds(ids: List<Long>): Int {
        deleteCalls += 1
        var deleted = 0
        ids.forEach { if (novels.remove(it) != null) deleted += 1 }
        return deleted
    }

    override suspend fun setLastReadAt(id: Long, lastReadAt: Long) {
        novels[id]?.let { novels[id] = it.copy(lastReadAt = lastReadAt) }
    }

    override suspend fun migrateSource(fromSourceId: Long, toSourceId: Long): Int {
        var moved = 0
        novels.entries.toList().forEach { (id, novel) ->
            if (novel.sourceId == fromSourceId) {
                novels[id] = novel.copy(sourceId = toSourceId)
                moved += 1
            }
        }
        return moved
    }

    override suspend fun countBySource(sourceId: Long): Int = novels.values.count { it.sourceId == sourceId }

    override suspend fun count(): Int = novels.size
}

class FakeSourceDao : SourceDao {
    val sources = linkedMapOf<Long, SourceEntity>()
    var nextId = 1L
    var insertCalls = 0
    val bookCounts = mutableMapOf<Long, Int>()

    override fun observeAll(): Flow<List<SourceEntity>> = MutableStateFlow(sources.values.toList())

    override suspend fun all(): List<SourceEntity> = sources.values.toList()

    private fun withCounts(): List<SourceWithCount> = sources.values
        .sortedWith(compareBy({ it.sortOrder }, { it.id }))
        .map { source -> SourceWithCount(source = source, bookCount = bookCounts[source.id] ?: 0) }

    override fun observeAllWithCount(): Flow<List<SourceWithCount>> = MutableStateFlow(withCounts())

    override suspend fun allWithCountOnce(): List<SourceWithCount> = withCounts()

    override suspend fun byId(id: Long): SourceEntity? = sources[id]

    override suspend fun byName(name: String): SourceEntity? = sources.values.firstOrNull { it.name == name }

    override suspend fun count(): Int = sources.size

    override suspend fun maxSortOrder(): Int = sources.values.maxOfOrNull { it.sortOrder } ?: 0

    override suspend fun insertIgnore(source: SourceEntity): Long {
        if (byName(source.name) != null) return -1
        return insert(source)
    }

    override suspend fun insertAllIgnore(sources: List<SourceEntity>): List<Long> =
        sources.map { insertIgnore(it) }

    override suspend fun insert(source: SourceEntity): Long {
        insertCalls += 1
        val id = if (source.id == 0L) nextId++ else source.id
        sources[id] = source.copy(id = id)
        return id
    }

    override suspend fun update(source: SourceEntity) {
        sources[source.id] = source
    }

    override suspend fun deleteById(id: Long): Int = if (sources.remove(id) != null) 1 else 0
}

class FakeTagDao : TagDao {
    val tags = linkedMapOf<Long, TagEntity>()
    val links = mutableSetOf<Pair<Long, Long>>()
    var nextId = 1L
    var moveCalls = 0

    override fun allWithCount(): Flow<List<TagWithCount>> = MutableStateFlow(
        tags.values.map { tag -> TagWithCount(tag, links.count { it.second == tag.id }) },
    )

    override suspend fun allWithCountOnce(): List<TagWithCount> = tags.values.map { tag ->
        TagWithCount(tag, links.count { it.second == tag.id })
    }

    override suspend fun byName(name: String): TagEntity? = tags.values.firstOrNull { it.name == name }

    override suspend fun byNames(names: List<String>): List<TagEntity> = tags.values.filter { it.name in names }

    override suspend fun insertIgnore(tag: TagEntity): Long {
        if (byName(tag.name) != null) return -1
        val id = if (tag.id == 0L) nextId++ else tag.id
        tags[id] = tag.copy(id = id)
        return id
    }

    override suspend fun rename(id: Long, newName: String) {
        tags[id]?.let { tags[id] = it.copy(name = newName) }
    }

    override suspend fun count(): Int = tags.size

    override suspend fun usageCount(tagId: Long): Int = links.count { it.second == tagId }

    override suspend fun moveLinks(from: Long, into: Long) {
        moveCalls += 1
        links.filter { it.second == from }.forEach { links += it.first to into }
    }

    override suspend fun deleteLinks(from: Long) {
        links.removeAll { it.second == from }
    }

    override suspend fun deleteById(id: Long) {
        tags.remove(id)
    }
}

class FakeNovelTagDao : NovelTagDao {
    val links = mutableSetOf<Pair<Long, Long>>()
    var deleteForNovelCalls = 0

    /** 单本查询调用次数：用于断言聚合路径没有 N+1。 */
    var tagsForNovelCalls = 0

    /** 聚合查询调用次数与每批 id，用于断言 ≤200 分批。 */
    var tagNamesForNovelsCalls = 0
    val tagNamesForNovelsBatches = mutableListOf<List<Long>>()

    /** 聚合查询的测试数据：novelId -> 标签名列表（按给定顺序返回）。 */
    val tagNamesByNovel = mutableMapOf<Long, List<String>>()

    override suspend fun allTagNamesForExport(): List<NovelTagName> =
        tagNamesForNovels(tagNamesByNovel.keys.sorted())

    override suspend fun tagsForNovel(novelId: Long): List<TagEntity> {
        tagsForNovelCalls += 1
        return links.filter { it.first == novelId }
            .map { (_, tagId) -> TagEntity(id = tagId, name = "tag" + tagId, createdAt = 0) }
    }

    override suspend fun tagNamesForNovels(novelIds: List<Long>): List<NovelTagName> {
        tagNamesForNovelsCalls += 1
        tagNamesForNovelsBatches += novelIds.toList()
        return novelIds.flatMap { id ->
            tagNamesByNovel[id].orEmpty().map { name -> NovelTagName(novelId = id, tagName = name) }
        }
    }

    override suspend fun insert(link: NovelTagEntity) {
        links += link.novelId to link.tagId
    }

    override suspend fun insertAll(links: List<NovelTagEntity>) {
        links.forEach { this.links += it.novelId to it.tagId }
    }

    override suspend fun deleteForNovel(novelId: Long) {
        deleteForNovelCalls += 1
        links.removeAll { it.first == novelId }
    }

    override suspend fun countForNovel(novelId: Long): Int = links.count { it.first == novelId }
}

class RecordingTransactionRunner(private val events: MutableList<String>? = null) : TransactionRunner {
    var runs = 0
    override suspend fun <T> run(block: suspend () -> T): T {
        runs += 1
        events?.add("transaction:start")
        val result = block()
        events?.add("transaction:end")
        return result
    }
}

class FakeClock(var now: Long = 1_000L) : Clock {
    override fun nowMillis(): Long = now
}

class RecordingCoverFileStore(private val events: MutableList<String>? = null) : CoverFileStore {
    val deleted = mutableListOf<String>()

    override fun fileNameFor(url: String): String = "cover.jpg"

    override fun delete(fileName: String): Boolean {
        deleted += fileName
        events?.add("cover:" + fileName)
        return true
    }
}
