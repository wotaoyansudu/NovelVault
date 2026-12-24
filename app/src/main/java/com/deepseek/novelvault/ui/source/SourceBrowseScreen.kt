package com.deepseek.novelvault.ui.source

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.NovelCover
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.shelf.ShelfFilterChips
import com.deepseek.novelvault.ui.shelf.ShelfListItem
import com.deepseek.novelvault.ui.shelf.ShelfRow
import com.deepseek.novelvault.ui.shelf.TagPickerSheet
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 「按来源浏览」二级页（FR-BROWSE-06）。
 *
 * 两种形态共用一个 composable，避免为来源筛选视图再改路由表：
 * - 列表：每个来源一行（纸感），显示本数与「仅手动」标记，0 本来源也保留；
 * - 书籍：点进某个来源后复用书架行/筛选 chip/排序，来源固定，可叠加状态与标签。
 * 返回键：书籍 → 列表（同时清空该来源的筛选），列表 → 书架（NavHost pop）。
 */
@Composable
fun SourceBrowseScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenNovel: (Long) -> Unit = {},
    onManageSources: () -> Unit = {},
    onManageTags: () -> Unit = {},
    browseViewModel: SourceBrowseViewModel = hiltViewModel(),
    booksViewModel: SourceBooksViewModel = hiltViewModel(),
) {
    val rows by browseViewModel.rows.collectAsStateWithLifecycle()
    val booksState by booksViewModel.filterState.collectAsStateWithLifecycle()
    val books by booksViewModel.books.collectAsStateWithLifecycle()
    val count by booksViewModel.count.collectAsStateWithLifecycle()
    val sourceEntity by booksViewModel.sourceEntity.collectAsStateWithLifecycle()
    val tags by booksViewModel.tags.collectAsStateWithLifecycle()

    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current
    val context = LocalContext.current

    var selectedSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showTagSheet by rememberSaveable { mutableStateOf(false) }

    // 首次进入/切换来源才重建筛选；从详情返回时不重置（ensureOpen 幂等）。
    LaunchedEffect(selectedSourceId) {
        val id = selectedSourceId
        if (id != null) booksViewModel.ensureOpen(id)
    }

    fun leaveBooks() {
        booksViewModel.close()
        selectedSourceId = null
    }

    BackHandler(enabled = selectedSourceId != null) { leaveBooks() }

    val filter = booksState.filter

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        if (selectedSourceId != null && filter != null) {
            SourceTopBar(
                title = sourceEntity?.name ?: stringResource(R.string.source_browse_title),
                onBack = { leaveBooks() },
                trailing = count?.let { stringResource(R.string.source_books_count, it) },
            )
            ShelfFilterChips(
                filter = filter.toNovelFilter(),
                sources = listOfNotNull(sourceEntity),
                tags = tags,
                sort = filter.sort,
                onSourceClick = {},
                onSourceLongClick = {},
                onStatusSelected = booksViewModel::setStatus,
                onTagClick = { showTagSheet = true },
                onTagLongClick = booksViewModel::clearTags,
                onSortSelected = booksViewModel::setSort,
            )
            HorizontalDivider(thickness = 1.dp, color = colors.outline)

            when {
                count == null -> Unit
                count == 0 -> SourceEmptyState(
                    onAdd = {
                        Toast.makeText(context, R.string.source_add_placeholder, Toast.LENGTH_SHORT).show()
                    },
                )
                books.isEmpty() -> SourceFilteredEmptyState(
                    onClear = {
                        booksViewModel.setStatus(null)
                        booksViewModel.clearTags()
                    },
                )
                else -> BooksList(
                    books = books,
                    onOpenNovel = onOpenNovel,
                )
            }
        } else {
            SourceTopBar(
                title = stringResource(R.string.source_browse_title),
                onBack = onBack,
                trailing = null,
                onManageSources = onManageSources,
                onManageTags = onManageTags,
            )
            Text(
                text = stringResource(R.string.source_list_hint),
                style = paperCaptionStyle(),
                color = colors.textTertiary,
                modifier = Modifier.padding(horizontal = spacing.l, vertical = spacing.s),
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = spacing.xl),
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    SourceRowItem(row = row, onClick = { selectedSourceId = row.id })
                    if (index != rows.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colors.outline,
                            modifier = Modifier.padding(
                                start = LocalSizes.current.dividerIndent,
                                end = spacing.l,
                            ),
                        )
                    }
                }
            }
        }
    }

    if (showTagSheet) {
        TagPickerSheet(
            tags = tags,
            selectedIds = filter?.tagIds.orEmpty(),
            onToggle = booksViewModel::toggleTag,
            onClear = booksViewModel::clearTags,
            onDismiss = { showTagSheet = false },
        )
    }
}

