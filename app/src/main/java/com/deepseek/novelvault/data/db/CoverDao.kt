package com.deepseek.novelvault.data.db

import androidx.room.Dao
import androidx.room.Query

data class PendingCover(val id: Long, val url: String)

@Dao
interface CoverDao {
    @Query("SELECT DISTINCT cover_file FROM novels WHERE cover_file IS NOT NULL AND cover_url IS NOT NULL")
    suspend fun linkedFiles(): List<String>

    @Query("UPDATE novels SET cover_file = NULL WHERE cover_file IN (:missing) AND cover_url IS NOT NULL")
    suspend fun unlinkMissing(missing: List<String>)

    @Query(
        "SELECT id, cover_url AS url FROM novels " +
            "WHERE cover_file IS NULL AND cover_url IS NOT NULL AND cover_url != '' ORDER BY id DESC",
    )
    suspend fun pending(): List<PendingCover>

    // 下载期间可能发生编辑、导入或删除，旧请求不得覆盖新地址或其它字段。
    @Query("UPDATE novels SET cover_file = :name WHERE id = :id AND cover_url = :url AND cover_file IS NULL")
    suspend fun attach(id: Long, url: String, name: String): Int
}
