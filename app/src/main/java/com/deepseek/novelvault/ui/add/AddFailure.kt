package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.model.FetchError

/**
 * 添加页失败态分类（docs/03 §9「加载与失败态」）。
 *
 * 前五类从 [FetchError] 一对一映射；[INVALID_LINK] 是番茄链接的本地校验失败（不发请求）。
 */
enum class AddFailureKind {
    TIMEOUT,
    BLOCKED,
    EMPTY,
    NETWORK,
    PARSE,
    INVALID_LINK,
}

/**
 * 失败态 → UI 需要的全部信息（文案 + 可用出口），纯数据、无 Compose。
 *
 * 出口约定（docs/03 §9）：除链接非法外一律给「手动填写」，避免用户卡死在失败态；
 * 无结果给「换个关键词」而不是「重试」（同一个词重搜没有意义）。
 */
data class AddFailure(
    val kind: AddFailureKind,
    val message: String,
    /** 是否可以原样重试（同关键词 / 同链接）。 */
    val canRetry: Boolean,
    /** 是否提供「换个关键词」出口（仅无结果）。 */
    val canChangeKeyword: Boolean = false,
    /** 是否提供「手动填写」出口（FR-ADD-06）。 */
    val canFillManually: Boolean = true,
)

object AddFailures {

    /**
     * 把抓取异常翻译成可展示的失败态。
     *
     * @param sourceName 站点展示名（如「起点中文网」），用于「起点中文网上没搜到『x』」。
     * @param keyword 用户输入的书名（无结果时回显）。
     */
    fun fromError(
        error: FetchError,
        mode: AddBookMode,
        sourceName: String,
        keyword: String = "",
    ): AddFailure = when (error) {
        is FetchError.Timeout -> AddFailure(
            kind = AddFailureKind.TIMEOUT,
            message = if (mode == AddBookMode.PASTE_LINK) {
                "打开" + sourceName + "详情页超时了"
            } else {
                sourceName + "搜索超时了"
            },
            canRetry = true,
        )

        is FetchError.Blocked -> AddFailure(
            kind = AddFailureKind.BLOCKED,
            message = if (mode == AddBookMode.SEARCH) {
                sourceName + "要求人机验证，可粘贴作品详情链接，或稍后重试"
            } else {
                sourceName + "要求人机验证，请稍后重试或手动填写"
            },
            canRetry = true,
        )

        is FetchError.Empty -> AddFailure(
            kind = AddFailureKind.EMPTY,
            message = (if (sourceName.isBlank()) "没搜到" else sourceName + "上没搜到") + "「" + keyword + "」",
            canRetry = false,
            canChangeKeyword = true,
        )

        is FetchError.Network -> AddFailure(
            kind = AddFailureKind.NETWORK,
            message = "网络不可用，请检查网络后重试",
            canRetry = true,
        )

        is FetchError.Parse -> AddFailure(
            kind = AddFailureKind.PARSE,
            message = if (mode == AddBookMode.PASTE_LINK) {
                "没能从该链接取到书籍信息"
            } else {
                "页面结构可能已变化，没能解析出书籍信息"
            },
            canRetry = true,
        )
    }

    /**
     * 番茄链接本地校验失败：不是 fanqienovel.com/page/{id}，或夹带的内容里取不到书籍 id。
     *
     * 这种情况**不发起请求**，只提示正确格式；仍然提供手动填写出口。
     */
    fun invalidLink(sourceName: String = "番茄"): AddFailure = AddFailure(
        kind = AddFailureKind.INVALID_LINK,
        message = "请粘贴" + sourceName + "书籍详情页链接（fanqienovel.com/page/{id}）",
        canRetry = false,
        canFillManually = true,
    )
}
