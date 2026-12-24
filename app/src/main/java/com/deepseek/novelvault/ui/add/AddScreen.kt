package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.site.TitleMatch
import com.deepseek.novelvault.ui.components.PaperField
import com.deepseek.novelvault.ui.components.paperInset
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.ui.shelf.shortSourceLabel
import com.deepseek.novelvault.ui.components.PaperHeader
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.statusOrUnknown
import com.deepseek.novelvault.ui.components.NovelCover
import com.deepseek.novelvault.ui.components.StatusBadge
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperSectionStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.detail.EditScreen
import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import com.deepseek.novelvault.ui.detail.PaperSecondaryButton
import com.deepseek.novelvault.ui.theme.LocalNovelColors

/**
 * 添加页路由（M4/t8）。
 *
 * 一个 nav 条目内含两屏：先选来源/搜索/粘贴链接，预填好 [NovelDraft] 后直接复用
 * M3 的 [EditScreen] 新建模式（不复制第二份表单）；返回则回到添加页，保存则回书架。
 *
 * 预填草稿不走 nav 参数（NovelDraft 不是可序列化 nav 参数），而是在内存里传递；
 * 每次打开表单换一个 ViewModel key，避免上一次的表单状态沿用（EditViewModel 有 initialized 保护）。
 */
@Composable
fun AddRoute(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    onOpenExisting: (Long) -> Unit,
    viewModel: AddBookViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<NovelDraft?>(null) }
    var formSession by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(viewModel) {
        viewModel.openForm.collect { opened ->
            formSession += 1
            draft = opened
        }
    }

    val currentDraft = draft
    if (currentDraft == null) {
        androidx.activity.compose.BackHandler(enabled = state.searching || state.showResults || state.failure != null) {
            if (state.searching) viewModel.cancelSearch() else viewModel.changeKeyword()
        }
        AddScreen(
            state = state,
            onBack = onBack,
            onSelectSource = viewModel::selectSource,
            onKeywordChange = viewModel::updateKeyword,
            onSearch = viewModel::search,
            onSupplement = viewModel::supplementFanqie,
            onLinkChange = viewModel::updateLink,
            onParseLink = viewModel::parseLink,
            onCancel = viewModel::cancelSearch,
            onRetry = viewModel::retry,
            onChangeKeyword = viewModel::changeKeyword,
            onManual = viewModel::openManualForm,
            onPickCandidate = viewModel::selectCandidate,
        )
    } else {
        EditScreen(
            novelId = null,
            initial = currentDraft,
            onBack = { draft = null },
            onSaved = onSaved,
            onOpenExisting = onOpenExisting,
            viewModel = hiltViewModel(key = "add-form-" + formSession),
        )
    }
}

