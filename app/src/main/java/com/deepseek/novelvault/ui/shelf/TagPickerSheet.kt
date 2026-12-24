package com.deepseek.novelvault.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.components.PaperBottomSheet
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 标签多选底部 sheet（design/paper-study-spec.md §4.1 / §5.1）。
 *
 * - 按使用次数倒序（TagDao 已按 useCount DESC, name 排序，这里再兜一次）；
 * - 勾选立即生效（与来源 sheet 同口径，无需「应用」）；
 * - 「清空」把标签条件整体去掉。
 */
@Composable
fun TagPickerSheet(
    tags: List<TagWithCount>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current
    val ordered = tags.sortedWith(compareByDescending<TagWithCount> { it.useCount }.thenBy { it.tag.name })

    PaperBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.l)
                .padding(bottom = spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.shelf_tag_sheet_title),
                    style = com.deepseek.novelvault.ui.components.paperSectionStyle(),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear, enabled = selectedIds.isNotEmpty()) {
                    Text(stringResource(R.string.shelf_tag_sheet_clear))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.shelf_tag_sheet_done))
                }
            }

            if (ordered.isEmpty()) {
                Text(
                    text = stringResource(R.string.shelf_tag_sheet_empty),
                    style = paperCaptionStyle(),
                    color = colors.textTertiary,
                    modifier = Modifier.padding(vertical = spacing.l),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    ordered.forEach { item ->
                        val checked = item.tag.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onToggle(item.tag.id) }
                                .padding(end = spacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(modifier = Modifier.width(spacing.s))
                            Text(
                                text = item.tag.name,
                                style = paperMetaStyle(),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.shelf_tag_sheet_count, item.useCount),
                                style = paperCaptionStyle(),
                                color = colors.textTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}