package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.ui.components.paperInset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.ui.components.HighlightedText
import com.deepseek.novelvault.ui.components.NovelCover
import com.deepseek.novelvault.ui.components.StarRating
import com.deepseek.novelvault.ui.components.StatusBadge
import com.deepseek.novelvault.ui.components.buildHighlightedText
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperNumberStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 书架列表项（design/paper-study-spec.md §3/§4/§5.1；docs/01 FR-BROWSE-09）。
 *
 * - 行 96dp（封面 76 + 上下 10），无卡片无阴影，只有分隔线；
 * - 封面 56×76、圆角 2、1dp 纸色描边；
 * - 书名 16sp/700 Serif；作者·来源 12sp；星图 12dp + 分数 + 字数；
 * - 状态徽标右侧三态（UNKNOWN 必须显示「未知」）；
 * - 搜索命中：书名/作者高亮；简介/评价/标签给命中摘要（L3）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfListItem(
    row: ShelfRow,
    keyword: String?,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current

    val authorText = row.author?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.shelf_author_unknown)
    val rated = row.rating != null
    val snippet = searchSnippet(row, keyword)
    val selectDescription = stringResource(R.string.shelf_select_item, row.title)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (selected) colors.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = sizes.listItemHeight)
            .padding(horizontal = paperInset(), vertical = 11.dp)
            .semantics { if (selectionMode) this.selected = selected },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Box(
                modifier = Modifier.width(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.semantics { contentDescription = selectDescription },
                )
            }
        }

        NovelCover(
            title = row.title,
            coverFile = row.coverFile,
            coverUrl = row.coverUrl,
            width = sizes.coverThumbWidth,
            height = sizes.coverThumbHeight,
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                HighlightedText(
                    text = (if (row.reading.pinned) "↑ " else "") + row.title,
                    keyword = keyword, style = paperTitleStyle().copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                    color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (rated) Text("  ★ " + ratingText(row.rating?.div(2.0)), style = paperMetaStyle(), color = colors.star)
            }
            HighlightedText(
                text = listOf(authorText, row.sourceName.shortSourceLabel(), Formatters.formatWordCount(row.wordCount)).joinToString(" · "),
                keyword = keyword, style = paperMetaStyle(), color = colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PaperTag(com.deepseek.novelvault.data.db.Reading.labels[row.reading.state], true)
                PaperTag(stringResource(statusLabelRes(row.status)))
                row.tags.take(2).forEach { PaperTag(it) }
            }
            if (snippet != null) {
                val label = stringResource(
                    when (snippet.field) {
                        SearchHitField.INTRO -> R.string.shelf_hit_intro
                        SearchHitField.REVIEW -> R.string.shelf_hit_review
                        SearchHitField.TAG -> R.string.shelf_hit_tag
                    },
                )
                Text(
                    text = buildHighlightedText(
                        text = stringResource(R.string.shelf_hit_snippet, label, snippet.text),
                        keyword = keyword,
                        background = colors.accent.copy(alpha = 0.18f),
                        foreground = colors.accent,
                    ),
                    style = paperCaptionStyle(),
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }


    }
}
@Composable
internal fun PaperTag(label: String, accent: Boolean = false) {
    val colors = LocalNovelColors.current
    Text(label, style = paperCaptionStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (accent) colors.accent else colors.textSecondary,
        modifier = Modifier.background(if (accent) colors.tint else colors.surfaceVariant,
            RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
}
