package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus as DraftStatus
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.NovelStatus as FetchStatus
import com.deepseek.novelvault.fetch.model.statusOrUnknown

/**
 * 抓取结果 → 新建表单（[NovelDraft]）：纯函数、无 Compose，单测覆盖。
 *
 * 判空口径一律取自 fetch/model 的 DetailContracts，不在添加页各写一套：
 * - title / siteBookId / url 必填（解析器缺失时已抛 [com.deepseek.novelvault.fetch.model.FetchError.Parse]）；
 * - author / wordCount / coverUrl / intro 允许缺：缺就留 null，表单显示占位，不填「未知」之类的假值；
 * - status 先 [statusOrUnknown] 归一，再显式映射到落库枚举：抓取层 [FetchStatus.FINISHED] 对应
 *   data 层的 [DraftStatus.COMPLETED]（两套枚举名字不同），其余（含 UNKNOWN）一律 UNKNOWN。
 *
 * 简介写 introOfficial（抓取到的是官方简介）；introCustom 留空，用户手改时才写。
 * NovelDraft.status 保持 data 层类型，不把抓取枚举带进 data 层（core-dev 2026-11-25 约定）。
 */
object DraftPrefill {

    /** 详情抓取成功 → 预填表单（FR-ADD-04：书名/作者/封面/字数/简介/状态/站点书籍 id）。 */
    fun fromDetail(detail: BookDetail, sourceId: Long): NovelDraft = NovelDraft(
        title = detail.title.trim(),
        sourceId = sourceId,
        author = optionalText(detail.author),
        status = detail.statusOrUnknown().toDraftStatus(),
        wordCount = detail.wordCount,
        coverUrl = optionalText(detail.coverUrl),
        introOfficial = optionalText(detail.intro),
        introCustom = null,
        sourceBookId = detail.siteBookId.takeIf { it.isNotBlank() },
        sourceUrl = optionalText(detail.url),
        // 字段来自站点抓取，不是纯手工录入。
        manualEntry = false,
    )

    /**
     * 详情抓取失败时的降级预填（候选卡片上已有的字段）。
     *
     * 用户点选候选后详情页可能超时/被拦：不该丢掉已经拿到的书名/作者/封面，
     * 而是带着候选字段进表单让用户手改后保存（FR-ADD-06）。
     */
    fun fromCandidate(candidate: BookCandidate, sourceId: Long): NovelDraft = NovelDraft(
        title = candidate.title.trim(),
        sourceId = sourceId,
        author = optionalText(candidate.author),
        status = candidate.statusOrUnknown().toDraftStatus(),
        wordCount = candidate.wordCount,
        coverUrl = optionalText(candidate.coverUrl),
        introOfficial = optionalText(candidate.intro),
        sourceBookId = candidate.siteBookId.takeIf { it.isNotBlank() },
        sourceUrl = optionalText(candidate.url),
        manualEntry = false,
    )

    /**
     * 手动填写（FR-ADD-06/08）：关键词有值就预填书名，其余留空。
     *
     * 状态用 [DraftStatus.UNKNOWN] 而不是 NovelDraft 的默认「连载」：手填时没有任何依据，
     * 按用户决策 2026-11-24 显示「未知」，由用户自己改。
     */
    fun manual(sourceId: Long, keyword: String?): NovelDraft = NovelDraft(
        title = keyword?.trim().orEmpty(),
        sourceId = sourceId,
        status = DraftStatus.UNKNOWN,
        manualEntry = true,
    )

    private fun optionalText(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * 抓取状态 → 落库状态：两套枚举名字不同（FINISHED vs COMPLETED），必须显式映射；
 * UNKNOWN（含站点没给的情况）保持未知，绝不回落成连载。
 */
internal fun FetchStatus.toDraftStatus(): DraftStatus = when (this) {
    FetchStatus.SERIALIZING -> DraftStatus.SERIALIZING
    FetchStatus.FINISHED -> DraftStatus.COMPLETED
    FetchStatus.UNKNOWN -> DraftStatus.UNKNOWN
}
