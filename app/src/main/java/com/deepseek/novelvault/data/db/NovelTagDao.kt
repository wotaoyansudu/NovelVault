package com.deepseek.novelvault.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** novel_tags 关联表的读写入口。 */
@Dao
interface NovelTagDao {

    @Query("SELECT t.* FROM tags t JOIN novel_tags nt ON nt.tag_id = t.id WHERE nt.novel_id = :novelId ORDER BY t.name ASC")
    suspend fun tagsForNovel(novelId: Long): List<TagEntity>

    /**
     * 批量标签聚合：一次取回 [novelIds] 这些书的全部 (novel_id, tag_name) 行。
     *
     * 调用方必须保证 [novelIds] 非空（SQLite 的 IN () 不合法），并自行按 ≤200 分批
     * 避开 SQLite 绑定变量上限；返回按 novel_id/tag_name 升序，便于上层稳定映射。
     */
    @Query(
        "SELECT nt.novel_id AS novel_id, t.name AS tag_name " +
            "FROM novel_tags nt INNER JOIN tags t ON t.id = nt.tag_id " +
            "WHERE nt.novel_id IN (:novelIds) " +
            "ORDER BY nt.novel_id ASC, t.name ASC",
    )
    suspend fun tagNamesForNovels(novelIds: List<Long>): List<NovelTagName>

    @Query(EXPORT_TAG_NAMES_SQL)
    suspend fun allTagNamesForExport(): List<NovelTagName>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(link: NovelTagEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(links: List<NovelTagEntity>)

    @Query("DELETE FROM novel_tags WHERE novel_id = :novelId")
    suspend fun deleteForNovel(novelId: Long)

    @Query("SELECT COUNT(*) FROM novel_tags WHERE novel_id = :novelId")
    suspend fun countForNovel(novelId: Long): Int
}

// 全库导出无需拼接 IN 参数，沿用单本查询的标签顺序。
internal const val EXPORT_TAG_NAMES_SQL =
    "SELECT nt.novel_id AS novel_id, t.name AS tag_name " +
        "FROM novel_tags nt JOIN tags t ON t.id = nt.tag_id " +
        "ORDER BY nt.novel_id ASC, t.name ASC"
