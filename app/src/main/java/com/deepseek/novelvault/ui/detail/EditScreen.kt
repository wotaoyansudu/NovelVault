package com.deepseek.novelvault.ui.detail

import androidx.compose.foundation.layout.PaddingValues
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.components.PaperHeader
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.deepseek.novelvault.ui.components.PaperField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.ui.components.NovelCover
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing
import java.util.Locale

/**
 * 全屏编辑表单（纸书房 spec §5.3 / docs/01 FR-EDIT-02~08）。
 *
 * [novelId] 为 null 时是**新建模式**：用 [initial] 预填并走 NovelRepository.create；
 * 编辑模式忽略 [initial]，从 Room 读。两种模式共用同一份 NovelFormState 与 NovelValidator，
 * M4 添加页直接调用本函数即可，不复制第二份表单。
 * 保存成功只回调 [onSaved]（新/旧 id），由调用方决定回书架还是详情。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    novelId: Long?,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    onOpenExisting: (Long) -> Unit,
    modifier: Modifier = Modifier,
    initial: NovelDraft? = null,
    viewModel: EditViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalNovelColors.current
    var showDiscard by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(novelId, initial) { viewModel.initialize(novelId, initial) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditEvent.Saved -> onSaved(event.id)
            }
        }
    }

    fun requestClose() {
        if (state.saving) return
        if (state.hasChanges) showDiscard = true else onBack()
    }

    // 返回键与顶栏关闭同一逻辑：保存中不退出；有改动弹「放弃修改？」。
    BackHandler { requestClose() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            EditTopBar(
                isCreateMode = state.isCreateMode,
                onClose = ::requestClose,
            )
        },
        bottomBar = {
            Surface(color = colors.bg) {
                Column(
                    modifier = Modifier
                        .imePadding()
                        .padding(horizontal = paperInset(), vertical = 12.dp),
                ) {
                    PaperPrimaryButton(
                        text = if (state.saving) stringResource(R.string.edit_saving)
                            else if (state.isCreateMode) "加入书架" else "保存修改",
                        onClick = viewModel::save,
                        enabled = !state.saving && !state.loading && !state.notFound,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.loading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = colors.accent,
                )

                state.notFound -> Text(
                    text = stringResource(R.string.edit_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )

                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = paperInset()),
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    EditBasicFields(
                        state = state,
                        viewModel = viewModel,
                    )
                    EditContentFields(state = state, viewModel = viewModel)
                    EditReadingFields(state, viewModel) { showDatePicker = true }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showDatePicker) {
        val initialPickerMillis = state.form.finishedAt?.let { localDayStartToPickerUtcMillis(it) }
            ?: localDayStartToPickerUtcMillis(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialPickerMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        // D4：默认选中当前值/当天，直接点确定也一定写入日期。
                        pickerState.selectedDateMillis?.let(viewModel::setFinishedAtFromPicker)
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(R.string.edit_date_confirm), color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.edit_date_cancel), color = colors.textSecondary)
                }
            },
            // 对话框统一 spec §13：圆角 6、surface 底（M3 默认是 28dp + SurfaceContainerHigh）。
            shape = RoundedCornerShape(6.dp),
            colors = DatePickerDefaults.colors(containerColor = colors.surface),
        ) {
            DatePicker(state = pickerState, colors = DatePickerDefaults.colors(containerColor = colors.surface))
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = {
                Text(
                    text = stringResource(R.string.edit_discard_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.edit_discard_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscard = false
                        onBack()
                    },
                ) {
                    Text(stringResource(R.string.edit_discard_confirm), color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) {
                    Text(stringResource(R.string.edit_discard_cancel), color = colors.textSecondary)
                }
            },
            containerColor = colors.surface,
            shape = RoundedCornerShape(6.dp),
        )
    }

    state.duplicate?.let { duplicate ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDuplicate,
            title = {
                Text(
                    text = stringResource(R.string.edit_duplicate_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.edit_duplicate_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                val existing = duplicate.existingId
                if (existing != null) {
                    TextButton(
                        onClick = {
                            viewModel.dismissDuplicate()
                            onOpenExisting(existing)
                        },
                    ) {
                        Text(stringResource(R.string.edit_duplicate_view), color = colors.accent)
                    }
                } else {
                    TextButton(onClick = viewModel::dismissDuplicate) {
                        Text(stringResource(R.string.edit_duplicate_back), color = colors.accent)
                    }
                }
            },
            dismissButton = {
                if (duplicate.existingId != null) {
                    TextButton(onClick = viewModel::dismissDuplicate) {
                        Text(stringResource(R.string.edit_duplicate_back), color = colors.textSecondary)
                    }
                } else {
                    null
                }
            },
            containerColor = colors.surface,
            shape = RoundedCornerShape(6.dp),
        )
    }

    state.saveError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSaveError,
            title = {
                Text(
                    text = stringResource(R.string.edit_save_failed_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissSaveError) {
                    Text(stringResource(R.string.edit_error_dismiss), color = colors.accent)
                }
            },
            containerColor = colors.surface,
            shape = RoundedCornerShape(6.dp),
        )
    }
}

@Composable
private fun EditTopBar(isCreateMode: Boolean, onClose: () -> Unit) {
    PaperHeader(if (isCreateMode) "添加" else "编辑书籍", onClose)
}

@Composable
private fun EditBasicFields(
    state: EditUiState,
    viewModel: EditViewModel,
) {
    val colors = LocalNovelColors.current
    val form = state.form
    var titleFocused by remember { mutableStateOf(false) }
    var sourceMenu by remember { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.outline,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        cursorColor = colors.accent,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
    )
    val sourceName = state.sources.firstOrNull { it.id == form.sourceId }?.name
        ?: stringResource(R.string.edit_source_placeholder)

    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        NovelCover(
            title = form.title.ifBlank { "书" },
            coverFile = form.coverFile,
            coverUrl = form.coverUrl,
            width = 90.dp,
            height = 126.dp,
        )
    }
    FieldLabel(stringResource(R.string.edit_field_title))
    PaperField(
        textStyle = MaterialTheme.typography.bodyLarge,
        value = form.title,
        onValueChange = viewModel::onTitleChange,
        singleLine = true,
        isError = state.titleErrorVisible,
        supportingText = if (state.titleErrorVisible) {
            { Text(state.validation.titleError.orEmpty(), color = colors.danger) }
        } else {
            null
        },
        shape = RoundedCornerShape(7.dp),
        colors = fieldColors,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                if (titleFocused && !it.isFocused) viewModel.onTitleBlur()
                titleFocused = it.isFocused
            },
    )
    Spacer(modifier = Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            FieldLabel(stringResource(R.string.edit_field_author))
            PaperField(
                textStyle = MaterialTheme.typography.bodyLarge,
                value = form.author,
                onValueChange = viewModel::onAuthorChange,
                singleLine = true,
                shape = RoundedCornerShape(7.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Column(Modifier.weight(1f)) {
            FieldLabel(text = stringResource(R.string.edit_field_source))
            Box {
                FormSelector(sourceName) { sourceMenu = true }
                DropdownMenu(
                    expanded = sourceMenu,
                    onDismissRequest = { sourceMenu = false },
                    containerColor = colors.surface,
                ) {
                    state.sources.forEach { source ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = source.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (source.id == form.sourceId) colors.accent else colors.textPrimary,
                                )
                            },
                            onClick = {
                                viewModel.onSourceChange(source.id)
                                sourceMenu = false
                            },
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            FieldLabel("连载状态")
            var open by remember { mutableStateOf(false) }
            val choices = listOf(NovelStatus.SERIALIZING to stringResource(R.string.edit_status_serializing), NovelStatus.COMPLETED to stringResource(R.string.edit_status_completed),
                NovelStatus.UNKNOWN to stringResource(R.string.edit_status_unknown))
            Box {
                FormSelector(choices.firstOrNull { it.first == form.status }?.second ?: "未知") {
                    open = true
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surface) {
                    choices.forEach { (status, name) ->
                        DropdownMenuItem(text = { Text(name, style = MaterialTheme.typography.bodyLarge) }, onClick = {
                            viewModel.onStatusChange(status)
                            open = false
                        })
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            FieldLabel(stringResource(R.string.edit_field_word_count))
            PaperField(
                textStyle = MaterialTheme.typography.bodyLarge,
                value = form.wordCountText,
                onValueChange = viewModel::onWordCountChange,
                singleLine = true,
                suffix = { Text(stringResource(R.string.edit_word_unit), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                isError = state.validation.wordCountError != null,
                supportingText = when {
                    state.validation.wordCountError != null -> {
                        { Text(state.validation.wordCountError, color = colors.danger) }
                    }
                    form.wordCount != null -> {
                        { Text(stringResource(R.string.edit_word_preview, Formatters.formatWordCount(form.wordCount)), color = colors.textSecondary) }
                    }
                    else -> null
                },
                shape = RoundedCornerShape(7.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun FormSelector(value: String, onClick: () -> Unit) {
    val colors = LocalNovelColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        contentPadding = PaddingValues(horizontal = 11.dp),
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, colors.outline),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.textPrimary),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun EditReadingFields(state: EditUiState, viewModel: EditViewModel, onOpenDatePicker: () -> Unit) {
    val colors = LocalNovelColors.current
    val form = state.form
    FieldLabel("我的评分（10 分制，书架按五星显示）")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = form.rating?.toFloat() ?: 0f,
            onValueChange = { viewModel.onRatingChange(it.toDouble()) },
            valueRange = 0f..10f,
            steps = 19,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.outline,
            ),
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = if (form.rating == null) {
                stringResource(R.string.edit_rating_unrated)
            } else {
                String.format(Locale.ROOT, "%.1f", form.rating)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textPrimary,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.End,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // 见 RatingActionButton KDoc：M3 TextButton + heightIn 只改外层布局，真实触摸区仍是 40dp。
        RatingActionButton(
            text = stringResource(R.string.edit_rating_minus),
            color = colors.accent,
            onClick = { viewModel.adjustRating(-0.5) },
        )
        RatingActionButton(
            text = stringResource(R.string.edit_rating_plus),
            color = colors.accent,
            onClick = { viewModel.adjustRating(0.5) },
        )
        Spacer(modifier = Modifier.weight(1f))
        RatingActionButton(
            text = stringResource(R.string.edit_rating_clear),
            color = colors.textSecondary,
            onClick = viewModel::clearRating,
        )
    }
    Spacer(modifier = Modifier.height(14.dp))

    FieldLabel(text = stringResource(R.string.edit_field_finished))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = onOpenDatePicker,
            contentPadding = PaddingValues(horizontal = 11.dp),
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, colors.outline),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.textPrimary),
        ) {
            Text(
                text = form.finishedAt?.let { Formatters.formatDate(it) }
                    ?: stringResource(R.string.edit_date_placeholder),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start,
            )
            Icon(
                imageVector = Icons.Filled.DateRange,
                contentDescription = stringResource(R.string.edit_date_pick),
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (form.finishedAt != null) {
            TextButton(onClick = viewModel::clearFinishedAt) {
                Text(stringResource(R.string.edit_date_clear), color = colors.textSecondary)
            }
        }
    }
    state.validation.finishedAtWarning?.let { warning ->
        Text(
            text = warning,
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Spacer(modifier = Modifier.height(14.dp))

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditContentFields(state: EditUiState, viewModel: EditViewModel) {
    val colors = LocalNovelColors.current
    val form = state.form
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.outline,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        cursorColor = colors.accent,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
    )

    // 简介是多行文本：换行符是段落分隔（t27 抓取契约），输入/预填/恢复官方都不做 trim，
    // 否则段落会在编辑一圈后被压平（单测 IntroParagraphsTest 锁住这条）。
    FieldLabel(stringResource(R.string.edit_field_intro))
    PaperField(
        textStyle = MaterialTheme.typography.bodyLarge,
        value = form.introText,
        onValueChange = viewModel::onIntroChange,
        minLines = 3,

        maxLines = 4,
        shape = RoundedCornerShape(7.dp),
        colors = fieldColors,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 100.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(
                when (form.introSource) {
                    IntroSource.OFFICIAL -> R.string.edit_intro_official
                    IntroSource.CUSTOM -> R.string.edit_intro_custom
                    IntroSource.EMPTY -> R.string.edit_intro_empty
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
            modifier = Modifier.weight(1f),
        )
        if (form.introSource == IntroSource.CUSTOM && form.hasOfficialIntro) {
            TextButton(onClick = viewModel::restoreOfficialIntro) {
                Text(
                    text = stringResource(R.string.edit_intro_restore),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accent,
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    TagSelector(state, viewModel)
    Spacer(Modifier.height(14.dp))
    FieldLabel(stringResource(R.string.edit_field_review))
    PaperField(
        textStyle = MaterialTheme.typography.bodyLarge,
        value = form.review,
        onValueChange = viewModel::onReviewChange,
        placeholder = { Text(stringResource(R.string.edit_review_placeholder), style = MaterialTheme.typography.bodyLarge, color = colors.textTertiary) },
        minLines = 4,

        maxLines = 4,
        shape = RoundedCornerShape(7.dp),
        colors = fieldColors,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 100.dp),
    )
}

/**
 * 评分调整按钮（−0.5 / +0.5 / 清除）。
 *
 * 不用 TextButton：M3 1.3.2 的 TextButton 把调用方 modifier 加在 Surface **外层**，
 * 布局/无障碍节点会被 minimumInteractiveComponentSize 撑到 48dp，但指针输入由内层
 * 40dp 的按钮主体处理——所以 `Modifier.heightIn(min = 48.dp)` 在真机上真实触摸区仍
 * 只有 40.4dp（M8.5 qa 用「下边界外 8px 点击无效」实测证实）。这里按 StatusBadge /
 * 标签删除 × 的既有方案：外层 48dp Box 自己承载 clickable，内层只放视觉文本。
 * 宽度保底 58dp 对齐 M3 ButtonDefaults.MinWidth，保证水平位置与原来一致。
 */
@Composable
private fun RatingActionButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 58.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = LocalNovelColors.current.textSecondary,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}
