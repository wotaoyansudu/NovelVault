package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * sources 表（docs/04 §1）。
 *
 * v1 先只建这张表；novels / tags / novel_tags 在 M1 以 version 2 + Migration 增量加入，
 * 因此这里不对未来表做任何假设字段。
 */
@Entity(
    tableName = "sources",
    indices = [Index(value = ["name"], unique = true)],
)
data class SourceEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** 展示名，用户可见；UNIQUE。 */
    @ColumnInfo(name = "name")
    val name: String,

    /** 绑定的抓取器：qidian / fanqie / ciweimao / faloo / sfacg；NULL = 纯分类（只能手填）。 */
    @ColumnInfo(name = "site_key")
    val siteKey: String? = null,

    /** 展示顺序，升序；相同则按 id。 */
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,

    /** 1 = 预置来源（可改名、不可删）。 */
    @ColumnInfo(name = "built_in", defaultValue = "0")
    val builtIn: Boolean = false,
)