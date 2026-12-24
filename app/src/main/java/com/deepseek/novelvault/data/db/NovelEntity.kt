package com.deepseek.novelvault.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * novels 表（docs/04 §2；DDL 见 docs/02 §2.2）。
 *
 * 两处实现口径需要说明：
 * 1. author_norm 在 DB 里非空：Room 不支持表达式索引，无法直接声明
 *    UNIQUE(title_norm, IFNULL(author_norm,''), source_id)。为了保留「同来源同书名同作者唯一」的
 *    DB 级约束，作者缺失时存空串（语义等价于 IFNULL），由 TextNormalizer.normalizeAuthor 保证。
 * 2. 唯一索引名保持 docs 的 idx_novels_dedup。
 */
@Entity(
    tableName = "novels",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(name = "idx_novels_created", value = ["created_at"], orders = [Index.Order.DESC]),
        Index(
            name = "idx_novels_source_status",
            value = ["source_id", "status", "created_at"],
            orders = [Index.Order.ASC, Index.Order.ASC, Index.Order.DESC],
        ),
        Index(name = "idx_novels_rating", value = ["rating"], orders = [Index.Order.DESC]),
        Index(name = "idx_novels_last_read", value = ["last_read_at"], orders = [Index.Order.DESC]),
        Index(name = "idx_novels_word", value = ["word_count"], orders = [Index.Order.DESC]),
        Index(
            name = "idx_novels_dedup",
            value = ["title_norm", "author_norm", "source_id"],
            unique = true,
        ),
    ],
)
data class NovelEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "title")
    val title: String,

    /** 归一化书名：去空白、全角转半角、去书名号、小写（docs/04 §4.1）。 */
    @ColumnInfo(name = "title_norm")
    val titleNorm: String,

    @ColumnInfo(name = "author")
    val author: String? = null,

    /** 归一化作者；作者缺失时为 ""（见类注释 1）。 */
    @ColumnInfo(name = "author_norm", defaultValue = "")
    val authorNorm: String = "",

    @ColumnInfo(name = "source_id")
    val sourceId: Long,

    /** 0=连载，1=完结（docs/04 §5.1）。 */
    @ColumnInfo(name = "status", defaultValue = "0")
    val status: Int = 0,

    @ColumnInfo(name = "word_count")
    val wordCount: Int? = null,

    /** filesDir/covers 下的文件名，不含路径。 */
    @ColumnInfo(name = "cover_file")
    val coverFile: String? = null,

    @ColumnInfo(name = "cover_url")
    val coverUrl: String? = null,

    @ColumnInfo(name = "intro_official")
    val introOfficial: String? = null,

    @ColumnInfo(name = "intro_custom")
    val introCustom: String? = null,

    /** 0.0~10.0，步进 0.5，可空（NULL = 未评分，0 = 明确 0 分）。 */
    @ColumnInfo(name = "rating")
    val rating: Double? = null,

    @ColumnInfo(name = "review")
    val review: String? = null,

    @ColumnInfo(name = "source_book_id")
    val sourceBookId: String? = null,

    @ColumnInfo(name = "source_url")
    val sourceUrl: String? = null,

    /** 1 = 手动录入（未抓到元数据）。 */
    @ColumnInfo(name = "manual_entry", defaultValue = "0")
    val manualEntry: Boolean = false,

    /** 入库时间，创建后永不修改。 */
    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    /** 最后修改时间，任何字段变更都刷新。 */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,

    @ColumnInfo(name = "last_read_at")
    val lastReadAt: Long? = null,

    /** 读完日期（当天 00:00 本地时区的 epoch 毫秒）。 */
    @ColumnInfo(name = "finished_at")
    val finishedAt: Long? = null,

    @androidx.room.Embedded val reading: Reading = Reading(),
)

data class Reading(
    @ColumnInfo(name = "read_state", defaultValue = "0") val state: Int = 0,
    @ColumnInfo(name = "chapter", defaultValue = "0") val chapter: Int = 0,
    @ColumnInfo(name = "chapter_total", defaultValue = "0") val total: Int = 0,
    @ColumnInfo(name = "pinned", defaultValue = "0") val pinned: Boolean = false,
    @ColumnInfo(name = "drop_reason") val reason: String? = null,
) {
    companion object {
        const val READING = 1
        const val DONE = 3
        const val DROPPED = 5
        val labels = listOf("想读", "在读", "养书", "已读", "搁置", "弃书")
    }
}

fun NovelEntity.withReading(value: Reading, now: Long): NovelEntity {
    require(value.state in Reading.labels.indices && value.chapter >= 0 &&
        (value.total == 0 || value.total >= value.chapter))
    val done = value.state == Reading.DONE
    val touched = value.state != reading.state || value.chapter != reading.chapter
    return copy(
        reading = value.copy(
            reason = value.reason?.trim()?.takeIf { value.state == Reading.DROPPED && it.isNotEmpty() },
            chapter = if (done && value.total > 0) value.total else value.chapter,
        ),
        finishedAt = if (done) finishedAt ?: now else null,
        lastReadAt = if (touched && (done || value.state == Reading.READING)) now else lastReadAt,
        updatedAt = now,
    )
}

