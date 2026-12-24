package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** tags 表（docs/04 §3.1）：name 唯一，去首尾空白、去 # 前缀由仓库层保证。 */
@Entity(
    tableName = "tags",
    indices = [Index(name = "index_tags_name", value = ["name"], unique = true)],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
