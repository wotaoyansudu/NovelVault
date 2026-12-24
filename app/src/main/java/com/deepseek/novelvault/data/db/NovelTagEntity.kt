package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** novel_tags 关联表（docs/04 §3.2）：联合主键 + 双外键 CASCADE。 */
@Entity(
    tableName = "novel_tags",
    primaryKeys = ["novel_id", "tag_id"],
    foreignKeys = [
        ForeignKey(
            entity = NovelEntity::class,
            parentColumns = ["id"],
            childColumns = ["novel_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tag_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(name = "idx_novel_tags_tag", value = ["tag_id"])],
)
data class NovelTagEntity(
    @ColumnInfo(name = "novel_id")
    val novelId: Long,

    @ColumnInfo(name = "tag_id")
    val tagId: Long,
)
