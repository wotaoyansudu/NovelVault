package com.deepseek.novelvault.data.model

/**
 * 新建/编辑一本小说时的表单模型（docs/02 §6：详情页与编辑页共用同一份 NovelForm）。
 * 这里保存用户输入原样，校验/归一化/时间戳由仓库层负责。
 */
data class NovelDraft(
    val title: String,
    val sourceId: Long,
    val author: String? = null,
    val status: NovelStatus = NovelStatus.SERIALIZING,
    val wordCount: Int? = null,
    val coverUrl: String? = null,
    val introOfficial: String? = null,
    val introCustom: String? = null,
    val rating: Double? = null,
    val review: String? = null,
    val sourceBookId: String? = null,
    val sourceUrl: String? = null,
    val manualEntry: Boolean = true,
    val tags: List<String> = emptyList(),
    val finishedAt: Long? = null,
)
