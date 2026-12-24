package com.deepseek.novelvault.core.text

import java.util.Locale

/**
 * 归一化规则（docs/04 §4.1），顺序固定：
 * 1. 全角转半角（U+FF01~U+FF5E 减 0xFEE0；U+3000 转空格）
 * 2. 去掉书名号：《》〈〉「」『』，以及首尾引号
 * 3. 删除所有空白字符（含换行、制表、全角空格）
 * 4. 英文转小写
 *
 * 归一化结果只用于去重与匹配（title_norm / author_norm），不用于展示。
 */
object TextNormalizer {

    /** 去重键分隔符（docs/04 §4.1 要求 U+0001）。 */
    val DEDUP_SEPARATOR: Char = Char(1)

    private val BOOK_TITLE_MARKS = charArrayOf('《', '》', '〈', '〉', '「', '」', '『', '』')
    private val EDGE_QUOTE_CODES = setOf(0x22, 0x27, 0x201C, 0x201D, 0x2018, 0x2019)

    private const val FULL_WIDTH_OFFSET = 0xFEE0
    private const val IDEOGRAPHIC_SPACE = 0x3000

    fun normalizeTitle(raw: String): String = normalize(raw)

    /** author 为空时返回空串：DB 里 author_norm 非空，等价于 docs 的 IFNULL(author_norm, '')。 */
    fun normalizeAuthor(raw: String?): String = normalize(raw.orEmpty())

    fun normalize(raw: String): String {
        val halfWidth = toHalfWidth(raw)
        val withoutMarks = halfWidth.filterNot { it in BOOK_TITLE_MARKS }
        val withoutWhitespace = withoutMarks.filterNot { it.isWhitespace() }
        val withoutEdgeQuotes = withoutWhitespace.trim { it.code in EDGE_QUOTE_CODES }
        return withoutEdgeQuotes.lowercase(Locale.ROOT)
    }

    fun toHalfWidth(raw: String): String = buildString(raw.length) {
        for (char in raw) {
            when {
                char.code == IDEOGRAPHIC_SPACE -> append(' ')
                char.code in 0xFF01..0xFF5E -> append((char.code - FULL_WIDTH_OFFSET).toChar())
                else -> append(char)
            }
        }
    }

    /** 去重键 = title_norm + U+0001 + author_norm(空串) + U+0001 + source_id。 */
    fun dedupKey(titleNorm: String, authorNorm: String?, sourceId: Long): String =
        titleNorm + DEDUP_SEPARATOR + authorNorm.orEmpty() + DEDUP_SEPARATOR + sourceId
}
