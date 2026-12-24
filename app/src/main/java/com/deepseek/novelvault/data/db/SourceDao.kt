package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** 来源 + 该来源下的书籍数（来源管理页用）。 */
data class SourceWithCount(
    @Embedded val source: SourceEntity,
    @ColumnInfo(name = "bookCount") val bookCount: Int,
)

/** sources 表的读写入口（docs/02 §2.5：读用 Flow，写用 suspend）。 */
@Dao
interface SourceDao {

    /** 来源页/筛选 chip 用；顺序与 sort_order 一致。 */
    @Query("SELECT * FROM sources ORDER BY sort_order ASC, id ASC")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY sort_order ASC, id ASC")
    suspend fun all(): List<SourceEntity>

    /** 来源管理：按 sort_order 排序并带每来源书籍数。 */
    @Query(
        "SELECT s.*, COUNT(n.id) AS bookCount FROM sources s " +
            "LEFT JOIN novels n ON n.source_id = s.id " +
            "GROUP BY s.id ORDER BY s.sort_order ASC, s.id ASC",
    )
    fun observeAllWithCount(): Flow<List<SourceWithCount>>

    @Query(
        "SELECT s.*, COUNT(n.id) AS bookCount FROM sources s " +
            "LEFT JOIN novels n ON n.source_id = s.id " +
            "GROUP BY s.id ORDER BY s.sort_order ASC, s.id ASC",
    )
    suspend fun allWithCountOnce(): List<SourceWithCount>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun byId(id: Long): SourceEntity?

    @Query("SELECT * FROM sources WHERE name = :name LIMIT 1")
    suspend fun byName(name: String): SourceEntity?

    @Query("SELECT COUNT(*) FROM sources")
    suspend fun count(): Int

    @Query("SELECT IFNULL(MAX(sort_order), 0) FROM sources")
    suspend fun maxSortOrder(): Int

    /** 导入/新建来源时按 name 去重（UNIQUE 冲突时不抛异常）。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(source: SourceEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(sources: List<SourceEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(source: SourceEntity): Long

    @Update
    suspend fun update(source: SourceEntity)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
