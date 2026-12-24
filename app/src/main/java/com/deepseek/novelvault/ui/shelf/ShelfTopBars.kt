package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.ui.components.paperInset
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.ui.draw.rotate
import com.deepseek.novelvault.ui.components.Ink
import com.deepseek.novelvault.ui.components.InkIcon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.paperBrandStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 书架顶栏（design/paper-study-spec.md §5.1）：
 * 「书迹」24sp/700 Serif + 右侧「按来源浏览」文字按钮 + 溢出菜单（高级筛选 / 导出 / 设置）。
 */
@Composable
fun ShelfTopBar(
    onBatch: () -> Unit,
    onBrowseSources: () -> Unit,
    onAdvancedFilter: () -> Unit,
    onExport: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    advancedCount: Int = 0,
) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .padding(start = paperInset(), end = paperInset() - 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.shelf_title),
            style = paperBrandStyle(),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("藏", color = androidx.compose.ui.graphics.Color(0xFFFFF5E0),
            style = paperBrandStyle().copy(fontSize = 15.sp, lineHeight = 16.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, letterSpacing = 0.sp),
            modifier = Modifier.padding(start = 7.dp).rotate(-4f)
                .background(androidx.compose.ui.graphics.Color(0xFFAC402A), RoundedCornerShape(3.dp))
                .padding(1.dp).border(1.dp, androidx.compose.ui.graphics.Color(0xFFF6C5A2), RoundedCornerShape(2.dp))
                .padding(3.dp))
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(sizes.touchTarget)) {
                InkIcon(Ink.BATCH, label = "批量管理")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("批量管理") }, onClick = { menuOpen = false; onBatch() })
                DropdownMenuItem(text = { Text(stringResource(R.string.shelf_browse_sources)) }, onClick = { menuOpen = false; onBrowseSources() })
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (advancedCount > 0) {
                                stringResource(R.string.shelf_menu_advanced_filter_count, advancedCount)
                            } else {
                                stringResource(R.string.shelf_menu_advanced_filter)
                            },
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onAdvancedFilter()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.shelf_menu_export)) },
                    onClick = {
                        menuOpen = false
                        onExport()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.shelf_menu_settings)) },
                    onClick = {
                        menuOpen = false
                        onOpenSettings()
                    },
                )
            }
        }
        ThemeToggle()
    }
}

/**
 * 多选态顶栏：← 已选 N 本 [全选/反选] [删除]。
 * 返回箭头退出多选（系统返回键同样退出，见 ShelfScreen 的 BackHandler）。
 */
@Composable
fun ShelfSelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    onExitSelection: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = sizes.topBarHeight)
            .padding(horizontal = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onExitSelection) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.shelf_selection_back),
                tint = colors.textSecondary,
            )
        }
        Text(
            text = stringResource(R.string.shelf_selection_title, selectedCount),
            style = paperMetaStyle(),
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggleSelectAll) {
            Text(
                text = stringResource(
                    if (allSelected) R.string.shelf_select_none else R.string.shelf_select_all,
                ),
                style = paperMetaStyle(),
                color = colors.accent,
            )
        }
        TextButton(
            onClick = onDelete,
            enabled = selectedCount > 0,
            colors = ButtonDefaults.textButtonColors(
                contentColor = colors.danger,
                disabledContentColor = colors.textTertiary,
            ),
        ) {
            Text(
                text = stringResource(R.string.shelf_delete),
                style = paperMetaStyle(),
            )
        }
    }
}