package com.deepseek.novelvault.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import com.deepseek.novelvault.ui.components.Ink
import com.deepseek.novelvault.ui.components.InkIcon
import com.deepseek.novelvault.ui.components.paperMetaStyle
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.backup.BackupDocument
import com.deepseek.novelvault.data.backup.BackupPreview
import com.deepseek.novelvault.data.sync.GitHubRepoTarget
import com.deepseek.novelvault.data.sync.RepoIssue
import com.deepseek.novelvault.data.sync.SyncConfig
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSpacing
import kotlinx.coroutines.launch

/**
 * 设置页「GitHub 备份」分组（M6.6 / docs/03 §11）。
 *
 * 三段：状态行（未配置 / 已配置 / 上次同步）→ 只读目标 + Token → 三动作（测试连接/立即上传/从仓库恢复）。
 * 恢复不在这里直接写库：只把「已解析 + 已预览」的结果交给 SettingsScreen，复用导入确认对话框。
 */
@Composable
fun GitHubSyncSection(
    onRestoreReady: (BackupDocument, BackupPreview, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GitHubSyncViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val spacing = LocalSpacing.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var showTokenEditor by rememberSaveable { mutableStateOf(!state.hasToken) }
    // 草稿不放进 saved instance state：Token 明文不应被写进 Activity 快照。
    var tokenDraft by remember { mutableStateOf("") }
    var tokenTouched by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showUploadDialog by remember { mutableStateOf(false) }

    // 仓库草稿：初始为已保存值；保存成功后配置变化会把它同步成归一化后的 owner/repo。
    var repoDraft by rememberSaveable { mutableStateOf(state.config.repoFullName) }
    var repoTouched by remember { mutableStateOf(false) }
    LaunchedEffect(state.config.repoFullName) {
        repoDraft = state.config.repoFullName
        repoTouched = false
    }

    // 打开页面时若还没有 Token，直接展开输入框（引导）。
    LaunchedEffect(state.hasToken) {
        if (!state.hasToken) showTokenEditor = true
    }

    val tokenIssue = validateTokenDraft(tokenDraft)
    val actions = githubSyncActions(
        hasToken = state.hasToken,
        config = if (repoDraft.trim() == state.config.repoFullName) state.config else SyncConfig(),
        busy = state.busy,
        tokenIssue = if (showTokenEditor) tokenIssue else TokenIssue.NONE,
    )
    val status = githubSyncStatus(state.config, state.hasToken)
    val summary = summarizeLastSync(state.lastSync, System.currentTimeMillis())
    val repoValidation = GitHubRepoTarget.validate(repoDraft)
    val repoIssue = if (repoTouched) repoValidation.issue else RepoIssue.NONE
    // 有改动就允许点保存：非法/空值由 ViewModel 拒绝并提示，随后输入框回退到上次有效值。
    val canSaveRepo = state.busy == null && repoDraft.trim() != state.config.repoFullName
    val canResetRepo = state.busy == null &&
        state.config.repoFullName != SyncConfig.DEFAULT_REPO_FULL_NAME
    val showUntestedHint = state.hasToken && state.config.isConfigured &&
        state.config.repoFullName != state.testedRepoFullName

    Column(modifier = modifier.fillMaxWidth()) {
        com.deepseek.novelvault.ui.components.PaperSummary(
            stringResource(R.string.settings_group_github), stringResource(R.string.settings_github_subtitle))
        GitHubBackupGuide(state.config)
        Spacer(modifier = Modifier.height(spacing.s))
        val c = LocalNovelColors.current
        RepoTargetEditor(
            draft = repoDraft,
            issue = repoIssue,
            enabled = state.busy == null,
            canSave = canSaveRepo,
            canReset = canResetRepo,
            showUntestedHint = showUntestedHint,
            onDraftChange = {
                repoDraft = it
                repoTouched = true
            },
            onSave = {
                val previous = state.config.repoFullName
                val validation = viewModel.saveRepo(repoDraft)
                if (!validation.isValid) repoDraft = previous
                repoTouched = false
            },
            onReset = {
                viewModel.resetRepo()
                repoTouched = false
            },
        )
        GitHubFieldRow(
            label = stringResource(R.string.settings_github_branch),
            value = state.config.branch,
        )
        GitHubFieldRow(
            label = stringResource(R.string.settings_github_path),
            value = state.config.path,
            onClick = {
                val path = state.config.path
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("NovelVault", path)))
                    toast(context, context.getString(R.string.settings_github_copy_done, path))
                }
            },
        )

        Spacer(modifier = Modifier.height(spacing.xs))
        TokenBlock(
            enabled = state.busy == null,
            hasToken = state.hasToken,
            tokenMask = state.tokenMask,
            showEditor = showTokenEditor,
            draft = tokenDraft,
            issue = if (tokenTouched) tokenIssue else TokenIssue.NONE,
            canSave = actions.saveToken,
            canClear = actions.clearToken,
            onDraftChange = {
                tokenDraft = it
                tokenTouched = true
            },
            onSave = {
                if (viewModel.saveToken(tokenDraft) == TokenIssue.NONE) {
                    tokenDraft = ""
                    tokenTouched = false
                    showTokenEditor = false
                }
            },
            onCancelEdit = {
                tokenDraft = ""
                tokenTouched = false
                showTokenEditor = false
            },
            onChange = {
                tokenDraft = ""
                tokenTouched = false
                showTokenEditor = true
            },
            onClear = { showClearDialog = true },
        )

        Column(Modifier.fillMaxWidth()) {
            Text(
                if (status == GitHubSyncStatus.READY) stringResource(R.string.settings_github_status_ready, state.config.repoFullName)
                else stringResource(R.string.settings_github_status_unconfigured),
                style = paperMetaStyle(), color = c.textSecondary,
            )
            SyncActionButton(
                text = stringResource(R.string.settings_github_test),
                busy = state.busy == GitHubSyncAction.TEST_CONNECTION,
                enabled = actions.testConnection,
                modifier = Modifier.fillMaxWidth().padding(top = 13.dp),
                onClick = viewModel::testConnection,
            )
            SettingsSection("同步")
            SyncSummaryLine(summary)
            SyncActionButton(
                icon = Ink.CLOUD,
                text = stringResource(R.string.settings_github_upload),
                busy = state.busy == GitHubSyncAction.UPLOAD,
                enabled = actions.upload,
                modifier = Modifier.fillMaxWidth(),
                onClick = { showUploadDialog = true },
            )
            SyncActionButton(
                icon = Ink.FILE,
                text = stringResource(R.string.settings_github_restore),
                busy = state.busy == GitHubSyncAction.RESTORE,
                enabled = actions.restore,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        when (val outcome = viewModel.restore()) {
                            is RestoreOutcome.Ready -> onRestoreReady(
                                outcome.document,
                                outcome.preview,
                                outcome.sourceLabel,
                            )
                            is RestoreOutcome.Message -> viewModel.showFeedback(outcome.feedback)
                        }
                    }
                },
            )
        }

        if (!state.hasToken) {
            Text(
                text = stringResource(R.string.settings_github_token_required),
                style = MaterialTheme.typography.bodySmall,
                color = LocalNovelColors.current.textSecondary,
                modifier = Modifier.padding(top = spacing.xs),
            )
        }

        if (state.busy != null) {
            Row(
                modifier = Modifier.padding(top = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(
                    text = stringResource(R.string.settings_github_busy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SyncFeedback(
            feedback = state.feedback,
            config = state.config,
            modifier = Modifier.padding(top = spacing.xs),
        )
    }

    if (showUploadDialog) {
        UploadConfirmDialog(
            config = state.config,
            onDismiss = { showUploadDialog = false },
            onConfirm = {
                showUploadDialog = false
                viewModel.upload()
            },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.settings_github_clear_title)) },
            text = { Text(stringResource(R.string.settings_github_clear_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearToken()
                        tokenDraft = ""
                        tokenTouched = false
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_github_clear_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            // 与其它对话框统一（spec §13）：圆角 6、surface 底；原来用 M3 默认 28dp + SurfaceContainerHigh。
            shape = RoundedCornerShape(6.dp),
            containerColor = LocalNovelColors.current.surface,
        )
    }
}

@Composable
private fun SyncSummaryLine(summary: SyncSummary?) {
    val color = MaterialTheme.colorScheme
    if (summary == null) {
        Text(
            text = stringResource(R.string.settings_github_last_sync_none),
            style = MaterialTheme.typography.bodySmall,
            color = LocalNovelColors.current.textSecondary,
        )
        return
    }
    Text(
        text = stringResource(
            R.string.settings_github_last_sync,
            summary.timeText,
            stringResource(
                if (summary.success) R.string.settings_github_last_success
                else R.string.settings_github_last_failure,
            ),
            summary.sizeText,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = if (summary.success) color.onSurfaceVariant else color.error,
    )
    if (summary.message.isNotEmpty()) {
        Text(
            text = summary.message,
            style = MaterialTheme.typography.bodySmall,
            color = if (summary.success) color.onSurfaceVariant else color.error,
        )
    }
}

@Composable
private fun GitHubFieldRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val spacing = LocalSpacing.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = LocalNovelColors.current.textSecondary,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RepoTargetEditor(
    draft: String,
    issue: RepoIssue,
    enabled: Boolean,
    canSave: Boolean,
    canReset: Boolean,
    showUntestedHint: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val surface = LocalNovelColors.current.surface
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_github_repo), Modifier.padding(top = 6.dp, bottom = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = LocalNovelColors.current.textSecondary)
        OutlinedTextField(
            value = draft,
            textStyle = MaterialTheme.typography.bodyLarge,
            onValueChange = onDraftChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.settings_github_repo_hint)) },
            singleLine = true,
            enabled = enabled,
            isError = issue != RepoIssue.NONE,
            shape = RoundedCornerShape(7.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = LocalNovelColors.current.outline,
                focusedContainerColor = surface,
                unfocusedContainerColor = surface,
                disabledContainerColor = surface,
                errorContainerColor = surface,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            supportingText = if (issue != RepoIssue.NONE) {
                { Text(repoIssueText(issue)) }
            } else {
                null
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onReset, enabled = enabled && canReset) {
                Text(stringResource(R.string.settings_github_repo_reset))
            }
            TextButton(onClick = onSave, enabled = enabled && canSave) {
                Text(stringResource(R.string.settings_github_repo_save))
            }
        }
        if (showUntestedHint) {
            Text(
                text = stringResource(R.string.settings_github_repo_untested),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(spacing.xs))
    }
}

@Composable
private fun repoIssueText(issue: RepoIssue): String = when (issue) {
    RepoIssue.EMPTY -> stringResource(R.string.settings_github_repo_empty)
    RepoIssue.INVALID -> stringResource(R.string.settings_github_repo_invalid)
    RepoIssue.NONE -> ""
}

@Composable
private fun TokenBlock(
    enabled: Boolean,
    hasToken: Boolean,
    tokenMask: String?,
    showEditor: Boolean,
    draft: String,
    issue: TokenIssue,
    canSave: Boolean,
    canClear: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancelEdit: () -> Unit,
    onChange: () -> Unit,
    onClear: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val color = MaterialTheme.colorScheme
    if (hasToken && !showEditor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_github_token),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalNovelColors.current.textSecondary,
                )
                Text(
                    text = stringResource(
                        R.string.settings_github_token_saved,
                        tokenMask ?: "••••",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = color.onSurface,
                )
            }
            TextButton(onClick = onChange, enabled = enabled) {
                Text(stringResource(R.string.settings_github_token_change))
            }
            TextButton(onClick = onClear, enabled = canClear) {
                Text(
                    text = stringResource(R.string.settings_github_token_clear),
                    color = color.error,
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_github_token), Modifier.padding(top = 6.dp, bottom = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = LocalNovelColors.current.textSecondary)
        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.settings_github_token_hint)) },
            singleLine = true,
            enabled = enabled,
            visualTransformation = PasswordVisualTransformation(),
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = RoundedCornerShape(7.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = LocalNovelColors.current.outline,
                focusedContainerColor = LocalNovelColors.current.surface,
                unfocusedContainerColor = LocalNovelColors.current.surface,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = issue != TokenIssue.NONE,
            supportingText = {
                Text(
                    text = when (issue) {
                        TokenIssue.EMPTY -> stringResource(R.string.settings_github_token_empty)
                        TokenIssue.TOO_SHORT -> stringResource(
                            R.string.settings_github_token_too_short,
                            GITHUB_TOKEN_MIN_LENGTH,
                        )
                        TokenIssue.NONE -> stringResource(R.string.settings_github_token_security_hint)
                    },
                )
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (hasToken) {
                TextButton(onClick = onCancelEdit, enabled = enabled) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
            TextButton(onClick = onSave, enabled = canSave) {
                Text(stringResource(R.string.settings_github_token_save))
            }
        }
        Spacer(modifier = Modifier.height(spacing.xs))
    }
}

