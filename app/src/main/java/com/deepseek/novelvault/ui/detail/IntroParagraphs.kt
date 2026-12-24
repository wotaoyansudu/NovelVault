package com.deepseek.novelvault.ui.detail

/**
 * 简介按段落切分（docs/03 §7 / t27 抓取契约：`\n` 是段落分隔）。
 *
 * 规则：统一换行符、逐行 trim、过滤空行（含连续空行/首尾空行），保留原顺序；
 * 段间距由正文行高提供，不再靠空行占位。详情页与单测共用这一个函数。
 */
fun introParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n")
        .replace('\r', '\n')
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/** 详情页简介默认折叠行数（>8 行显示「展开全文」，与 docs/03 §7 一致）。 */
const val INTRO_COLLAPSED_MAX_LINES: Int = 8

/** 预览的 pre-line 换行不叠加额外段距。 */
const val INTRO_PARAGRAPH_SPACING_DP: Float = 0f

/** 折叠后可见的一段：文本 + 这段最多显示的行数（展开时是 Int.MAX_VALUE）。 */
data class IntroVisibleParagraph(val text: String, val maxLines: Int)

/** 多段简介的折叠结果：可见段落 + 是否还有被折叠掉的内容。 */
data class IntroFoldResult(
    val visible: List<IntroVisibleParagraph>,
    val truncated: Boolean,
)

/**
 * 多段简介按「视觉行数」折叠（纯函数，JVM 可测；UI 只负责量行高、画 Text）。
 *
 * - 阈值口径是总视觉行数，不是段落数：一段占满 8 行会折叠，八段各 1 行也折叠；
 * - [lineCounts] 与 [paragraphs] 一一对应（调用方用 TextMeasurer 逐段量宽度）；
 *   长度不齐时缺的按 1 行算，避免量测失败把内容整段吞掉；
 * - [expanded] 为 true 时给出全部段落，但 [IntroFoldResult.truncated] 仍按折叠阈值判断，
 *   保证展开后「收起」按钮不会消失；
 * - 不做单行省略：只有最后一段越过行预算时按剩余行数截断并加省略号。
 */
fun foldIntroParagraphs(
    paragraphs: List<String>,
    lineCounts: List<Int>,
    collapsedMaxLines: Int = INTRO_COLLAPSED_MAX_LINES,
    expanded: Boolean = false,
): IntroFoldResult {
    val lines = paragraphs.indices.map { index ->
        (lineCounts.getOrNull(index) ?: 1).coerceAtLeast(1)
    }
    val truncated = lines.sum() > collapsedMaxLines

    if (expanded) {
        return IntroFoldResult(
            visible = paragraphs.map { IntroVisibleParagraph(it, Int.MAX_VALUE) },
            truncated = truncated,
        )
    }

    val visible = mutableListOf<IntroVisibleParagraph>()
    var used = 0
    for (index in paragraphs.indices) {
        if (used >= collapsedMaxLines) break
        val remaining = collapsedMaxLines - used
        visible += IntroVisibleParagraph(paragraphs[index], remaining)
        used += minOf(lines[index], remaining)
    }
    return IntroFoldResult(visible = visible, truncated = truncated)
}
