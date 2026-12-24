package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.ui.components.paperProseStyle
import androidx.compose.foundation.background
import com.deepseek.novelvault.ui.theme.LocalFontScale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes

/** 区块标题（纸书房 spec §2 type.section 14/700 + 下方 1dp 分隔线）。 */
@Composable
fun DetailSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 22.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(end = 10.dp).size(4.dp, 16.dp)
            .background(LocalNovelColors.current.accent, RoundedCornerShape(2.dp)))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
            color = LocalNovelColors.current.textPrimary)
        trailing?.invoke()
    }
}

@Composable
fun ExpandableBodyText(
    text: String,
    collapsedMaxLines: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = paperProseStyle(),
    color: Color = LocalNovelColors.current.textPrimary,
) {
    val paragraphs = remember(text) { introParagraphs(text) }
    // 单段与多段同一口径：渲染 trim 后的段落文本，避免历史数据首尾换行多占一行（t6 N6）。
    val singleParagraph = remember(paragraphs) { paragraphs.firstOrNull().orEmpty() }
    var expanded by remember(text) { mutableStateOf(false) }

    if (paragraphs.size <= 1) {
        var overflow by remember(text, collapsedMaxLines) { mutableStateOf(false) }
        Column(modifier) {
            Text(
                text = singleParagraph,
                style = style,
                color = color,
                maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout -> if (!expanded) overflow = layout.hasVisualOverflow },
            )
            if (overflow) {
                Text(modifier = Modifier.clickable { expanded = !expanded },
                        text = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalNovelColors.current.accent,
                )
            }
        }
        return
    }

    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        val measured = remember(paragraphs, widthPx, style) {
            paragraphs.map { paragraph ->
                measurer.measure(
                    text = AnnotatedString(paragraph),
                    style = style,
                    maxLines = Int.MAX_VALUE,
                    constraints = Constraints(maxWidth = widthPx),
                )
            }
        }
        // 折叠口径收在纯函数里（单测覆盖）：按总视觉行数，不按段落数；展开后仍保留「收起」。
        val fold = remember(paragraphs, measured, expanded, collapsedMaxLines) {
            foldIntroParagraphs(
                paragraphs = paragraphs,
                lineCounts = measured.map { it.lineCount },
                collapsedMaxLines = collapsedMaxLines,
                expanded = expanded,
            )
        }

        Column {
            fold.visible.forEach { paragraph ->
                Text(
                    text = paragraph.text,
                    style = style,
                    color = color,
                    maxLines = paragraph.maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (fold.truncated) {
                Text(modifier = Modifier.clickable { expanded = !expanded },
                        text = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalNovelColors.current.accent,
                )
            }
        }
    }
}

/** 基本信息键值行：左标签 72dp，右值自适应；行间 1dp 分隔。 */
@Composable
fun DetailInfoRow(
    label: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit,
) {
    val colors = LocalNovelColors.current
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.width(72.dp),
            )
            Box(modifier = Modifier.weight(1f)) { value() }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.outline)
    }
}

/** 详情页只读标签 chip（spec §4.2 标签：surfaceVariant 底、无描边）。 */
@Composable
fun DetailTagChip(name: String, modifier: Modifier = Modifier) {
    val colors = LocalNovelColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = colors.surfaceVariant,
        contentColor = colors.textSecondary,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

/**
 * 单选项 chip（状态三选/表单里的小选择器）；选中用 inverse 实心。
 *
 * 视觉 32dp（spec §13），点击/长按热区按无障碍要求扩到 48dp：外层 Box 承载 clickable，
 * 内层 Surface 只负责视觉（与书架 ShelfChip 同一方案）。
 */
@Composable
fun PaperChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNovelColors.current
    val sizes = LocalSizes.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .heightIn(min = sizes.touchTarget)
            .clip(shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.heightIn(min = sizes.chipHeight),
            shape = shape,
            color = if (selected) colors.inverse else Color.Transparent,
            contentColor = if (selected) colors.onInverse else colors.textSecondary,
            border = if (selected) null else BorderStroke(1.dp, colors.outline),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** 主按钮（标记在读/保存）：inverse 底 + bg 字 + 700。 */
@Composable
fun PaperPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalNovelColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.inverse,
            contentColor = colors.onInverse,
            disabledContainerColor = colors.outline,
            disabledContentColor = colors.textTertiary,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/** 次按钮（打开原站）：1dp 主文字描边 + 透明底。 */
@Composable
fun PaperSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNovelColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, colors.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/** 危险按钮（删除）：danger 描边 + danger 字。 */
@Composable
fun PaperDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNovelColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, colors.danger),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/** 评分数字（详情页 hero：mock A2-detail 的 10.0）。 */
@Composable
fun ratingNumberText(rating: Double?): String =
    if (rating == null) stringResource(R.string.detail_rating_unrated)
    else String.format(java.util.Locale.ROOT, "%.1f", rating)