package com.deepseek.novelvault.ui.manage

import com.deepseek.novelvault.ui.components.Ink
import com.deepseek.novelvault.ui.components.InkIcon
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.components.PaperSummary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 标签管理（FR-TAG-01~05）：重命名、合并（去重）、删除（先解除关联）。
 * 列表按使用次数倒序，与 TagDao.allWithCount 同源。
 */
@Composable
fun TagManageScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagManageViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalNovelColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var creating by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var renameRow by remember { mutableStateOf<TagManageRow?>(null) }
    var mergeRow by remember { mutableStateOf<TagManageRow?>(null) }
    var deleteRow by remember { mutableStateOf<TagManageRow?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ManageEvent.Error -> snackbarHostState.showSnackbar(
                    context.getString(event.kind.messageRes()),
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ManageTopBar(
                title = stringResource(R.string.manage_tags_title),
                actionText = "新建标签",
                onAction = { creating = true },
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!state.loading) PaperSummary(
                "${state.rows.size} 个标签 · ${state.bookCount} 本藏书",
                stringResource(R.string.manage_tags_hint), Modifier.padding(horizontal = paperInset()),
            )
            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.accent)
                }

                state.rows.isEmpty() -> ManageEmpty(text = stringResource(R.string.manage_empty_tags))

                else -> LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = LocalSpacing.current.xl),
                ) {
                    itemsIndexed(state.rows, key = { _, row -> row.id }) { index, row ->
                        Column {
                            TagManageItem(
                                row = row,
                                canMerge = state.rows.size > 1,
                                onRename = { renameRow = row },
                                onMerge = { mergeRow = row },
                                onDelete = { deleteRow = row },
                            )
                            if (index != state.rows.lastIndex) ManageDivider()
                        }
                    }
                }
            }
        }
    }

    if (creating) com.deepseek.novelvault.ui.detail.NewTagDialog(state.rows.map { it.name }, { creating = false }) {
        viewModel.create(it)
        creating = false
    }

    renameRow?.let { row ->
        TagRenameDialog(
            row = row,
            onDismiss = { renameRow = null },
            onConfirm = { name ->
                viewModel.rename(row.id, name)
                renameRow = null
            },
        )
    }

    mergeRow?.let { row ->
        TagMergeDialog(
            from = row,
            otherTags = state.rows.filter { it.id != row.id },
            onDismiss = { mergeRow = null },
            onConfirm = { intoId ->
                viewModel.merge(row.id, intoId)
                mergeRow = null
            },
        )
    }

    deleteRow?.let { row ->
        TagDeleteDialog(
            row = row,
            onDismiss = { deleteRow = null },
            onConfirm = {
                viewModel.delete(row.id)
                deleteRow = null
            },
        )
    }
}

@Composable
private fun TagManageItem(
    row: TagManageRow,
    canMerge: Boolean,
    onRename: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalNovelColors.current
    var menuOpen by remember(row.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 53.dp)
            .clickable(onClick = onRename)
            .padding(horizontal = paperInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(Ink.TAG, tint = colors.star)
        Text(row.name, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.manage_tag_meta, row.useCount), style = paperMetaStyle(), color = colors.textSecondary)
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.manage_tag_actions, row.name),
                    tint = colors.textSecondary,
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colors.surface,
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.manage_tag_rename_title)) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.manage_tag_merge_action)) },
                    enabled = canMerge,
                    onClick = {
                        menuOpen = false
                        onMerge()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.manage_delete), color = colors.danger) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun TagRenameDialog(
    row: TagManageRow,
    onDismiss: () -> Unit,
    onConfirm: (name: String) -> Unit,
) {
    val colors = LocalNovelColors.current
    var name by rememberSaveable(row.id) { mutableStateOf(row.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.manage_tag_rename_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.manage_tag_name)) },
                singleLine = true,
                isError = name.isBlank(),
                shape = RoundedCornerShape(4.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.outline,
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface,
                    cursorColor = colors.accent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.manage_save), color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.manage_cancel), color = colors.textSecondary)
            }
        },
        containerColor = colors.surface,
        shape = RoundedCornerShape(6.dp),
    )
}

@Composable
private fun TagMergeDialog(
    from: TagManageRow,
    otherTags: List<TagManageRow>,
    onDismiss: () -> Unit,
    onConfirm: (intoId: Long) -> Unit,
) {
    val colors = LocalNovelColors.current
    var targetId by rememberSaveable(from.id) { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.manage_tag_merge_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.manage_tag_merge_message, from.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.manage_tag_merge_note, from.name),
                    style = paperMetaStyle(),
                    color = colors.textTertiary,
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    otherTags.forEach { tag ->
                        ManageRadioRow(
                            label = tag.name,
                            detail = stringResource(R.string.manage_tag_meta, tag.useCount),
                            selected = targetId == tag.id,
                            onClick = { targetId = tag.id },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { targetId?.let(onConfirm) },
                enabled = targetId != null,
            ) {
                Text(stringResource(R.string.manage_tag_merge_action), color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.manage_cancel), color = colors.textSecondary)
            }
        },
        containerColor = colors.surface,
        shape = RoundedCornerShape(6.dp),
    )
}

@Composable
private fun TagDeleteDialog(
    row: TagManageRow,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalNovelColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.manage_tag_delete_title, row.name),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.manage_tag_delete_message, row.useCount),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.manage_delete), color = colors.danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.manage_cancel), color = colors.textSecondary)
            }
        },
        containerColor = colors.surface,
        shape = RoundedCornerShape(6.dp),
    )
}
