package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.db.SourceSeed
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.site.FanqieBookLink

/** 来源下拉里的一项：「全部来源」用 [isAll] 标记（id = null）。 */
data class AddSourceOption(
    val id: Long?,
    val name: String,
    val siteKey: String?,
    val isAll: Boolean = false,
) {
    companion object {
        val All = AddSourceOption(id = null, name = "全部来源", siteKey = null, isAll = true)

        fun of(sourceId: Long, name: String, siteKey: String?) =
            AddSourceOption(id = sourceId, name = name, siteKey = siteKey)
    }
}

/**
 * 添加页整屏状态（纯数据 + 派生属性，UI 只读不算）。
 *
 * [selectedSourceId] 为 null 表示「全部来源」：五站按书名查询，五站可粘贴作品链接。
 */
data class AddBookUiState(
    val sources: List<AddSourceOption> = emptyList(),
    val loadingSources: Boolean = true,
    val selectedSourceId: Long? = null,
    val keyword: String = "",
    val link: String = "",
    val searching: Boolean = false,
    val streaming: Boolean = false,
    val candidates: List<BookCandidate> = emptyList(),
    val failure: AddFailure? = null,
    val keywordBlank: Boolean = false,
) {
    /** 当前选择（null → 「全部来源」）。 */
    val selectedSource: AddSourceOption?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val choice: AddSourceChoice
        get() = selectedSourceId?.let { id ->
            AddSourceChoice.Site(id, selectedSource?.siteKey)
        } ?: AddSourceChoice.All

    val mode: AddBookMode get() = AddBookModes.modeFor(choice)

    /** 失败文案/加载文案里用的站点名。 */
    val sourceName: String
        get() = if (selectedSourceId == null) "全部来源" else (selectedSource?.name ?: "该来源")

    val canSubmitSearch: Boolean
        get() = mode == AddBookMode.SEARCH && keyword.isNotBlank() && !searching

    /** 番茄链接是否像 fanqienovel.com/page/{id}（本地校验，不发请求）。 */
    val linkLooksValid: Boolean
        get() = FanqieBookLink.extractId(link) != null

    val canParseLink: Boolean
        get() = selectedSource?.siteKey == AddBookModes.PASTE_LINK_SITE_KEY && !searching && linkLooksValid

    val showResults: Boolean
        get() = candidates.isNotEmpty() && (!searching || streaming)

    /** 空关键词提示只在用户点过搜索之后出现。 */
    val showKeywordBlank: Boolean
        get() = keywordBlank
}

/** site_key → 展示名（取自预置来源，避免与 SourceSeed 漂移）。 */
internal fun siteDisplayName(siteKey: String?): String =
    SourceSeed.INITIAL.firstOrNull { it.siteKey == siteKey }?.name ?: "该站点"
