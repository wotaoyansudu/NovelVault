package com.deepseek.novelvault.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

/** novels 表的读写入口（docs/02 §2.5）。 */
@Dao
interface NovelDao {

    @Query("SELECT * FROM novels WHERE id = :id")
    suspend fun byId(id: Long): NovelEntity?

    /**
     * 详情页实时观察单本（t5）：编辑保存后立即刷新，不必用 observeAll() 整表过滤。
     * 行被删除时发出 null，展示层据此退出详情页。
     */
    @Query("SELECT * FROM novels WHERE id = :id")
    fun observeById(id: Long): Flow<NovelEntity?>

    @Query("SELECT * FROM novels WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<NovelEntity>

    @Query("SELECT DISTINCT cover_file FROM novels WHERE cover_file IN (:names)")
    suspend fun referencedCovers(names: List<String>): List<String>

    @Query("SELECT * FROM novels ORDER BY created_at DESC")
    fun all(): Flow<List<NovelEntity>>

    @Query("SELECT * FROM novels WHERE source_id = :sourceId AND (:status IS NULL OR status = :status) ORDER BY created_at DESC")
    fun bySource(sourceId: Long, status: Int? = null): Flow<List<NovelEntity>>

    @Query("SELECT * FROM novels WHERE last_read_at IS NOT NULL ORDER BY last_read_at DESC LIMIT :limit")
    fun recentlyRead(limit: Int = 5): Flow<List<NovelEntity>>

    /** 动态筛选（docs/02 §2.6）；SQL 由 NovelQueryBuilder 用参数占位符拼装。 */
    @RawQuery(observedEntities = [NovelEntity::class])
    fun filter(query: SupportSQLiteQuery): Flow<List<NovelEntity>>

    @RawQuery(observedEntities = [NovelEntity::class])
    suspend fun filterOnce(query: SupportSQLiteQuery): List<NovelEntity>

    @RawQuery(observedEntities = [NovelEntity::class])
    suspend fun count(query: SupportSQLiteQuery): Int

    /** 去重查询：与唯一索引 idx_novels_dedup 同口径。 */
    @Query("SELECT * FROM novels WHERE title_norm = :titleNorm AND author_norm = :authorNorm AND source_id = :sourceId LIMIT 1")
    suspend fun findByDedup(titleNorm: String, authorNorm: String, sourceId: Long): NovelEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(novel: NovelEntity): Long

    @Update
    suspend fun update(novel: NovelEntity)

    @Query("DELETE FROM novels WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("UPDATE novels SET last_read_at = :lastReadAt WHERE id = :id")
    suspend fun setLastReadAt(id: Long, lastReadAt: Long)

    /** 删除来源前把其下书籍迁移到目标来源（docs/04 §1 规则）。 */
    @Query("UPDATE novels SET source_id = :toSourceId WHERE source_id = :fromSourceId")
    suspend fun migrateSource(fromSourceId: Long, toSourceId: Long): Int

    @Query("SELECT COUNT(*) FROM novels WHERE source_id = :sourceId")
    suspend fun countBySource(sourceId: Long): Int

    @Query("SELECT COUNT(*) FROM novels")
    suspend fun count(): Int
}
