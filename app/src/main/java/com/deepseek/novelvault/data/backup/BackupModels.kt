package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.data.model.NovelStatus

/** 冲突处理策略（docs/02 §5.2 规则 4 / docs/04 §5.1 ImportStrategy）。 */
enum class ImportStrategy {
    /** 已存在则跳过。 */
    SKIP,

    /** 覆盖同书：保留原 id 与 created_at，更新其余字段。 */
    OVERWRITE,

    /** 一律新建；被唯一索引挡住时降级为跳过并提示。 */
    CREATE_NEW,
}

data class BackupApp(
    val name: String = "NovelVault",
    val versionName: String = "1.0.0",
)

data class BackupSource(
    val name: String,
    val siteKey: String?,
    val sortOrder: Int,
    val builtIn: Boolean,
)

data class BackupTag(val name: String)

/** 与 docs/02 §5.1 的 JSON 字段一一对应（cover_file 不导出）。 */
data class BackupNovel(
    val title: String,
    val author: String?,
    val sourceName: String,
    val status: NovelStatus,
    val wordCount: Int?,
    val coverUrl: String?,
    val introOfficial: String?,
    val introCustom: String?,
    val rating: Double?,
    val review: String?,
    val tags: List<String>,
    val sourceBookId: String?,
    val sourceUrl: String?,
    val manualEntry: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastReadAt: Long?,
    val finishedAt: Long?,
    val reading: Reading = Reading(state = if (finishedAt == null) 0 else Reading.DONE),
)

data class BackupDocument(
    val schemaVersion: Int,
    val exportedAt: Long,
    val app: BackupApp,
    val sources: List<BackupSource>,
    val tags: List<BackupTag>,
    val novels: List<BackupNovel>,
)

data class BackupIssue(val novelIndex: Int, val message: String)

data class BackupPreview(
    val validCount: Int,
    val conflictCount: Int,
    val invalidCount: Int,
    val issues: List<BackupIssue>,
)

data class ImportResult(
    val created: Int,
    val updated: Int,
    val skipped: Int,
    val invalid: Int,
    val sourcesCreated: Int,
    val tagsCreated: Int,
)
