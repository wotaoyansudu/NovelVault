package com.deepseek.novelvault.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deepseek.novelvault.ui.components.PaperHeader
import com.deepseek.novelvault.ui.components.PaperSummary
import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import com.deepseek.novelvault.ui.components.paperInset
import androidx.core.content.edit
import com.deepseek.novelvault.ui.components.Ink
import com.deepseek.novelvault.ui.components.InkIcon
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.BuildConfig
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.backup.BackupDocument
import com.deepseek.novelvault.data.backup.BackupException
import com.deepseek.novelvault.data.backup.BackupPreview
import com.deepseek.novelvault.data.backup.ImportStrategy
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperSectionStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ImportUi(
    val fileName: String,
    val document: BackupDocument,
    val preview: BackupPreview,
    val strategy: ImportStrategy,
)

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenSources: () -> Unit = {},
    onOpenTags: () -> Unit = {},
    section: SettingsSectionPage = SettingsSectionPage.HOME,
    onBackup: () -> Unit = {},
    onGitHub: () -> Unit = {},
    closeSection: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val colors = LocalNovelColors.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sourceCount by viewModel.sourceCount.collectAsStateWithLifecycle(initialValue = 0)
    val tagCount by viewModel.tagCount.collectAsStateWithLifecycle(initialValue = 0)
    val context = LocalContext.current
    val shelf = remember(context) { context.getSharedPreferences("paper2", android.content.Context.MODE_PRIVATE) }
    var grid by remember { mutableStateOf(shelf.getBoolean("grid", false)) }
    val spacing = LocalSpacing.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showUpdates by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showDisclaimerDialog by remember { mutableStateOf(false) }
    var showVersionDialog by remember { mutableStateOf(false) }
    var showDataCheck by remember { mutableStateOf(false) }
    var importState by remember { mutableStateOf<ImportUi?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    val jsonFileName = remember { "novelvault-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".json" }
    val csvFileName = remember { "novelvault-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".csv" }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun export(uri: Uri, csv: Boolean) {
        scope.launch {
            try {
                val payload = if (csv) viewModel.exportCsv() else viewModel.exportJson()
                writeText(context, uri, payload.text)
                val name = displayName(context, uri)
                notify(context.getString(R.string.settings_export_done, payload.novelCount, name))
            } catch (error: Exception) {
                notify(context.getString(R.string.settings_export_failed, error.message.orEmpty()))
            }
        }
    }

    val jsonExporter = rememberLauncherForActivityResult(
        contract = LocalExport("application/json"),
    ) { uri -> uri?.let { export(it, csv = false) } }
    val csvExporter = rememberLauncherForActivityResult(
        contract = LocalExport("text/csv"),
    ) { uri -> uri?.let { export(it, csv = true) } }
    val importer = rememberLauncherForActivityResult(
        contract = LocalImport(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val text = readText(context, uri)
                val document = viewModel.parse(text)
                val preview = viewModel.preview(document)
                importState = ImportUi(
                    fileName = displayName(context, uri),
                    document = document,
                    preview = preview,
                    strategy = ImportStrategy.SKIP,
                )
            } catch (error: BackupException) {
                notify(error.message.orEmpty())
            } catch (error: Exception) {
                notify(context.getString(R.string.settings_import_failed, error.message.orEmpty()))
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (section != SettingsSectionPage.HOME) {
                com.deepseek.novelvault.ui.components.PaperHeader(
                    if (section == SettingsSectionPage.BACKUP) "本地导入与导出" else "GitHub 备份", closeSection)
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = paperInset()),
                contentPadding = PaddingValues(bottom = spacing.xl),
            ) {
                item {
                    if (section == SettingsSectionPage.HOME) {
                        Row(Modifier.fillMaxWidth().height(70.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("设置", style = com.deepseek.novelvault.ui.components.paperBrandStyle(),
                                modifier = Modifier.weight(1f))
                            com.deepseek.novelvault.ui.shelf.ThemeToggle()
                        }
                    }
                }
                if (section == SettingsSectionPage.HOME) {
                    item { SettingsSection(stringResource(R.string.settings_group_appearance)) }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_theme),
                            value = stringResource(themeLabel(settings.themeMode)),
                            onClick = { showThemeDialog = true },
                        )
                    }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_font_scale),
                            value = stringResource(fontLabel(settings.fontScale)),
                            onClick = { showFontDialog = true },
                        )
                    }
                    item {
                        SettingsRow("默认书架", {
                            grid = !grid
                            shelf.edit { putBoolean("grid", grid) }
                        }, value = if (grid) "封面网格" else "列表")
                    }
                    item { SettingsSection(stringResource(R.string.settings_group_content)) }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_sources),
                            value = stringResource(R.string.settings_sources_subtitle, sourceCount),
                            onClick = onOpenSources,
                        )
                    }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_tags),
                            value = stringResource(R.string.settings_tags_subtitle, tagCount),
                            onClick = onOpenTags,
                        )
                    }

                    item { SettingsSection(stringResource(R.string.settings_group_data)) }
                    item { SettingsRow("本地导入与导出", onBackup, value = "JSON / CSV") }
                    item { SettingsRow("GitHub 备份", onGitHub, value = "私密仓库") }
                    item { SettingsRow(stringResource(R.string.settings_check_data), { showDataCheck = true }, value = stringResource(R.string.settings_check_data_hint)) }
                } else if (section == SettingsSectionPage.BACKUP) {
                    item { SettingsSection("本地导出") }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_export_json),
                            value = stringResource(R.string.settings_export_json_hint),
                            onClick = { jsonExporter.launch(jsonFileName) },
                        )
                    }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_export_csv),
                            value = stringResource(R.string.settings_export_csv_hint),
                            onClick = { csvExporter.launch(csvFileName) },
                        )
                    }
                    item { SettingsSection("恢复书架") }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_import),
                            value = stringResource(R.string.settings_import_hint),
                            onClick = { importer.launch(arrayOf("application/json")) },
                        )
                    }
                    item {
                        Text(
                            "换机时请先导出 JSON，再把文件复制到新设备导入。CSV 仅供表格查看。备份包含封面网址，恢复后需联网下载封面。",
                            style = paperMetaStyle(), color = colors.textSecondary,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    item {
                        GitHubSyncSection(
                            onRestoreReady = { document, preview, label ->
                                // 复用文件导入的预览对话框：三策略与导入结果一致（docs/03 §11/§12）。
                                importState = ImportUi(
                                    fileName = label,
                                    document = document,
                                    preview = preview,
                                    strategy = ImportStrategy.SKIP,
                                )
                            },
                        )
                    }

                }
                if (section == SettingsSectionPage.HOME) {
                    item { SettingsSection(stringResource(R.string.settings_group_about)) }
                    item { SettingsRow("检查更新", { showUpdates = true }, value = "GitHub Releases") }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_version),
                            value = "纸墨书房 · ${BuildConfig.VERSION_NAME}",
                            onClick = { showVersionDialog = true },
                        )
                    }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_licenses),
                            onClick = { showLicensesDialog = true },
                        )
                    }
                    item {
                        SettingsRow(
                            title = stringResource(R.string.settings_disclaimer),
                            onClick = { showDisclaimerDialog = true },
                        )
                    }
                }
            }
        }
    }

    if (showThemeDialog) ThemeDialog(viewModel) { showThemeDialog = false }
    if (showUpdates) UpdateDialog { showUpdates = false }

    if (showFontDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_font_scale),
            options = listOf(
                stringResource(R.string.settings_font_small) to (settings.fontScale == FontScale.SMALL),
                stringResource(R.string.settings_font_standard) to (settings.fontScale == FontScale.STANDARD),
                stringResource(R.string.settings_font_large) to (settings.fontScale == FontScale.LARGE),
            ),
            onSelect = { index ->
                viewModel.setFontScale(FontScale.entries[index])
                showFontDialog = false
            },
            onDismiss = { showFontDialog = false },
        )
    }
    if (showVersionDialog) {
        TextDialog(
            title = stringResource(R.string.settings_version),
            text = stringResource(R.string.settings_version_dialog, BuildConfig.VERSION_NAME),
            onDismiss = { showVersionDialog = false },
        )
    }
    if (showLicensesDialog) {
        TextDialog(
            title = stringResource(R.string.settings_licenses),
            text = stringResource(R.string.settings_licenses_body),
            onDismiss = { showLicensesDialog = false },
        )
    }
    if (showDisclaimerDialog) {
        TextDialog(
            title = stringResource(R.string.settings_disclaimer),
            text = stringResource(R.string.settings_disclaimer_body),
            onDismiss = { showDisclaimerDialog = false },
        )
    }
    if (showDataCheck) {
        DataCheckDialog(
            onDismiss = { showDataCheck = false },
            viewModel = viewModel,
        )
    }

    importState?.let { state ->
        ImportPreviewDialog(
            state = state,
            importing = importing,
            error = importError,
            onStrategyChange = { strategy -> importState = state.copy(strategy = strategy) },
            onConfirm = {
                importError = null
                importing = true
                scope.launch {
                    try {
                        val result = viewModel.import(state.document, state.strategy)
                        notify(
                            context.getString(
                                R.string.settings_import_done,
                                result.created,
                                result.updated,
                                result.skipped,
                            ),
                        )
                        importState = null
                    } catch (error: BackupException) {
                        importError = error.message.orEmpty()
                    } catch (error: Exception) {
                        importError = context.getString(R.string.settings_import_failed, error.message.orEmpty())
                    } finally {
                        importing = false
                    }
                }
            },
            onDismiss = { if (!importing) { importError = null; importState = null } },
        )
    }
}

