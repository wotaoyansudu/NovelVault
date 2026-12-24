package com.deepseek.novelvault.ui.manage

import com.deepseek.novelvault.ui.components.Ink
import com.deepseek.novelvault.ui.components.InkIcon
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.components.PaperSummary
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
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
 * 来源管理（FR-SRC-01~03）：新增、改名、删除（有书时先迁移）。
 *
 * 顺序固定，**不提供上移/下移**：预置来源按 sort_order 原值、自定义来源排在最后按创建序
 * （见 [sortManageSourceRows]）。预置来源可改名不可删；自定义来源有书时必须选迁移目标。
 */
@Composable
fun SourceManageScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SourceManageViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalNovelColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editRow by remember { mutableStateOf<SourceManageRow?>(null) }
    var deleteRow by remember { mutableStateOf<SourceManageRow?>(null) }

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
                title = stringResource(R.string.manage_sources_title),
                onBack = onBack,
                actionText = stringResource(R.string.manage_add),
                onAction = { showAddDialog = true },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!state.loading) PaperSummary(
                "${state.rows.size} 个来源 · ${state.rows.sumOf { it.bookCount }} 本藏书",
                stringResource(R.string.manage_sources_hint), Modifier.padding(horizontal = paperInset()),
            )
            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.accent)
                }

                state.rows.isEmpty() -> ManageEmpty(text = stringResource(R.string.manage_empty_sources))

                else -> LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = LocalSpacing.current.xl),
                ) {
                    itemsIndexed(state.rows, key = { _, row -> row.id }) { index, row ->
                        Column {
                            SourceManageItem(
                                row = row,
                                onMove = { viewModel.move(row.id, it) },
                                onRename = { editRow = row },
                                onDelete = { deleteRow = row },
                            )
                            if (index != state.rows.lastIndex) ManageDivider()
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        SourceEditorDialog(
            existing = null,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, siteKey ->
                viewModel.create(name, siteKey)
                showAddDialog = false
            },
        )
    }

    editRow?.let { row ->
        SourceEditorDialog(
            existing = row,
            onDismiss = { editRow = null },
            onConfirm = { name, _ ->
                viewModel.rename(row.id, name)
                editRow = null
            },
        )
    }

    deleteRow?.let { row ->
        DeleteSourceDialog(
            row = row,
            otherSources = state.rows.filter { it.id != row.id },
            onDismiss = { deleteRow = null },
            onConfirm = { targetId ->
                viewModel.delete(row.id, targetId)
                deleteRow = null
            },
        )
    }
}

@Composable
private fun SourceManageItem(
    row: SourceManageRow,
    onMove: (Boolean) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalNovelColors.current
    val kind = stringResource(
        if (row.builtIn) R.string.manage_source_builtin else R.string.manage_source_custom,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 53.dp)
            .clickable(onClick = onRename)
            .padding(horizontal = paperInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(Ink.FOLDER, tint = colors.star)
        Text(row.name, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.manage_source_meta, row.bookCount, kind), style = paperMetaStyle(), color = colors.textSecondary)
        IconButton(onClick = { onMove(true) }, modifier = Modifier.size(36.dp)) { Text("↑") }
        IconButton(onClick = { onMove(false) }, modifier = Modifier.size(36.dp)) { Text("↓") }
        if (!row.builtIn) {
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.manage_source_delete, row.name),
                    tint = colors.danger,
                )
            }
        }
    }
}

@Composable
private fun SourceEditorDialog(
    existing: SourceManageRow?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, siteKey: String?) -> Unit,
) {
    val colors = LocalNovelColors.current
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var siteKey by rememberSaveable(existing?.id) { mutableStateOf(existing?.siteKey) }
    var nameTouched by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var siteMenu by remember { mutableStateOf(false) }
    val isAdd = existing == null
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.outline,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        cursorColor = colors.accent,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isAdd) R.string.manage_add_source_title else R.string.manage_rename_source_title,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameTouched = true
                    },
                    label = { Text(stringResource(R.string.manage_source_name)) },
                    singleLine = true,
                    isError = nameTouched && name.isBlank(),
                    supportingText = if (nameTouched && name.isBlank()) {
                        { Text(stringResource(R.string.manage_source_name_required), color = colors.danger) }
                    } else {
                        null
                    },
                    shape = RoundedCornerShape(4.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isAdd) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.manage_source_site_key),
                        style = paperMetaStyle(),
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box {
                        OutlinedButton(
                            onClick = { siteMenu = true },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, colors.outline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                        ) {
                            Text(
                                text = siteKeyLabel(siteKey),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.textSecondary,
                            )
                        }
                        DropdownMenu(
                            expanded = siteMenu,
                            onDismissRequest = { siteMenu = false },
                            containerColor = colors.surface,
                        ) {
                            SITE_KEY_OPTIONS.forEach { key ->
                                DropdownMenuItem(
                                    text = { Text(siteKeyLabel(key)) },
                                    onClick = {
                                        siteKey = key
                                        siteMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), if (isAdd) siteKey else null) },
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
private fun DeleteSourceDialog(
    row: SourceManageRow,
    otherSources: List<SourceManageRow>,
    onDismiss: () -> Unit,
    onConfirm: (targetId: Long?) -> Unit,
) {
    val colors = LocalNovelColors.current
    var targetId by rememberSaveable(row.id) { mutableStateOf<Long?>(null) }
    val needsMigration = row.bookCount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (needsMigration) {
                    stringResource(R.string.manage_source_migrate_title, row.bookCount)
                } else {
                    stringResource(R.string.manage_source_delete_title, row.name)
                },
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = if (needsMigration) {
                        stringResource(R.string.manage_source_migrate_message, row.name)
                    } else {
                        stringResource(R.string.manage_source_delete_empty)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                if (needsMigration) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.manage_source_migrate_target),
                        style = paperMetaStyle(),
                        color = colors.textSecondary,
                    )
                    if (otherSources.isEmpty()) {
                        Text(
                            text = stringResource(R.string.manage_source_no_target),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.danger,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            otherSources.forEach { source ->
                                ManageRadioRow(
                                    label = source.name,
                                    detail = stringResource(R.string.manage_source_books, source.bookCount),
                                    selected = targetId == source.id,
                                    onClick = { targetId = source.id },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (needsMigration) targetId else null) },
                enabled = !needsMigration || targetId != null,
            ) {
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

private val SITE_KEY_OPTIONS: List<String?> = listOf(null) + com.deepseek.novelvault.data.db.SourceSeed.FETCHABLE_SITE_KEYS

@Composable
private fun siteKeyLabel(key: String?): String = when (key) {
    null -> stringResource(R.string.manage_site_key_none)
    "qidian" -> stringResource(R.string.manage_site_key_qidian)
    "fanqie" -> stringResource(R.string.manage_site_key_fanqie)
    "sfacg" -> stringResource(R.string.manage_site_key_sfacg)
    "faloo" -> stringResource(R.string.manage_site_key_faloo)
    "ciweimao" -> stringResource(R.string.manage_site_key_ciweimao)
    else -> key
}
