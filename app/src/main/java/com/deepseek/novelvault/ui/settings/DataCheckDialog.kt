package com.deepseek.novelvault.ui.settings

import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.maint.IssueReport
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSpacing
import kotlinx.coroutines.launch

/**
 * 数据检查（docs/04 §11）：只读快照 + 两类可修复动作。
 *
 * 清理孤儿封面由 DataMaintenance → CoverStore 在 Room 事务外执行；
 * 重复书只列出（id + 书名），不提供自动合并。
 */
@Composable
fun DataCheckDialog(
    onDismiss: () -> Unit,
    viewModel: SettingsViewModel,
) {
    val colors = LocalNovelColors.current
    val spacing = LocalSpacing.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var report by remember { mutableStateOf<IssueReport?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            runCatching { viewModel.checkData() }
                .onSuccess { report = it; message = null }
                .onFailure {
                    // 检查失败与清理失败是两件事，文案分开，避免把读取错误说成清理错误。
                    message = context.getString(R.string.data_check_failed, it.message.orEmpty())
                    report = null
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun clean(
        action: suspend () -> Int,
        successRes: Int,
    ) {
        scope.launch {
            busy = true
            runCatching { action() }
                .onSuccess { count ->
                    message = context.getString(successRes, count)
                    report = runCatching { viewModel.checkData() }.getOrNull() ?: report
                }
                .onFailure { message = context.getString(R.string.data_check_clean_failed, it.message.orEmpty()) }
            busy = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.bg) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                com.deepseek.novelvault.ui.components.PaperHeader(stringResource(R.string.data_check_title), onDismiss)
                when {
                    loading -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = colors.accent)
                    }

                    report == null -> Column {
                        PaperPrimaryButton(stringResource(R.string.data_check_refresh), { message = null; refresh() },
                            Modifier.fillMaxWidth().padding(paperInset()))
                        Text(
                        // 失败时显示具体原因；成功检查一定返回报告，因此「暂无问题」只作兜底。
                        text = message ?: stringResource(R.string.data_check_empty),
                        style = paperMetaStyle(),
                        color = colors.textTertiary,
                        modifier = Modifier.padding(spacing.l),
                    )
                    }

                    else -> {
                        val current = report!!
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = paperInset(),
                                end = paperInset(),
                                bottom = spacing.l,
                            ),
                        ) {
                            item {
                                DataCheckSummary(
                                    report = current,
                                    message = message,
                                    spacing = spacing,
                                )
                            }
                            item { DataIssueRow(stringResource(R.string.data_check_orphan_links), current.orphanTagLinks.toString()) }
                            item {
                                DataIssueRow(
                                    label = stringResource(R.string.data_check_duplicates),
                                    value = stringResource(
                                        R.string.data_check_duplicate_groups,
                                        current.duplicateNovels.size,
                                        current.duplicateNovels.sumOf { it.novels.size },
                                    ),
                                )
                            }
                            item { DataIssueRow(stringResource(R.string.data_check_orphan_covers), current.orphanCovers.size.toString()) }
                            item { DataIssueRow(stringResource(R.string.data_check_missing_covers), current.missingCovers.size.toString()) }
                            item { DataIssueRow(stringResource(R.string.data_check_invalid_ratings), current.invalidRatings.size.toString()) }
                            item { DataIssueRow(stringResource(R.string.data_check_empty_titles), current.emptyTitles.size.toString()) }

                            if (current.duplicateNovels.isNotEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.data_check_note_duplicates),
                                        style = paperCaptionStyle(),
                                        color = colors.textTertiary,
                                        modifier = Modifier.padding(top = spacing.s),
                                    )
                                }
                                current.duplicateNovels.forEach { group ->
                                    item {
                                        Column(modifier = Modifier.padding(top = spacing.s)) {
                                            Text(
                                                text = group.titleNorm.ifBlank { "（空标题）" },
                                                style = paperMetaStyle(),
                                                color = colors.textSecondary,
                                            )
                                            group.novels.forEach { novel ->
                                                Text(
                                                    text = stringResource(
                                                        R.string.data_check_duplicate_item,
                                                        novel.id,
                                                        novel.title.ifBlank { "（无标题）" },
                                                    ),
                                                    style = paperMetaStyle(),
                                                    color = colors.textTertiary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (current.orphanCovers.isNotEmpty()) {
                                item {
                                    Text(
                                        text = current.orphanCovers.take(12).joinToString("\n"),
                                        style = paperCaptionStyle(),
                                        color = colors.textTertiary,
                                        modifier = Modifier.padding(top = spacing.s),
                                    )
                                }
                            }

                            if (current.missingCovers.isNotEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.data_check_note_missing),
                                        style = paperCaptionStyle(),
                                        color = colors.textTertiary,
                                        modifier = Modifier.padding(top = spacing.s),
                                    )
                                }
                            }
                            item {
                                PaperPrimaryButton(stringResource(R.string.data_check_refresh),
                                    { message = null; refresh() },
                                    Modifier.fillMaxWidth().padding(top = 13.dp), enabled = !busy)
                            }
                        }

                        if (current.orphanTagLinks > 0 || current.orphanCovers.isNotEmpty()) Row(
                            modifier = Modifier.fillMaxWidth().padding(spacing.l),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = {
                                    clean(viewModel::cleanOrphanTagLinks, R.string.data_check_cleaned_links)
                                },
                                enabled = !busy && current.orphanTagLinks > 0,
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.inverse,
                                    contentColor = colors.onInverse,
                                    disabledContainerColor = colors.outline,
                                    disabledContentColor = colors.textTertiary,
                                ),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(stringResource(R.string.data_check_clean_links), maxLines = 1)
                            }
                            Spacer(modifier = Modifier.width(spacing.s))
                            OutlinedButton(
                                onClick = {
                                    clean({ viewModel.cleanOrphanCovers(current) }, R.string.data_check_cleaned_covers)
                                },
                                enabled = !busy && current.orphanCovers.isNotEmpty(),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, colors.outline),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(stringResource(R.string.data_check_clean_covers), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataCheckSummary(
    report: IssueReport,
    message: String?,
    spacing: com.deepseek.novelvault.ui.theme.NovelVaultSpacing,
) {
    val colors = LocalNovelColors.current
    val unhealthy = !report.isHealthy()
    val issueKinds = listOf(
        report.orphanTagLinks > 0,
        report.duplicateNovels.isNotEmpty(),
        report.orphanCovers.isNotEmpty(),
        report.invalidRatings.isNotEmpty(),
        report.emptyTitles.isNotEmpty(),
    ).count { it }

    Column(modifier = Modifier.padding(top = spacing.l, bottom = spacing.s)) {
        Text(
            text = if (unhealthy) {
                stringResource(R.string.data_check_issues, issueKinds)
            } else {
                stringResource(R.string.data_check_healthy)
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (unhealthy) colors.danger else colors.accent,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.data_check_total,
                report.totalNovels,
                Formatters.formatDateTime(report.checkedAt),
            ),
            style = paperMetaStyle(),
            color = colors.textSecondary,
        )
        if (message != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = paperMetaStyle(),
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun DataIssueRow(label: String, value: String) {
    val colors = LocalNovelColors.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 53.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (value == "0" || value == "0 组 / 0 本") "正常 ✓" else value,
                style = paperMetaStyle(),
                color = colors.textSecondary,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.outline)
    }
}
