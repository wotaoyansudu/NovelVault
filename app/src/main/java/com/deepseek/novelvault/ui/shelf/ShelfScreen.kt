package com.deepseek.novelvault.ui.shelf

import androidx.core.content.edit
import androidx.compose.foundation.layout.Row
import com.deepseek.novelvault.ui.components.ReadingDialog
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架（首页，design/paper-study-spec.md §5.1；docs/01 FR-BROWSE-01~09）。
 *
 * 一屏四块：顶栏（品牌字 + 按来源 + 溢出菜单）、搜索框、筛选行（来源/状态/标签 + 排序文字）、
 * 列表（**无「最近在读」**）。500 条数据只组合可见项。
 */
@Composable
fun ShelfScreen(
    modifier: Modifier = Modifier,
    onOpenNovel: (Long) -> Unit = {},
    onAddNovel: () -> Unit = {},
    onBrowseSources: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    viewModel: ShelfViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetCount by viewModel.sheetCount.collectAsStateWithLifecycle()
    val colors = LocalNovelColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showStrongDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showSourceSheet by rememberSaveable { mutableStateOf(false) }
    var showTagSheet by rememberSaveable { mutableStateOf(false) }

    val deletedTemplate = stringResource(R.string.shelf_deleted_toast)
    val deleteFailedMessage = stringResource(R.string.shelf_delete_failed)
    val jsonFileName = remember {
        "novelvault-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".json"
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is ShelfEvent.Deleted -> String.format(Locale.getDefault(), deletedTemplate, event.count)
                ShelfEvent.ReadingFailed -> "阅读记录保存失败"
                ShelfEvent.DeleteFailed -> deleteFailedMessage
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val exporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val payload = viewModel.exportJson()
                writeExport(context, uri, payload.text)
                snackbarHostState.showSnackbar(
                    context.getString(R.string.shelf_export_done, payload.novelCount, jsonFileName),
                )
            } catch (error: Exception) {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.shelf_export_failed, error.message.orEmpty()),
                )
            }
        }
    }

    var confirmLeave by remember { mutableStateOf(false) }
    BackHandler {
        when {
            state.selectionMode -> viewModel.clearSelection()
            state.searchInput.isNotEmpty() -> viewModel.clearSearch()
            else -> confirmLeave = true
        }
    }
    if (confirmLeave) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmLeave = false },
            containerColor = LocalNovelColors.current.surface,
            title = { Text("将书迹切到后台？") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmLeave = false
                    (context as? android.app.Activity)?.moveTaskToBack(true)
                }) { Text("切到后台") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmLeave = false }) { Text("留在书架") }
            },
        )
    }

    var grid by remember { mutableStateOf(viewModel.preferences.getBoolean("grid", false)) }
    var editReading by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.filter.sourceIds, state.loading) {
        if (!state.loading) viewModel.preferences.edit {
            putStringSet("sources", state.filter.sourceIds.map { it.toString() }.toSet())
        }
    }
    if (editReading) ReadingDialog(null, { editReading = false }) { next ->
        viewModel.editSelected { it.copy(state = next.state, reason = next.reason) }
    }
    val visibleIds = state.novels.map { it.id }
    val allSelected = visibleIds.isNotEmpty() && state.selectedIds.containsAll(visibleIds)

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.selectionMode) {
                ShelfSelectionTopBar(
                    selectedCount = state.selectedIds.size,
                    allSelected = allSelected,
                    onExitSelection = viewModel::clearSelection,
                    onToggleSelectAll = { viewModel.selectAll(visibleIds) },
                    onDelete = { showDeleteDialog = true },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly) {
                    TextButton(onClick = { editReading = true }) { Text("阅读状态") }
                    TextButton(onClick = { viewModel.editSelected { it.copy(pinned = true) } }) { Text("置顶") }
                    TextButton(onClick = { viewModel.editSelected { it.copy(pinned = false) } }) { Text("取消置顶") }
                }
            } else {
                ShelfTopBar(
                    onBatch = { visibleIds.firstOrNull()?.let(viewModel::startSelection) },
                    onBrowseSources = onBrowseSources,
                    onAdvancedFilter = viewModel::openFilterSheet,
                    onExport = { exporter.launch(jsonFileName) },
                    onOpenSettings = onOpenSettings,
                    advancedCount = advancedOnlyConditionCount(state.filter),
                )
                ShelfSearchBar(
                    value = state.searchInput,
                    onValueChange = viewModel::onSearchInputChange,
                    onCommit = viewModel::commitSearch,
                    onClear = viewModel::clearSearch,
                )
                if (!state.loading && state.novels.isEmpty()) {
                    SourceTabs(state, viewModel)
                    ShelfTools(state, grid, viewModel, { showSourceSheet = true }, { showTagSheet = true }) {
                        grid = !grid
                        viewModel.preferences.edit { putBoolean("grid", grid) }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    state.loading -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    // 首启引导优先于普通空态：同一页不再重复说「还没有书」（docs/03 §3）。
                    state.showFirstLaunchGuide -> ShelfWelcomeState(onAddFirstBook = onAddNovel)
                    state.libraryEmpty -> ShelfEmptyState(onAddManually = onAddNovel)
                    state.noResults -> ShelfNoResultsState(
                        keyword = state.keyword,
                        onClearConditions = viewModel::clearAllConditions,
                    )
                    else -> PaperBooks(
                        showSources = { showSourceSheet = true },
                        showTags = { showTagSheet = true },
                        toggleLayout = {
                            grid = !grid
                            viewModel.preferences.edit { putBoolean("grid", grid) }
                        },
                        grid = grid,
                        state = state,
                        viewModel = viewModel,
                        onOpenNovel = onOpenNovel,
                    )
                }
            }
        }
    }

    state.draft?.let { draft ->
        ShelfFilterSheet(
            draft = draft.filter,
            nowMillis = draft.nowMillis,
            count = sheetCount,
            onDraftChange = viewModel::updateDraftFilter,
            onReset = viewModel::resetDraftFilter,
            onApply = viewModel::applyFilter,
            onDismiss = viewModel::dismissFilterSheet,
        )
    }

    if (showSourceSheet) {
        SourcePickerSheet(
            sources = state.sources,
            selectedIds = state.filter.sourceIds,
            onToggle = viewModel::toggleSource,
            onClear = viewModel::clearSources,
            onDismiss = { showSourceSheet = false },
        )
    }

    if (showTagSheet) {
        TagPickerSheet(
            tags = state.tags,
            selectedIds = state.filter.tagIds,
            onToggle = viewModel::toggleTag,
            onClear = viewModel::clearTags,
            onDismiss = { showTagSheet = false },
        )
    }

    if (showDeleteDialog) {
        val total = state.selectedIds.size
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            modifier = Modifier.border(1.dp, colors.outline, RoundedCornerShape(6.dp)),
            shape = RoundedCornerShape(6.dp),
            containerColor = colors.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.shelf_delete_dialog_title, total)) },
            text = { Text(stringResource(R.string.shelf_delete_dialog_message, total)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        if (viewModel.deletePlan().requiresSecondConfirm) {
                            // 独立第二次强确认（L2/A.1）：不是把上一个框的数字换掉。
                            showStrongDeleteDialog = true
                        } else {
                            viewModel.deleteSelected()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text(stringResource(R.string.shelf_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.shelf_delete_cancel))
                }
            },
        )
    }

    if (showStrongDeleteDialog) {
        val plan = planDelete(state.selectedIds)
        AlertDialog(
            onDismissRequest = { showStrongDeleteDialog = false },
            modifier = Modifier.border(1.dp, colors.outline, RoundedCornerShape(6.dp)),
            shape = RoundedCornerShape(6.dp),
            containerColor = colors.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.shelf_delete_strong_title, plan.total)) },
            text = {
                Text(
                    stringResource(
                        R.string.shelf_delete_strong_message,
                        plan.total,
                        plan.batches,
                        DELETE_BATCH_SIZE,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStrongDeleteDialog = false
                        viewModel.deleteSelected()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text(stringResource(R.string.shelf_delete_strong_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStrongDeleteDialog = false }) {
                    Text(stringResource(R.string.shelf_delete_cancel))
                }
            },
        )
    }
}

/** 书架列表本体：无「最近在读」，行 96dp，分隔线左缩进 84dp（spec §3/§4.8）。 */
private suspend fun writeExport(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(uri)?.use { stream ->
        stream.write(text.toByteArray(Charsets.UTF_8))
    } ?: error("无法打开导出文件")
}