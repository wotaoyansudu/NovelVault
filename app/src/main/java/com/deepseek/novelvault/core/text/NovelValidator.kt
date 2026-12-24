package com.deepseek.novelvault.core.text

import java.net.URI

/** 校验问题的处理级别（docs/04 §6）。 */
enum class IssueSeverity {
    /** 阻断保存。 */
    BLOCKING,

    /** 超长截断并提示。 */
    TRUNCATED,

    /** 仅提示，不影响保存。 */
    WARNING,
}

data class FieldIssue(
    val code: String,
    val field: String,
    val message: String,
    val severity: IssueSeverity,
)

data class FieldResult<T>(
    val value: T,
    val issues: List<FieldIssue> = emptyList(),
)

val List<FieldIssue>.hasBlocking: Boolean
    get() = any { it.severity == IssueSeverity.BLOCKING }

/**
 * 字段级校验与清洗（docs/04 §6 V-01~V-11）。
 *
 * 纯函数、无 Android 依赖；仓库层负责把返回的 issues 汇总抛给 UI。
 * 长度一律按 Unicode 码点计算（中文算 1 个字）。
 */
object NovelValidator {

    object Limits {
        const val TITLE_MAX = 100
        const val AUTHOR_MAX = 60
        const val WORD_COUNT_MAX = 100_000_000
        const val REVIEW_MAX = 10_000
        const val INTRO_MAX = 5_000
        const val TAG_NAME_MAX = 20
        const val BOOK_COUNT_SOFT_LIMIT = 3_000
    }

    /** V-01：非空、不超过 100 字；超长阻断（不做静默截断）。 */
    fun title(raw: String): FieldResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return FieldResult("", listOf(FieldIssue("V-01", "title", "书名不能为空", IssueSeverity.BLOCKING)))
        }
        if (trimmed.codePointLength() > Limits.TITLE_MAX) {
            return FieldResult(
                trimmed.takeCodePoints(Limits.TITLE_MAX),
                listOf(FieldIssue("V-01", "title", "书名最多 100 字", IssueSeverity.BLOCKING)),
            )
        }
        return FieldResult(trimmed)
    }

    /** V-02：不超过 60 字，超出截断并提示。 */
    fun author(raw: String?): FieldResult<String?> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return FieldResult(null)
        if (trimmed.codePointLength() > Limits.AUTHOR_MAX) {
            return FieldResult(
                trimmed.takeCodePoints(Limits.AUTHOR_MAX),
                listOf(FieldIssue("V-02", "author", "作者名超过 60 字，已截断", IssueSeverity.TRUNCATED)),
            )
        }
        return FieldResult(trimmed)
    }

    /** V-03：0~100,000,000；越界阻断。 */
    fun wordCount(raw: Int?): FieldResult<Int?> {
        if (raw == null) return FieldResult(null)
        if (raw < 0 || raw > Limits.WORD_COUNT_MAX) {
            return FieldResult(
                raw.coerceIn(0, Limits.WORD_COUNT_MAX),
                listOf(FieldIssue("V-03", "wordCount", "字数需在 0~100,000,000 之间", IssueSeverity.BLOCKING)),
            )
        }
        return FieldResult(raw)
    }

    /** V-04：0~10 且吸附到 0.5 的倍数；越界钳制并提示。 */
    fun rating(raw: Double?): FieldResult<Double?> {
        if (raw == null) return FieldResult(null)
        val doubled = raw * 2.0
        val floor = kotlin.math.floor(doubled)
        val snapped = (if (doubled - floor >= 0.5) floor + 1.0 else floor) / 2.0
        if (snapped < 0.0 || snapped > 10.0) {
            return FieldResult(
                snapped.coerceIn(0.0, 10.0),
                listOf(FieldIssue("V-04", "rating", "评分需在 0~10 之间", IssueSeverity.WARNING)),
            )
        }
        return FieldResult(snapped)
    }

    /** V-05：不超过 10000 字，超出截断并提示。 */
    fun review(raw: String?): FieldResult<String?> =
        truncateOptional(raw, Limits.REVIEW_MAX, "V-05", "review", "评价超过 10000 字，已截断")

    /** V-06：不超过 5000 字，超出截断并提示。 */
    fun intro(raw: String?): FieldResult<String?> =
        truncateOptional(raw, Limits.INTRO_MAX, "V-06", "intro", "简介超过 5000 字，已截断")

    /** V-07：仅允许 http/https；否则丢弃并提示。 */
    fun coverUrl(raw: String?): FieldResult<String?> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return FieldResult(null)
        val scheme = runCatching { URI(trimmed).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https") {
            return FieldResult(
                null,
                listOf(FieldIssue("V-07", "coverUrl", "封面地址必须是 http/https，已丢弃", IssueSeverity.WARNING)),
            )
        }
        return FieldResult(trimmed)
    }

    /** V-09：去首尾空白、去 # 前缀；非空且不超过 20 字。 */
    fun tagName(raw: String): FieldResult<String> {
        val name = raw.trim().removePrefix("#").trim()
        if (name.isEmpty()) {
            return FieldResult("", listOf(FieldIssue("V-09", "tag.name", "标签名不能为空", IssueSeverity.BLOCKING)))
        }
        if (name.codePointLength() > Limits.TAG_NAME_MAX) {
            return FieldResult(
                name.takeCodePoints(Limits.TAG_NAME_MAX),
                listOf(FieldIssue("V-09", "tag.name", "标签名最多 20 字", IssueSeverity.BLOCKING)),
            )
        }
        return FieldResult(name)
    }

    /** 标签判重口径：去全部空白 + 忽略大小写。 */
    fun tagNameForCompare(raw: String): String =
        raw.trim().removePrefix("#").filterNot { it.isWhitespace() }.lowercase()

    /** V-10：任意日期可保存，未来日期仅提示。 */
    fun finishedAt(raw: Long?, nowMillis: Long): FieldResult<Long?> {
        if (raw == null) return FieldResult(null)
        if (raw > nowMillis) {
            return FieldResult(
                raw,
                listOf(FieldIssue("V-10", "finishedAt", "读完日期在未来", IssueSeverity.WARNING)),
            )
        }
        return FieldResult(raw)
    }

    /** V-11：书籍总数超过软上限时提示性能建议。 */
    fun bookCountSuggestion(count: Int): List<FieldIssue> =
        if (count > Limits.BOOK_COUNT_SOFT_LIMIT) {
            listOf(FieldIssue("V-11", "bookCount", "书籍已超过 3000 本，建议关注搜索性能", IssueSeverity.WARNING))
        } else {
            emptyList()
        }

    private fun truncateOptional(
        raw: String?,
        max: Int,
        code: String,
        field: String,
        message: String,
    ): FieldResult<String?> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return FieldResult(null)
        if (text.codePointLength() > max) {
            return FieldResult(
                text.takeCodePoints(max),
                listOf(FieldIssue(code, field, message, IssueSeverity.TRUNCATED)),
            )
        }
        return FieldResult(text)
    }

    private fun String.codePointLength(): Int = codePointCount(0, length)

    private fun String.takeCodePoints(max: Int): String {
        if (isEmpty()) return this
        val end = offsetByCodePoints(0, minOf(codePointLength(), max))
        return substring(0, end)
    }
}