@Composable
private fun SyncActionButton(
    text: String,
    busy: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    icon: Ink? = null,
    onClick: () -> Unit,
) {
    val c = LocalNovelColors.current
    if (icon == null) {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, c.outline)) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text(text, style = MaterialTheme.typography.labelLarge,
                color = if (enabled) c.accent else c.textSecondary)
        }
        return
    }
    Row(modifier.heightIn(min = 53.dp).clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        InkIcon(icon, tint = c.star)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) c.textPrimary else c.textSecondary)
        if (busy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        else Text("›", style = MaterialTheme.typography.titleSmall, color = c.textSecondary)
    }
    HorizontalDivider(color = c.outline)
}

@Composable
private fun SyncFeedback(
    feedback: GitHubSyncFeedback?,
    config: SyncConfig,
    modifier: Modifier = Modifier,
) {
    if (feedback == null) return
    val color = MaterialTheme.colorScheme
    val successColor = color.primary
    val infoColor = color.onSurfaceVariant
    val errorColor = color.error

    when (feedback) {
        is GitHubSyncFeedback.Saved -> FeedbackText(
            stringResource(R.string.settings_github_token_saved_toast, feedback.mask),
            successColor,
            modifier,
        )
        GitHubSyncFeedback.Cleared -> FeedbackText(
            stringResource(R.string.settings_github_token_cleared),
            infoColor,
            modifier,
        )
        is GitHubSyncFeedback.Rejected -> FeedbackText(
            tokenIssueText(feedback.issue),
            errorColor,
            modifier,
        )
        is GitHubSyncFeedback.RepoSaved -> FeedbackText(
            stringResource(R.string.settings_github_repo_saved, feedback.repoFullName),
            successColor,
            modifier,
        )
        is GitHubSyncFeedback.RepoReset -> FeedbackText(
            stringResource(R.string.settings_github_repo_reset_done),
            infoColor,
            modifier,
        )
        is GitHubSyncFeedback.RepoRejected -> FeedbackText(
            repoIssueText(feedback.issue),
            errorColor,
            modifier,
        )
        is GitHubSyncFeedback.Connected -> FeedbackText(
            stringResource(
                R.string.settings_github_connected,
                feedback.connection.repoFullName,
                stringResource(
                    if (feedback.connection.private) R.string.settings_github_private
                    else R.string.settings_github_public,
                ),
                feedback.connection.defaultBranch ?: "—",
            ),
            successColor,
            modifier,
        )
        is GitHubSyncFeedback.Uploaded -> Column(modifier = modifier) {
            val context = LocalContext.current
            val info = feedback.info
            FeedbackText(
                text = if (info.commitSha.isNullOrBlank()) {
                    stringResource(
                        R.string.settings_github_upload_done_nosha,
                        formatFileSize(info.sizeBytes),
                        info.novelCount,
                    )
                } else {
                    stringResource(
                        R.string.settings_github_upload_done,
                        formatFileSize(info.sizeBytes),
                        info.novelCount,
                        info.commitSha.take(7),
                    )
                },
                color = successColor,
            )
            Text(
                text = stringResource(R.string.settings_github_open),
                style = MaterialTheme.typography.bodySmall,
                color = color.primary,
                modifier = Modifier.clickable { openGitHubFile(context, config) },
            )
        }
        GitHubSyncFeedback.NotUploaded -> FeedbackText(
            stringResource(R.string.settings_github_not_uploaded),
            infoColor,
            modifier,
        )
        is GitHubSyncFeedback.Failed -> Column(modifier = modifier) {
            Text(
                text = stringResource(syncErrorLabelRes(feedback.error.kind)),
                style = MaterialTheme.typography.bodySmall,
                color = errorColor,
            )
            Text(
                text = feedback.error.message,
                style = MaterialTheme.typography.bodySmall,
                color = errorColor,
            )
        }
    }
}

@Composable
private fun FeedbackText(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier,
    )
}

@Composable
private fun tokenIssueText(issue: TokenIssue): String = when (issue) {
    TokenIssue.EMPTY -> stringResource(R.string.settings_github_token_empty)
    TokenIssue.TOO_SHORT -> stringResource(
        R.string.settings_github_token_too_short,
        GITHUB_TOKEN_MIN_LENGTH,
    )
    TokenIssue.NONE -> ""
}

@Composable
private fun UploadConfirmDialog(
    config: SyncConfig,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_github_upload_confirm_title)) },
        text = {
            Text(
                stringResource(
                    R.string.settings_github_upload_confirm_message,
                    config.repoFullName,
                    config.path,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.settings_github_upload_start))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
        // 与其它对话框统一（spec §13）：圆角 6、surface 底。
        shape = RoundedCornerShape(6.dp),
        containerColor = LocalNovelColors.current.surface,
    )
}

private fun openGitHubFile(context: Context, config: SyncConfig) {
    val intent = Intent(Intent.ACTION_VIEW, githubFileUrl(config).toUri())
    try {
        context.startActivity(intent)
    } catch (error: ActivityNotFoundException) {
        Toast.makeText(context, R.string.settings_github_open_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
