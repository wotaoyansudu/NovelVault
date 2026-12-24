package com.deepseek.novelvault.fetch.model

/**
 * 详情字段清单：与 [BookDetail] 的构造参数一一对应，用来把「哪些字段可能为空」变成可枚举、
 * 可断言的契约（M4 添加页只需照表判空，不必逐站各写一套）。
 */
enum class DetailField {
    TITLE,
    AUTHOR,
    WORD_COUNT,
    STATUS,
    COVER_URL,
    INTRO,
    SITE_BOOK_ID,
    URL,
}

/** 单站详情契约：该站允许缺失（为 null）的字段集合。 */
data class SiteDetailContract(
    val siteKey: String,
    val siteName: String,
    val mayBeMissing: Set<DetailField>,
    val note: String = "",
) {
    fun allows(field: DetailField): Boolean = field in mayBeMissing
}

/**
 * 抓取层对 UI 的「详情字段承诺」——五站统一，M4 添加/编辑页照这张表判空即可。
 *
 * ## 通用规则
 *
 * | 字段 | 必填 | 为 null 的含义 | UI 应显示 |
 * | --- | --- | --- | --- |
 * | title | 是 | 不会为 null：缺失即 [FetchError.Parse] | 直接填 |
 * | siteBookId / url | 是 | 同上 | 直接存 |
 * | author | 否 | 站点没给作者 | 占位「—」 |
 * | wordCount | 否 | 站点没给字数（番茄偶发缺） | 「未知字数」 |
 * | status | 站点相关 | 站点没暴露连载/完结；飞卢**恒为** [NovelStatus.UNKNOWN]，不为 null | 调 [statusOrUnknown]，显示「未知」 |
 * | coverUrl | 否 | 站点没给封面 | 占位封面 |
 * | intro | 否 | 站点没给简介 | 不显示简介区 |
 *
 * 关键点：**可选字段缺失不是失败**。抓取成功但站点没暴露某字段时返回 null；只有**必填字段**
 * 缺失才抛 [FetchError.Parse]（不产出「半截详情」），因此 UI 拿到 [BookDetail] 就一定能填
 * title / siteBookId / url 三个格子。
 *
 * 五站唯一差异在 status：
 * - 飞卢（b.faloo.com）详情页不暴露连载状态 → 解析器显式给 [NovelStatus.UNKNOWN]（落库 2），
 *   所以飞卢的 [DetailField.STATUS] **不在** mayBeMissing 里（更强的保证）；
 * - 起点 / 刺猬猫 / 番茄页面没有状态文案时给 null，由 UI 用 [statusOrUnknown] 归一成「未知」。
 *
 * 站点键与 [com.deepseek.novelvault.fetch.selectors.SiteSelectors] 的 SITE_KEY 一致，
 * 由 DetailContractTest 断言两边不会漂移。
 */
object DetailContracts {

    /** 必填字段：任一缺失即解析失败，不会产出半截详情。 */
    val REQUIRED_FIELDS: Set<DetailField> = linkedSetOf(
        DetailField.TITLE,
        DetailField.SITE_BOOK_ID,
        DetailField.URL,
    )

    /** 各站都可能缺的可选字段（不含 STATUS：状态按站点单独约定）。 */
    val COMMON_OPTIONAL_FIELDS: Set<DetailField> = linkedSetOf(
        DetailField.AUTHOR,
        DetailField.WORD_COUNT,
        DetailField.COVER_URL,
        DetailField.INTRO,
    )

    val QIDIAN: SiteDetailContract = SiteDetailContract(
        siteKey = "qidian",
        siteName = "起点",
        mayBeMissing = COMMON_OPTIONAL_FIELDS + DetailField.STATUS,
        note = "状态取详情页标签或 JSON-LD 的「连载状态」；两者都取不到给 null。",
    )

    val CIWEIMAO: SiteDetailContract = SiteDetailContract(
        siteKey = "ciweimao",
        siteName = "刺猬猫",
        mayBeMissing = COMMON_OPTIONAL_FIELDS + DetailField.STATUS,
        note = "状态取 p.update-state；字数取 p.book-grade 里的「总字数」。",
    )

