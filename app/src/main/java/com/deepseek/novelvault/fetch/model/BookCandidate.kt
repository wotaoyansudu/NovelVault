package com.deepseek.novelvault.fetch.model

/** 搜索结果里的一条候选（docs/02 §3.1）。M0 只定义契约，M5 由各站 Fetcher 产出。 */
data class BookCandidate(
    val siteKey: String,
    val siteBookId: String,
    val url: String,
    val title: String,
    val author: String?,
    val wordCount: Int?,
    val status: NovelStatus?,
    val coverUrl: String?,
    val intro: String? = null,
)
