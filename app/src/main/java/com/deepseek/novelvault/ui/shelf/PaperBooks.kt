package com.deepseek.novelvault.ui.shelf

import androidx.compose.ui.draw.clip
import androidx.core.content.edit
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.ui.theme.LocalNovelColors

import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelSortKey
import com.deepseek.novelvault.ui.components.*
import com.deepseek.novelvault.ui.settings.*
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun ThemeToggle(vm: SettingsViewModel = hiltViewModel()) {
    val dark = LocalNovelColors.current.bg.luminance() < .4f
    var open by remember { mutableStateOf(false) }
    IconButton(modifier = Modifier.width(33.dp), onClick = { open = true }) {
        InkIcon(if (dark) Ink.SUN else Ink.MOON, label = "外观主题")
    }
    if (open) ThemeDialog(vm) { open = false }
}

@Composable
internal fun SourceTabs(state: ShelfUiState, vm: ShelfViewModel) {
    val c = LocalNovelColors.current
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = paperInset())) {
        val gap = ((maxWidth - 256.dp) / 5).coerceAtLeast(6.dp)
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap)) {
            val items = listOf(null) + state.sources
            items.forEach { source ->
                val selected = source?.id?.let { it in state.filter.sourceIds } ?: state.filter.sourceIds.isEmpty()
                val name = when (source?.name) {
                    null -> "全部"
                    "起点中文网" -> "起点"
                    "番茄小说" -> "番茄"
                    "菠萝包轻小说" -> "菠萝包"
                    else -> source.name
                }
                val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                LaunchedEffect(selected, source?.id) { if (selected) requester.bringIntoView() }
                Box(Modifier.bringIntoViewRequester(requester).clickable { vm.chooseSource(source?.id) }
                    .widthIn(min = 40.dp).height(49.dp), contentAlignment = Alignment.Center) {
                    Text(name, Modifier.padding(horizontal = 3.dp), color = if (selected) c.accent else c.textPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    if (selected) Spacer(Modifier.align(Alignment.BottomCenter).height(3.dp)
                        .width(if (name.length > 2) 48.dp else 40.dp).background(c.accent))
                }
            }
        }
    }
}

