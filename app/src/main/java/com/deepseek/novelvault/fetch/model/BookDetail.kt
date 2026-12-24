package com.deepseek.novelvault.fetch.model

/**
 * 详情页抓取结果（docs/02 §3.1）；字段可直接填进 M3 的编辑表单。
 *
 * [status] 在站点明确暴露连载/完结时取对应值；站点不提供（如飞卢）时为
 * [com.deepseek.novelvault.fetch.model.NovelStatus.UNKNOWN]（落库 2，UI 显示「未知」）。
 */
data class BookDetail(
    val title: String,
    val author: String?,
    val wordCount: Int?,
    val status: NovelStatus?,
    val coverUrl: String?,
    val intro: String?,
    val siteBookId: String,
    val url: String,
)
