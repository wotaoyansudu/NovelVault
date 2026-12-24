package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.db.SourceSeed

/**
 * 添加页的三种输入模式（docs/01 FR-ADD-02/03、docs/03 §9）。
 *
 * 纯逻辑，不依赖 Compose：UI 风格重做时只需换掉渲染层，这张映射表不用动。
 */
enum class AddBookMode {
    SEARCH,

    PASTE_LINK,

    /** 只能手动填写：次元姬 / 其它等没有适配器的来源。 */
    MANUAL_ONLY,
}

sealed interface AddSourceChoice {
    data class Site(val sourceId: Long, val siteKey: String?) : AddSourceChoice

    data object All : AddSourceChoice
}

/**
 * 来源 → 输入模式 / 搜索目标的唯一映射处（M4 添加页与单测共用）。
 *
 * 站点键与 [SourceSeed] 的预置来源同源；漂移由 AddBookModeTest 兜底。
 */
object AddBookModes {

    val SEARCHABLE_SITE_KEYS: List<String> = listOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg")

    const val PASTE_LINK_SITE_KEY: String = "fanqie"

    fun modeFor(choice: AddSourceChoice): AddBookMode = when (choice) {
        AddSourceChoice.All -> AddBookMode.SEARCH
        is AddSourceChoice.Site -> modeForSiteKey(choice.siteKey)
    }

    /**
     * 站点键 → 模式。
     *
     * null / 空串 / 未登记（例如次元姬这类纯分类来源）一律 [AddBookMode.MANUAL_ONLY]，
     * 与 [SourceSeed.isFetchable] 的口径一致：宁可少一个入口，也不要给用户一个必然失败的搜索框。
     */
    fun modeForSiteKey(siteKey: String?): AddBookMode = when {
        siteKey in SEARCHABLE_SITE_KEYS -> AddBookMode.SEARCH
        else -> AddBookMode.MANUAL_ONLY
    }

    /**
     * 本次要真正发起搜索的站点（空列表 = 不搜索）。
     *
     */
    fun searchTargets(choice: AddSourceChoice): List<String> = when (choice) {
        AddSourceChoice.All -> SEARCHABLE_SITE_KEYS
        is AddSourceChoice.Site -> choice.siteKey
            ?.takeIf { it in SEARCHABLE_SITE_KEYS }
            ?.let(::listOf)
            .orEmpty()
    }
}
