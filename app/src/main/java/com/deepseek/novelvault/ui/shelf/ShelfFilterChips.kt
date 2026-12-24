package com.deepseek.novelvault.ui.shelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.data.repo.NovelSortKey
import com.deepseek.novelvault.ui.components.paperBadgeStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 书架筛选行（design/paper-study-spec.md §4.1 / §5.1）：
 * 「来源 · 全部」「状态 · 全部」「标签 · 全部」+ 右对齐纯文字排序。
 *
 * 默认态绝不加黑/高亮：outline 1dp + surface 底 + textSecondary 字；
 * 只有真正应用了该维度筛选才变 inverse 实心。排序不是筛选，永远是无描边文字。
 * 原「筛选」按钮与高级抽屉入口已移除：高级条件在右上溢出菜单。
 */
@Composable
fun ShelfFilterChips(
    filter: NovelFilter,
    sources: List<SourceEntity>,
    tags: List<TagWithCount>,
    sort: NovelSortKey,
    onSourceClick: () -> Unit,
    onSourceLongClick: () -> Unit,
    onStatusSelected: (NovelStatus?) -> Unit,
    onTagClick: () -> Unit,
    onTagLongClick: () -> Unit,
    onSortSelected: (NovelSortKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    var statusMenuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    val sortDescription = stringResource(R.string.shelf_sort_chip_content_description)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.l, vertical = spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShelfChip(
                label = sourceChipLabel(filter, sources),
                selected = filter.sourceIds.isNotEmpty(),
                onClick = onSourceClick,
                onLongClick = onSourceLongClick,
            )
            Box {
                ShelfChip(
                    label = statusChipLabel(filter.status),
                    selected = filter.status != null,
                    onClick = { statusMenuOpen = true },
                    onLongClick = { onStatusSelected(null) },
                )
                DropdownMenu(expanded = statusMenuOpen, onDismissRequest = { statusMenuOpen = false }) {
                    StatusMenuItem(
                        label = stringResource(R.string.shelf_status_any),
                        selected = filter.status == null,
                    ) {
                        statusMenuOpen = false
                        onStatusSelected(null)
                    }
                    NovelStatus.entries.forEach { status ->
                        StatusMenuItem(
                            label = stringResource(statusLabelRes(status)),
                            selected = filter.status == status,
                        ) {
                            statusMenuOpen = false
                            onStatusSelected(status)
                        }
                    }
                }
            }
            ShelfChip(
                label = tagChipLabel(filter, tags),
                selected = filter.tagIds.isNotEmpty(),
                onClick = onTagClick,
                onLongClick = onTagLongClick,
            )
        }

        Spacer(modifier = Modifier.width(spacing.s))
        Box {
            TextButton(
                onClick = { sortMenuOpen = true },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = spacing.xs),
                modifier = Modifier.semantics {
                    contentDescription = sortDescription
                },
            ) {
                Text(
                    text = stringResource(sortLabelRes(sort)),
                    style = paperBadgeStyle(),
                    color = LocalNovelColors.current.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                NovelSortKey.entries.forEach { key ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sortLabelRes(key))) },
                        // 当前排序项打勾（F9）。
                        trailingIcon = if (key == sort) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = LocalNovelColors.current.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            sortMenuOpen = false
                            onSortSelected(key)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusMenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (selected) {
                    LocalNovelColors.current.accent
                } else {
                    LocalNovelColors.current.textPrimary
                },
            )
        },
        onClick = onClick,
    )
}

/**
 * 书架通用 chip：默认 outline 1dp + surface 底；应用后 inverse 实心（spec §4.1）。
 * 高级筛选抽屉里的来源/状态/标签也复用这一套视觉。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LocalNovelColors.current
    val shape = RoundedCornerShape(LocalRadius.current.s)
    val background = if (selected) colors.inverse else colors.surface
    val contentColor = if (selected) colors.onInverse else colors.textSecondary
    val border = if (selected) null else BorderStroke(1.dp, colors.outline)
    // 视觉仍是 32dp chip，点击/长按热区按无障碍要求扩到 48dp（docs/03 §14）。
    val sizes = LocalSizes.current
    Box(
        modifier = modifier
            .heightIn(min = sizes.touchTarget)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.heightIn(min = sizes.chipHeight),
            shape = shape,
            color = background,
            contentColor = contentColor,
            border = border,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = paperBadgeStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun sourceChipLabel(filter: NovelFilter, sources: List<SourceEntity>): String {
    val ids = filter.sourceIds
    if (ids.isEmpty()) return stringResource(R.string.shelf_filter_source_all)
    val names = sources.filter { it.id in ids }.map { it.name }
    val first = names.firstOrNull() ?: "—"
    return if (ids.size == 1) {
        stringResource(R.string.shelf_filter_source_one, first)
    } else {
        stringResource(R.string.shelf_filter_source_multi, first, ids.size - 1)
    }
}

@Composable
private fun statusChipLabel(status: NovelStatus?): String =
    if (status == null) {
        stringResource(R.string.shelf_filter_status_all)
    } else {
        stringResource(R.string.shelf_filter_status_one, stringResource(statusLabelRes(status)))
    }

@Composable
private fun tagChipLabel(filter: NovelFilter, tags: List<TagWithCount>): String {
    val ids = filter.tagIds
    if (ids.isEmpty()) return stringResource(R.string.shelf_filter_tag_all)
    val names = tags.filter { it.tag.id in ids }.map { it.tag.name }
    val first = names.firstOrNull() ?: "—"
    return if (ids.size == 1) {
        stringResource(R.string.shelf_filter_tag_one, first)
    } else {
        stringResource(R.string.shelf_filter_tag_multi, first, ids.size - 1)
    }
}

@androidx.annotation.StringRes
internal fun statusLabelRes(status: NovelStatus): Int = when (status) {
    NovelStatus.SERIALIZING -> R.string.shelf_status_serializing
    NovelStatus.COMPLETED -> R.string.shelf_status_completed
    NovelStatus.UNKNOWN -> R.string.shelf_status_unknown
}