/** 添加页第一屏（纸书房 spec §5.1 顶栏 + §5.2 表单控件）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScreen(
    state: AddBookUiState,
    onBack: () -> Unit,
    onSelectSource: (Long?) -> Unit,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSupplement: () -> Unit,
    onLinkChange: (String) -> Unit,
    onParseLink: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onChangeKeyword: () -> Unit,
    onManual: () -> Unit,
    onPickCandidate: (BookCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNovelColors.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { AddTopBar(onBack = onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = paperInset())
                .padding(bottom = 32.dp),
        ) {
            if (state.loadingSources) {
                LoadingRow(text = stringResource(R.string.add_loading_sources))
                return@Column
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(9.dp))
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("自动获取", style = MaterialTheme.typography.labelMedium, color = colors.accent,
                    modifier = Modifier.weight(1f).background(colors.surface, RoundedCornerShape(6.dp))
                        .padding(vertical = 9.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton(onClick = onManual, modifier = Modifier.weight(1f)) { Text("手动录入", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary) }
            }
            Spacer(Modifier.height(2.dp))
            SourcePicker(state = state, onSelectSource = onSelectSource)
            Spacer(Modifier.height(16.dp))

            when (state.mode) {
                AddBookMode.SEARCH -> SearchInput(state = state, onKeywordChange = onKeywordChange, onSearch = onSearch)
                AddBookMode.PASTE_LINK -> LinkInput(state = state, onLinkChange = onLinkChange, onParseLink = onParseLink)
                AddBookMode.MANUAL_ONLY -> ManualOnlyEntry(onManual = onManual)
            }

            if (state.searching) {
                LoadingRow(
                    text = if (state.mode == AddBookMode.PASTE_LINK) {
                        stringResource(R.string.add_parsing, state.sourceName)
                    } else {
                        stringResource(R.string.add_searching, state.sourceName)
                    },
                    onCancel = onCancel,
                )
            }

            if (state.showKeywordBlank) {
                Text(
                    text = stringResource(R.string.add_keyword_blank),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (!state.searching && (state.failure != null || state.showResults) &&
                "fanqie" in AddBookModes.searchTargets(state.choice) &&
                state.keyword.length in 2..100 && !state.keyword.contains("://") &&
                state.candidates.none { it.siteKey == "fanqie" && TitleMatch.key(it.title) == TitleMatch.key(state.keyword) }
            ) {
                TextButton(onClick = onSupplement) { Text("将书名发给必应，补查番茄官网") }
            }

            state.failure?.let { failure ->
                FailurePanel(
                    failure = failure,
                    onRetry = onRetry,
                    onChangeKeyword = onChangeKeyword,
                    onManual = onManual,
                )
            }

            if (state.showResults) {
                Text(
                    text = stringResource(R.string.add_results_title, state.keyword, state.candidates.size),
                    style = paperSectionStyle(),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                )
                var limit by androidx.compose.runtime.remember(state.keyword, state.selectedSourceId) {
                    androidx.compose.runtime.mutableIntStateOf(8)
                }
                state.candidates.take(limit).forEach { candidate ->
                    CandidateRow(candidate = candidate, onPick = { onPickCandidate(candidate) })
                    HorizontalDivider(color = colors.outline)
                }
                if (state.candidates.size > limit) {
                    TextButton(onClick = { limit += 8 }) { Text("显示更多结果") }
                }
            }
        }
    }
}

@Composable
private fun AddTopBar(onBack: () -> Unit) {
    Box(Modifier.statusBarsPadding()) { PaperHeader("添加", onBack) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcePicker(state: AddBookUiState, onSelectSource: (Long?) -> Unit) {
    val colors = LocalNovelColors.current
    com.deepseek.novelvault.ui.detail.DetailSectionHeader(stringResource(R.string.add_source_pick))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(AddSourceOption.All) + state.sources).forEach { option ->
            val selected = state.selectedSourceId == option.id
            val label = if (option.isAll) stringResource(R.string.add_source_all) else option.name.shortSourceLabel()
            androidx.compose.material3.FilterChip(
                selected = selected, onClick = { onSelectSource(option.id) },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                shape = RoundedCornerShape(6.dp), border = null,
                colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceVariant, labelColor = colors.textSecondary,
                    selectedContainerColor = colors.tint, selectedLabelColor = colors.accent,
                ),
            )
        }
    }
    if (state.selectedSourceId == null) Text(stringResource(R.string.add_source_all_hint),
        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
}

@Composable
private fun SearchInput(
    state: AddBookUiState,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val colors = LocalNovelColors.current
    Text("书名或作品链接", color = colors.textSecondary, style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.height(5.dp))
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val submit = { focus.clearFocus(); onSearch() }
    PaperField(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(7.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface,
            unfocusedBorderColor = colors.outline, focusedBorderColor = colors.accent),
        value = state.keyword,
        onValueChange = onKeywordChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = {
            Text(
                text = stringResource(R.string.add_hint_search),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    PaperPrimaryButton(
        text = stringResource(if (state.keyword.contains("://")) R.string.add_action_parse else R.string.add_action_search),
        onClick = submit,
        enabled = state.canSubmitSearch,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LinkInput(
    state: AddBookUiState,
    onLinkChange: (String) -> Unit,
    onParseLink: () -> Unit,
) {
    val colors = LocalNovelColors.current
    OutlinedTextField(
        value = state.link,
        onValueChange = onLinkChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = {
            Text(
                text = stringResource(R.string.add_hint_link),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onParseLink() }),
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.link.isNotBlank() && !state.linkLooksValid) {
        Text(
            text = stringResource(R.string.add_link_invalid_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    Spacer(Modifier.height(12.dp))
    PaperPrimaryButton(
        text = stringResource(R.string.add_action_parse),
        onClick = onParseLink,
        enabled = state.canParseLink,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ManualOnlyEntry(onManual: () -> Unit) {
    val colors = LocalNovelColors.current
    Text(
        text = stringResource(R.string.add_manual_only_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(12.dp))
    PaperPrimaryButton(
        text = stringResource(R.string.add_action_manual),
        onClick = onManual,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LoadingRow(text: String, onCancel: (() -> Unit)? = null) {
    val colors = LocalNovelColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = colors.accent,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        if (onCancel != null) {
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.add_action_cancel), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FailurePanel(
    failure: AddFailure,
    onRetry: () -> Unit,
    onChangeKeyword: () -> Unit,
    onManual: () -> Unit,
) {
    val colors = LocalNovelColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surface)
            .padding(12.dp),
    ) {
        Text(
            text = failure.message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (failure.canRetry) {
                PaperSecondaryButton(text = stringResource(R.string.add_action_retry), onClick = onRetry)
            }
            if (failure.canChangeKeyword) {
                PaperSecondaryButton(
                    text = stringResource(R.string.add_action_change_keyword),
                    onClick = onChangeKeyword,
                )
            }
            if (failure.canFillManually) {
                PaperSecondaryButton(text = stringResource(R.string.add_action_manual), onClick = onManual)
            }
        }
    }
}

@Composable
private fun CandidateRow(candidate: BookCandidate, onPick: () -> Unit) {
    val colors = LocalNovelColors.current
    val sizes = LocalSizes.current
    val selectDescription = stringResource(R.string.add_candidate_select_description, candidate.title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 整行仍可点（点行也能选中）；右侧另有独立按钮实体，不是只有文字。
            .clickable(onClick = onPick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NovelCover(
            title = candidate.title,
            coverFile = null,
            coverUrl = candidate.coverUrl,
            width = 48.dp,
            height = 64.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.title,
                style = paperTitleStyle(),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.add_candidate_meta,
                    candidate.author ?: stringResource(R.string.add_candidate_unknown_author),
                    siteDisplayName(candidate.siteKey),
                ),
                style = paperMetaStyle(),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(status = candidate.statusOrUnknown().toDraftStatus())
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Formatters.formatWordCount(candidate.wordCount),
                    style = paperMetaStyle(),
                    color = colors.textSecondary,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = onPick,
            modifier = Modifier
                .heightIn(min = sizes.touchTarget)
                .widthIn(min = 64.dp)
                .semantics { contentDescription = selectDescription },
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, colors.accent),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colors.surface,
                contentColor = colors.accent,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.add_candidate_pick),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
        }
    }
}
