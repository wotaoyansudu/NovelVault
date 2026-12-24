package com.deepseek.novelvault.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors

/**
 * 命中区间（首尾都含），大小写不敏感。
 *
 * 与服务端/仓库层的关键词查询同口径（docs/02 §2.6 的 LIKE ?）：中文按原样匹配，
 * 英文忽略大小写。区间用于高亮，不改变任何文本内容。
 */
fun highlightRanges(text: String, keyword: String?): List<IntRange> {
    val needle = keyword?.trim().orEmpty()
    if (needle.isEmpty() || text.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var index = text.indexOf(needle, ignoreCase = true)
    while (index >= 0) {
        ranges += index until (index + needle.length)
        index = text.indexOf(needle, startIndex = index + needle.length, ignoreCase = true)
    }
    return ranges
}

/** 把命中片段套上高亮样式；没有命中时返回原文本。 */
fun buildHighlightedText(
    text: String,
    keyword: String?,
    background: Color,
    foreground: Color,
): AnnotatedString = buildAnnotatedString {
    val ranges = highlightRanges(text, keyword)
    if (ranges.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    var cursor = 0
    for (range in ranges) {
        if (range.first > cursor) append(text.substring(cursor, range.first))
        withStyle(
            SpanStyle(
                background = background,
                color = foreground,
                fontWeight = FontWeight.SemiBold,
            ),
        ) {
            append(text.substring(range.first, range.last + 1))
        }
        cursor = range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

/**
 * 带命中高亮的单行/多行文本（docs/01 FR-BROWSE-02：命中处高亮）。
 *
 * 高亮用纸书房的 accent：accent 18% 底 + accent 字（spec §4 高亮口径），深浅两套都够对比度。
 */
@Composable
fun HighlightedText(
    text: String,
    keyword: String?,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val accent = LocalNovelColors.current.accent
    val background = accent.copy(alpha = 0.18f)
    val foreground = accent
    val annotated = remember(text, keyword, background, foreground) {
        buildHighlightedText(text, keyword, background, foreground)
    }
    Text(
        text = annotated,
        modifier = modifier,
        color = color,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
    )
}