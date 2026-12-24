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
import androidx.compose.material3.MaterialTheme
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
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.ui.components.PaperBottomSheet
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 来源多选底部 sheet（docs/03 §3：来源 chip 点击弹多选菜单）。
 *
 * 勾选即刻生效（FR-BROWSE-03「筛选即时生效」），不需要额外「应用」；
 * 「清空」把来源条件整体去掉，与来源 chip 长按等价。
 */
@Composable
fun SourcePickerSheet(
    sources: List<SourceEntity>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current

    PaperBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.l)
                .padding(bottom = spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.shelf_source_sheet_title),
                    style = com.deepseek.novelvault.ui.components.paperTitleStyle(),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear, enabled = selectedIds.isNotEmpty()) {
                    Text(stringResource(R.string.shelf_source_sheet_clear))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.shelf_source_sheet_done))
                }
            }

            if (sources.isEmpty()) {
                Text(
                    text = stringResource(R.string.shelf_source_sheet_empty),
                    style = MaterialTheme.typography.bodySmall,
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
                    sources.forEach { source ->
                        val checked = source.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(if (checked) colors.surfaceVariant else Color.Transparent)
                                .clickable { onToggle(source.id) }
                                .padding(end = spacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(modifier = Modifier.width(spacing.s))
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}