package com.deepseek.novelvault.data.backup

import androidx.sqlite.db.SimpleSQLiteQuery
import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.NovelTagDao
import com.deepseek.novelvault.data.db.NovelTagEntity
import com.deepseek.novelvault.data.db.NovelTagName
import com.deepseek.novelvault.data.db.SourceDao
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.repo.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 备份引擎与持久化之间的最小接口：生产实现走 Room DAO，JVM 测试用 sqlite-jdbc 实现。
 * 所有写操作必须经过 [transaction]，保证导入失败整体回滚。
 */
interface BackupGateway {
    suspend fun <T> transaction(block: suspend () -> T): T

    suspend fun sources(): List<SourceEntity>
    suspend fun tags(): List<TagEntity>
    suspend fun novels(): List<NovelEntity>
    suspend fun allTagNamesForExport(): List<NovelTagName>

    suspend fun sourceByName(name: String): SourceEntity?
    suspend fun insertSource(source: SourceEntity): Long
    suspend fun maxSortOrder(): Int

    suspend fun tagByName(name: String): TagEntity?
    suspend fun insertTag(tag: TagEntity): Long

    suspend fun novelByDedup(titleNorm: String, authorNorm: String, sourceId: Long): NovelEntity?
    suspend fun insertNovel(novel: NovelEntity): Long
    suspend fun updateNovel(novel: NovelEntity)
    suspend fun replaceTags(novelId: Long, tagIds: List<Long>)
}

@Singleton
class RoomBackupGateway @Inject constructor(
    private val sourceDao: SourceDao,
    private val novelDao: NovelDao,
    private val tagDao: TagDao,
    private val novelTagDao: NovelTagDao,
    private val transactionRunner: TransactionRunner,
) : BackupGateway {

    override suspend fun <T> transaction(block: suspend () -> T): T = transactionRunner.run(block)

    override suspend fun sources(): List<SourceEntity> = sourceDao.all()

    override suspend fun tags(): List<TagEntity> = tagDao.allWithCountOnce().map { it.tag }

    override suspend fun novels(): List<NovelEntity> =
        novelDao.filterOnce(SimpleSQLiteQuery("SELECT * FROM novels ORDER BY created_at ASC, id ASC"))

    override suspend fun allTagNamesForExport(): List<NovelTagName> = novelTagDao.allTagNamesForExport()

    override suspend fun sourceByName(name: String): SourceEntity? = sourceDao.byName(name)

    override suspend fun insertSource(source: SourceEntity): Long = sourceDao.insert(source)

    override suspend fun maxSortOrder(): Int = sourceDao.maxSortOrder()

    override suspend fun tagByName(name: String): TagEntity? = tagDao.byName(name)

    override suspend fun insertTag(tag: TagEntity): Long {
        val id = tagDao.insertIgnore(tag)
        if (id > 0L) return id
        return tagDao.byName(tag.name)?.id ?: -1L
    }

    override suspend fun novelByDedup(titleNorm: String, authorNorm: String, sourceId: Long): NovelEntity? =
        novelDao.findByDedup(titleNorm, authorNorm, sourceId)

    override suspend fun insertNovel(novel: NovelEntity): Long = novelDao.insert(novel)

    override suspend fun updateNovel(novel: NovelEntity) = novelDao.update(novel)

    override suspend fun replaceTags(novelId: Long, tagIds: List<Long>) {
        novelTagDao.deleteForNovel(novelId)
        if (tagIds.isNotEmpty()) {
            novelTagDao.insertAll(tagIds.map { tagId -> NovelTagEntity(novelId = novelId, tagId = tagId) })
        }
    }
}
