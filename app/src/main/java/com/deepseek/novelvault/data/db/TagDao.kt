package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** 标签 + 引用次数（标签管理页用，docs/02 §2.5）。 */
data class TagWithCount(
    @Embedded val tag: TagEntity,
    @ColumnInfo(name = "useCount") val useCount: Int,
)

/** tags 表与标签关联的读写入口。 */
@Dao
interface TagDao {

    @Query("SELECT t.*, COUNT(nt.novel_id) AS useCount FROM tags t LEFT JOIN novel_tags nt ON nt.tag_id = t.id GROUP BY t.id ORDER BY useCount DESC, t.name")
    fun allWithCount(): Flow<List<TagWithCount>>

    @Query("SELECT t.*, COUNT(nt.novel_id) AS useCount FROM tags t LEFT JOIN novel_tags nt ON nt.tag_id = t.id GROUP BY t.id ORDER BY useCount DESC, t.name")
    suspend fun allWithCountOnce(): List<TagWithCount>

    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1")
    suspend fun byName(name: String): TagEntity?

    @Query("SELECT * FROM tags WHERE name IN (:names)")
    suspend fun byNames(names: List<String>): List<TagEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(tag: TagEntity): Long

    @Query("UPDATE tags SET name = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("SELECT COUNT(*) FROM tags")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM novel_tags WHERE tag_id = :tagId")
    suspend fun usageCount(tagId: Long): Int

    /** 合并标签：把 from 的书挪到 into（已有关系的跳过，避免联合主键冲突）。 */
    @Query("INSERT OR IGNORE INTO novel_tags (novel_id, tag_id) SELECT novel_id, :into FROM novel_tags WHERE tag_id = :from")
    suspend fun moveLinks(from: Long, into: Long)

    @Query("DELETE FROM novel_tags WHERE tag_id = :from")
    suspend fun deleteLinks(from: Long)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun deleteById(id: Long)
}