@Composable
internal fun SettingsSection(title: String) {
    com.deepseek.novelvault.ui.detail.DetailSectionHeader(title)
}

@Composable
internal fun SettingsDivider() {
    val spacing = LocalSpacing.current
    HorizontalDivider(
        modifier = Modifier.padding(top = spacing.m, bottom = spacing.xs),
        color = LocalNovelColors.current.outline,
    )
}

@Composable
private fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    value: String? = null,
) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 53.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val symbol = when (title) {
            "主题" -> Ink.MOON
            "字号" -> Ink.TYPE
            "默认书架" -> Ink.GRID
            "来源管理" -> Ink.FOLDER
            "标签管理" -> Ink.TAG
            "本地导入与导出", "导出 JSON", "导出 CSV" -> Ink.FILE
            "导入 JSON" -> Ink.FOLDER
            "GitHub 备份", "检查更新" -> Ink.CLOUD
            "检查数据" -> Ink.BATCH
            "关于书迹" -> Ink.SHELF
            else -> null
        }
        if (symbol != null) {
            InkIcon(symbol, tint = colors.star)
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = paperMetaStyle(),
                    color = colors.textSecondary,
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = paperMetaStyle(),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = spacing.s),
            )
        }
        Text(
            text = "›",
            style = paperTitleStyle(),
            color = colors.textTertiary,
            modifier = Modifier.padding(start = spacing.s),
        )
    }
    HorizontalDivider(color = colors.outline)
}