    val FANQIE: SiteDetailContract = SiteDetailContract(
        siteKey = "fanqie",
        siteName = "番茄",
        mayBeMissing = COMMON_OPTIONAL_FIELDS + DetailField.STATUS,
        note = "详情页信息最全，但字数(.info-count-word)/状态(.info-label-yellow)偶发缺失，允许为 null。",
    )

    val FALOO: SiteDetailContract = SiteDetailContract(
        siteKey = "faloo",
        siteName = "飞卢",
        mayBeMissing = COMMON_OPTIONAL_FIELDS,
        note = "站点不暴露连载/完结状态：解析器显式给 UNKNOWN，绝不为 null（不猜）。",
    )

    val SFACG = SiteDetailContract("sfacg", "菠萝包轻小说", COMMON_OPTIONAL_FIELDS + DetailField.STATUS)

    /** 已实现适配器的五站契约表（键 = sources.site_key）。 */
    val SITE_CONTRACTS: Map<String, SiteDetailContract> = linkedMapOf(
        QIDIAN.siteKey to QIDIAN,
        CIWEIMAO.siteKey to CIWEIMAO,
        FANQIE.siteKey to FANQIE,
        FALOO.siteKey to FALOO,
        SFACG.siteKey to SFACG,
    )

    /** 未登记站点（次元姬等纯分类来源）：除必填字段外都可能缺，按最宽松规则。 */
    val UNKNOWN_SITE: SiteDetailContract = SiteDetailContract(
        siteKey = "",
        siteName = "未知站点",
        mayBeMissing = COMMON_OPTIONAL_FIELDS + DetailField.STATUS,
        note = "只要不违反必填字段即接受；UI 同样按占位/未知展示。",
    )

    /** 按站点键取契约；null 或未登记的键回落到 [UNKNOWN_SITE]。 */
    fun forSite(siteKey: String?): SiteDetailContract =
        SITE_CONTRACTS[siteKey] ?: UNKNOWN_SITE

    fun requirementOf(field: DetailField): Boolean = field in REQUIRED_FIELDS
}

// ---------- 供 UI / 自检 / 单测查询的助手 ----------

/** 当前详情里「没有值」的字段：null 与空白字符串都算缺失（与解析器的 takeIf { isNotEmpty() } 同口径）。 */
fun BookDetail.nullFields(): Set<DetailField> {
    val missing = linkedSetOf<DetailField>()
    if (title.isBlank()) missing += DetailField.TITLE
    if (author.isNullOrBlank()) missing += DetailField.AUTHOR
    if (wordCount == null) missing += DetailField.WORD_COUNT
    if (status == null) missing += DetailField.STATUS
    if (coverUrl.isNullOrBlank()) missing += DetailField.COVER_URL
    if (intro.isNullOrBlank()) missing += DetailField.INTRO
    if (siteBookId.isBlank()) missing += DetailField.SITE_BOOK_ID
    if (url.isBlank()) missing += DetailField.URL
    return missing
}

/**
 * 违反契约的字段：必填字段缺失，或该站本不该缺的字段为 null。
 *
 * 正常抓取结果应为空集；非空说明要么解析器坏了，要么契约表漏写了某站的真实情况——
 * 两种情况都该在单测/自检里报出来，而不是让 UI 去猜。
 */
fun BookDetail.contractViolations(siteKey: String?): Set<DetailField> {
    val contract = DetailContracts.forSite(siteKey)
    return nullFields().filterTo(linkedSetOf()) { field ->
        field in DetailContracts.REQUIRED_FIELDS || !contract.allows(field)
    }
}

fun BookDetail.isContractSatisfied(siteKey: String?): Boolean =
    contractViolations(siteKey).isEmpty()

/**
 * UI 统一入口：站点没给状态时按「未知」展示，绝不猜连载/完结（用户决策 2026-11-24）。
 *
 * 只在需要区分「站点没给」（null）与「明确未知」（UNKNOWN）时才直接读 [BookDetail.status]。
 */
fun BookDetail.statusOrUnknown(): NovelStatus = status ?: NovelStatus.UNKNOWN

/** 候选卡片同理：搜索结果没带状态时也归一成「未知」，与详情同一口径。 */
fun BookCandidate.statusOrUnknown(): NovelStatus = status ?: NovelStatus.UNKNOWN