/** 一处来源一行：封面（无图走纸色首字）+ 名称 +「N 本」+ 可选「仅手动」。 */
@Composable
private fun SourceRowItem(row: SourceRow, onClick: () -> Unit) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current
    val openDescription = stringResource(R.string.source_row_open, row.name)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = sizes.listItemHeight)
            .padding(horizontal = spacing.l, vertical = 10.dp)
            .semantics { contentDescription = openDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NovelCover(
            title = row.name,
            coverFile = row.coverFile,
            coverUrl = row.coverUrl,
            width = sizes.coverThumbWidth,
            height = sizes.coverThumbHeight,
        )
        Spacer(modifier = Modifier.width(spacing.m))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = row.name,
                style = paperTitleStyle(),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.source_row_count, row.bookCount),
                    style = paperMetaStyle(),
                    color = colors.textSecondary,
                )
                if (row.manualOnly) {
                    Spacer(modifier = Modifier.width(spacing.s))
                    Text(
                        text = stringResource(R.string.source_row_manual_only),
                        style = paperCaptionStyle(),
                        color = colors.textTertiary,
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = colors.outline,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SourceTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: String?,
    onManageSources: (() -> Unit)? = null,
    onManageTags: (() -> Unit)? = null,
) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current
    var manageMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sizes.topBarHeight)
            .padding(horizontal = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.source_browse_back),
                tint = colors.textSecondary,
            )
        }
        Text(
            text = title,
            style = paperTitleStyle(),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = paperCaptionStyle(),
                color = colors.textTertiary,
                modifier = Modifier.padding(end = spacing.m),
            )
        }
        if (onManageSources != null && onManageTags != null) {
            Box {
                TextButton(onClick = { manageMenu = true }) {
                    Text(
                        text = stringResource(R.string.manage_entry),
                        style = paperCaptionStyle(),
                        color = colors.accent,
                    )
                }
                DropdownMenu(
                    expanded = manageMenu,
                    onDismissRequest = { manageMenu = false },
                    containerColor = colors.surface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.manage_entry_sources)) },
                        onClick = {
                            manageMenu = false
                            onManageSources()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.manage_entry_tags)) },
                        onClick = {
                            manageMenu = false
                            onManageTags()
                        },
                    )
                }
            }
        }
    }
}

/** 来源 0 本：引导去添加；添加页（M4/t8）未就绪时用 Toast 占位。 */
@Composable
private fun SourceEmptyState(onAdd: () -> Unit) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.source_empty_title),
            style = paperTitleStyle(),
            color = colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(spacing.s))
        Text(
            text = stringResource(R.string.source_empty_hint),
            style = paperCaptionStyle(),
            color = colors.textTertiary,
            modifier = Modifier.padding(top = spacing.s),
        )
        Spacer(modifier = Modifier.height(spacing.xl))
        Button(
            onClick = onAdd,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.inverse,
                contentColor = colors.onInverse,
            ),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.source_empty_action), style = paperMetaStyle())
        }
    }
}

@Composable
private fun SourceFilteredEmptyState(onClear: () -> Unit) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.source_no_results_title),
            style = paperTitleStyle(),
            color = colors.textPrimary,
        )
        TextButton(onClick = onClear) {
            Text(
                text = stringResource(R.string.source_no_results_action),
                style = paperMetaStyle(),
                color = colors.accent,
            )
        }
    }
}

@Composable
private fun BooksList(books: List<ShelfRow>, onOpenNovel: (Long) -> Unit) {
    val colors = LocalNovelColors.current
    val sizes = LocalSizes.current
    val spacing = LocalSpacing.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.xl),
    ) {
        itemsIndexed(books, key = { _, row -> row.id }) { index, row ->
            Column {
                ShelfListItem(
                    row = row,
                    keyword = null,
                    selectionMode = false,
                    selected = false,
                    onClick = { onOpenNovel(row.id) },
                    onLongClick = {},
                )
                if (index != books.lastIndex) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colors.outline,
                        modifier = Modifier.padding(start = sizes.dividerIndent, end = spacing.l),
                    )
                }
            }
        }
    }
}