@Composable
internal fun ThemeDialog(vm: SettingsViewModel, dismiss: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    ChoiceDialog(
        title = "外观主题",
        options = ThemeMode.entries.map { stringResource(themeLabel(it)) to (settings.themeMode == it) },
        onSelect = { index ->
            vm.setThemeMode(ThemeMode.entries[index])
            dismiss()
        },
        onDismiss = dismiss,
    )
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.paperDialogBorder(),
        shape = RoundedCornerShape(6.dp),
        containerColor = LocalNovelColors.current.surface,
        tonalElevation = 0.dp,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { index, (label, selected) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { onSelect(index) })
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun TextDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.paperDialogBorder(),
        shape = RoundedCornerShape(6.dp),
        containerColor = LocalNovelColors.current.surface,
        tonalElevation = 0.dp,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.height(360.dp)) {
                item { Text(text, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}

@Composable
private fun ImportPreviewDialog(
    state: ImportUi,
    importing: Boolean,
    error: String?,
    onStrategyChange: (ImportStrategy) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalNovelColors.current
    var expanded by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = c.bg) {
            Column(Modifier.safeDrawingPadding()) {
                PaperHeader(stringResource(R.string.settings_import_preview), onDismiss)
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = paperInset())) {
                    PaperSummary(
                        stringResource(R.string.settings_import_file, state.fileName),
                        stringResource(R.string.settings_import_total, state.document.novels.size) + " · " +
                            stringResource(R.string.settings_import_counts, state.preview.validCount,
                                state.preview.conflictCount, state.preview.invalidCount),
                    )
                    Text(stringResource(R.string.settings_import_strategy), Modifier.padding(top = 14.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Box {
                        val options = strategyOptions()
                        OutlinedButton(onClick = { expanded = true }, enabled = !importing,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(7.dp), contentPadding = PaddingValues(11.dp),
                            border = BorderStroke(1.dp, c.outline),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = c.surface, contentColor = c.textPrimary)) {
                            Text(stringResource(options.first { it.first == state.strategy }.second),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text("⌄", color = c.textSecondary)
                        }
                        DropdownMenu(expanded, { expanded = false }, containerColor = c.surface) {
                            options.forEach { (strategy, label) ->
                                DropdownMenuItem(text = { Text(stringResource(label), style = MaterialTheme.typography.bodyLarge) },
                                    onClick = { onStrategyChange(strategy); expanded = false })
                            }
                        }
                    }
                    state.preview.issues.firstOrNull()?.let { issue ->
                        Text(stringResource(R.string.settings_import_issue, issue.novelIndex, issue.message),
                            color = c.danger, style = paperMetaStyle())
                    }
                    if (error != null) Text(error, color = c.danger, style = paperMetaStyle())
                    Spacer(Modifier.height(13.dp))
                    PaperPrimaryButton(if (importing) "正在导入…" else stringResource(R.string.settings_import_start),
                        onConfirm, Modifier.fillMaxWidth(), enabled = !importing)
                    TextButton(onClick = onDismiss, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            }
        }
    }
}

/** 设置页对话框统一：6dp 圆角、1dp outline、无阴影（docs/03 §13）。 */
@Composable
private fun Modifier.paperDialogBorder(): Modifier {
    val colors = LocalNovelColors.current
    return border(1.dp, colors.outline, RoundedCornerShape(6.dp))
}

private fun strategyOptions(): List<Pair<ImportStrategy, Int>> = listOf(
    ImportStrategy.SKIP to R.string.settings_strategy_skip,
    ImportStrategy.OVERWRITE to R.string.settings_strategy_overwrite,
    ImportStrategy.CREATE_NEW to R.string.settings_strategy_create_new,
)

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

private fun fontLabel(scale: FontScale): Int = when (scale) {
    FontScale.SMALL -> R.string.settings_font_small
    FontScale.STANDARD -> R.string.settings_font_standard
    FontScale.LARGE -> R.string.settings_font_large
}

private class LocalExport(mime: String) : ActivityResultContracts.CreateDocument(mime) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private class LocalImport : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private suspend fun writeText(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(uri)?.use { stream ->
        stream.write(text.toByteArray(Charsets.UTF_8))
    } ?: error("无法打开导出文件")
}

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        stream.reader(Charsets.UTF_8).readText()
    } ?: error("无法读取导入文件")
}

private fun displayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.let { return it }
            }
        }
    return uri.lastPathSegment ?: "backup.json"
}
enum class SettingsSectionPage { HOME, BACKUP, GITHUB }
