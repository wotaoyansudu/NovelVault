package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo

/** 标签聚合查询的投影：一本书的一个标签名（按 novel_id/tag_name 排序返回）。 */
data class NovelTagName(
    @ColumnInfo(name = "novel_id")
    val novelId: Long,
    @ColumnInfo(name = "tag_name")
    val tagName: String,
)