@Composable
internal fun ShelfTools(state: ShelfUiState, grid: Boolean, viewModel: ShelfViewModel,
    sources: () -> Unit, tags: () -> Unit, toggle: () -> Unit) {
    val c = LocalNovelColors.current
    var menu by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().padding(start = paperInset(), end = paperInset() - 8.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("共 ${state.novels.size} 本", Modifier.weight(1f), color = c.textSecondary, style = paperMetaStyle(), maxLines = 1)
        Box {
            TextButton(onClick = { menu = 1 }) {
                InkIcon(Ink.FILTER, tint = c.textSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(state.filter.readingState?.let { Reading.labels[it] + " ▾" }
                    ?: if (state.filter.copy(sourceIds = emptySet()).isEmpty) "筛选" else "已筛选", style = paperMetaStyle(), color = c.textSecondary)
            }
            DropdownMenu(menu == 1, { menu = 0 }) {
                DropdownMenuItem({ Text("阅读状态") }, { menu = 2 })
                DropdownMenuItem({ Text("连载状态") }, { menu = 3 })
                DropdownMenuItem({ Text("多选来源") }, { menu = 0; sources() })
                DropdownMenuItem({ Text("标签") }, { menu = 0; tags() })
                DropdownMenuItem({ Text("高级筛选") }, { menu = 0; viewModel.openFilterSheet() })
                DropdownMenuItem({ Text("清除全部条件") }, { menu = 0; viewModel.clearAllConditions() })
            }
            DropdownMenu(menu == 2, { menu = 0 }) {
                DropdownMenuItem({ Text("全部") }, { menu = 0; viewModel.setReadingFilter(null) })
                Reading.labels.forEachIndexed { i, label ->
                    DropdownMenuItem({ Text(label) }, { menu = 0; viewModel.setReadingFilter(i) })
                }
            }
            DropdownMenu(menu == 3, { menu = 0 }) {
                DropdownMenuItem({ Text("全部") }, { menu = 0; viewModel.setStatus(null) })
                NovelStatus.entries.forEach { status ->
                    DropdownMenuItem({ Text(stringResource(statusLabelRes(status))) }, { menu = 0; viewModel.setStatus(status) })
                }
            }
        }
        Box {
            TextButton(onClick = { menu = 4 }) { Text(stringResource(sortLabelRes(state.sort)), style = paperMetaStyle(), color = c.textSecondary) }
            DropdownMenu(menu == 4, { menu = 0 }) {
                NovelSortKey.entries.forEach { sort ->
                    DropdownMenuItem({ Text(stringResource(sortLabelRes(sort))) }, { menu = 0; viewModel.setSort(sort) })
                }
            }
        }
        IconButton(onClick = toggle) {
            InkIcon(if (grid) Ink.LIST else Ink.GRID, Modifier.size(18.dp), if (grid) "列表模式" else "网格模式", c.textSecondary)
        }
    }
}

@Composable
internal fun Landscape(content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().clip(shape).border(1.dp, LocalNovelColors.current.outline, shape)) {
        Mountains(Modifier.matchParentSize())
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PaperBooks(state: ShelfUiState, grid: Boolean, viewModel: ShelfViewModel, onOpenNovel: (Long) -> Unit,
    showSources: () -> Unit, showTags: () -> Unit, toggleLayout: () -> Unit) {
    val c = LocalNovelColors.current
    val prefs = viewModel.preferences
    val list = rememberLazyGridState(prefs.getInt("position", 0), prefs.getInt("offset", 0))
    var previous by remember { mutableStateOf(Triple(state.filter, state.keyword, state.sort)) }
    LaunchedEffect(state.filter, state.keyword, state.sort, grid) {
        val key = Triple(state.filter, state.keyword, state.sort)
        if (key != previous || list.firstVisibleItemIndex <= 1) list.scrollToItem(0)
        previous = key
    }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.distinctUntilChanged().collect { moving ->
            if (!moving) prefs.edit {
                putInt("position", list.firstVisibleItemIndex)
                putInt("offset", list.firstVisibleItemScrollOffset)
            }
        }
    }
    val recent = remember(state.novels, state.sort, grid, state.selectionMode, state.conditionsActive) {
        if (grid || state.selectionMode || state.conditionsActive) null
        else if (state.sort != NovelSortKey.RECENT_DESC || state.novels.firstOrNull()?.reading?.pinned == true) null
        else state.novels.firstOrNull { it.reading.state == Reading.READING } ?: state.novels.firstOrNull()
    }
    val rows = remember(state.novels, recent) { state.novels.filterNot { it.id == recent?.id } }
    LazyVerticalGrid(columns = GridCells.Fixed(if (grid) 3 else 1), state = list, modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = if (grid) paperInset() else 0.dp, end = if (grid) paperInset() else 0.dp, bottom = 12.dp)) {
        if (recent != null) item(key = "recent") {
            Box(Modifier.padding(start = paperInset(), end = paperInset(), top = 15.dp, bottom = 5.dp).combinedClickable(
                onClick = { onOpenNovel(recent.id) }, onLongClick = { viewModel.startSelection(recent.id) })) {
                Landscape {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                        NovelCover(recent.title, recent.coverFile, recent.coverUrl, 82.dp, 112.dp, Modifier.rotate(-4f))
                        Column(Modifier.padding(start = 18.dp, end = 12.dp)) {
                            Text((if (recent.reading.state == 0) "最近添加" else "最近阅读") + "  ·  " + Reading.labels[recent.reading.state], color = c.accent, style = paperMetaStyle())
                            Text(recent.title, Modifier.padding(top = 7.dp, bottom = 4.dp), style = paperHeroStyle(),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(recent.author, recent.sourceName.shortSourceLabel()).joinToString(" · "),
                                style = paperMetaStyle(), color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val r = recent.reading
                            Text(if (r.chapter == 0) "查看详情 →" else "第 ${r.chapter} 章" +
                                if (r.total > 0) "　${r.chapter * 100L / r.total}%" else "",
                                Modifier.padding(top = 12.dp), color = c.textSecondary, style = paperMetaStyle())
                            if (r.total > 0) LinearProgressIndicator(drawStopIndicator = {}, gapSize = 0.dp,
                                color = c.accent, trackColor = c.outline, progress = { r.chapter.toFloat() / r.total },
                                modifier = Modifier.fillMaxWidth(.75f).padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        if (!state.selectionMode) {
            stickyHeader(key = "controls") {
                Column(Modifier.fillMaxWidth().background(c.bg)) {
                    SourceTabs(state, viewModel)
                    HorizontalDivider(color = c.outline)
                    ShelfTools(state, grid, viewModel, showSources, showTags, toggleLayout)
                }
            }
        }
        items(rows, key = { it.id }) { row ->
            val selected = row.id in state.selectedIds
            val click = { if (state.selectionMode) viewModel.toggleSelection(row.id) else onOpenNovel(row.id) }
            val hold = { viewModel.toggleSelection(row.id) }
            if (grid) {
                Column(Modifier.padding(bottom = 16.dp).combinedClickable(onClick = click, onLongClick = hold)
                    .background(if (selected) c.surfaceVariant else c.bg)) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        NovelCover(row.title, row.coverFile, row.coverUrl, maxWidth, maxWidth * 1.36f)
                    }
                    Text((if (selected) "✓ " else if (row.reading.pinned) "↑ " else "") + row.title,
                        Modifier.padding(top = 8.dp, bottom = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = paperTitleStyle().copy(fontSize = 15.sp, lineHeight = 20.sp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaperTag(Reading.labels[row.reading.state], true)
                        Text("  " + stringResource(statusLabelRes(row.status)), color = c.textSecondary,
                        style = paperCaptionStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else Column {
                ShelfListItem(row = row, keyword = state.keyword, selectionMode = state.selectionMode,
                    selected = selected, onClick = click, onLongClick = hold)
                HorizontalDivider(Modifier.padding(horizontal = paperInset()), color = c.outline)
            }
        }
    }
}

internal fun String.shortSourceLabel(): String = when (this) {
    "起点中文网" -> "起点"
    "番茄小说" -> "番茄"
    "菠萝包轻小说" -> "菠萝包"
    "飞卢小说网" -> "飞卢"
    else -> this
}
