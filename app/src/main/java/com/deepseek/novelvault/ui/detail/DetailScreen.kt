package com.deepseek.novelvault.ui.detail

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.deepseek.novelvault.ui.components.paperProseStyle
import androidx.compose.foundation.clickable
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.shelf.shortSourceLabel
import com.deepseek.novelvault.ui.components.PaperHeader
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.ui.components.NovelCover
import com.deepseek.novelvault.ui.components.StarRating
import com.deepseek.novelvault.ui.components.StatusBadge
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    novelId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalNovelColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()


    var sheet by rememberSaveable(novelId) { mutableStateOf<DetailSheet?>(null) }
    val restoredMessage = stringResource(R.string.detail_restored)
    val deleteFailedMessage = stringResource(R.string.detail_delete_failed)
    val openFailedMessage = stringResource(R.string.detail_open_source_failed)

    LaunchedEffect(novelId) { viewModel.initialize(novelId) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                DetailEvent.Deleted -> onDeleted()
                DetailEvent.Updated -> sheet = null
                DetailEvent.Restored -> snackbarHostState.showSnackbar(restoredMessage)
                is DetailEvent.Failed -> snackbarHostState.showSnackbar(event.message ?: deleteFailedMessage)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            DetailTopBar(
                pinned = state.model?.reading?.pinned,
                onPin = { viewModel.changeReading { it.copy(pinned = !it.pinned) } },
                onBack = onBack,
                onEdit = { state.model?.let { onEdit(it.id) } },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(colors.bg),
        ) {
            val model = state.model
            when {
                state.loading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = colors.accent,
                )

                state.notFound || model == null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.detail_not_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }

                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = paperInset()),
                ) {
                    Spacer(modifier = Modifier.height(14.dp))
                    sheet?.let { kind ->
                        DetailEditor(kind, model, viewModel, state.busy, state.error) {
                            viewModel.dismissError()
                            sheet = null
                        }
                    }
                    DetailHeader(model)
                    com.deepseek.novelvault.ui.components.ReadingPanel(model.reading, viewModel::changeReading) {
                        RatingRow(model) { sheet = DetailSheet.RATING }
                    }

                    DetailIntro(model = model, onRestoreOfficial = viewModel::restoreOfficialIntro)
                    DetailTags(model) { sheet = DetailSheet.NOTE }
                    DetailReview(model = model, onEdit = { sheet = DetailSheet.NOTE })
                    DetailBasicInfo(model)

                    Spacer(modifier = Modifier.height(13.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(13.dp)) {

                        if (model.canOpenSource) {
                            PaperSecondaryButton(
                                text = if (model.sourceUrl?.toUri()?.path.orEmpty().trim('/').isEmpty())
                                    "打开来源网站 ↗" else stringResource(R.string.detail_open_source),
                                onClick = {
                                    val opened = openInBrowser(context, model.sourceUrl)
                                    if (!opened) {
                                        scope.launch { snackbarHostState.showSnackbar(openFailedMessage) }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PaperSecondaryButton(
                            text = stringResource(R.string.detail_delete),
                            onClick = viewModel::requestDelete,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    state.deleteConfirm?.let { confirm ->
        ModalBottomSheet(onDismissRequest = viewModel::dismissDelete, containerColor = colors.bg,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = paperInset()).padding(bottom = 20.dp)) {
                Text(stringResource(R.string.detail_delete_dialog_title, confirm.title),
                    style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Text(stringResource(R.string.detail_delete_dialog_message), Modifier.padding(vertical = 13.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                PaperPrimaryButton(stringResource(R.string.detail_delete_confirm), viewModel::confirmDelete,
                    Modifier.fillMaxWidth(), enabled = !state.busy)
                TextButton(onClick = viewModel::dismissDelete, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.detail_cancel), color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun DetailTopBar(pinned: Boolean?, onPin: () -> Unit, onBack: () -> Unit, onEdit: () -> Unit) {
    val c = LocalNovelColors.current
    PaperHeader("书籍详情", onBack) {
        if (pinned != null) {
            Box(Modifier.clickable(onClick = onPin).padding(vertical = 12.dp, horizontal = 6.dp)) {
                Text(if (pinned) "取消置顶" else "置顶", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            Box(Modifier.clickable(onClick = onEdit).padding(vertical = 12.dp, horizontal = 6.dp)) {
                Text(stringResource(R.string.detail_edit), style = MaterialTheme.typography.bodyMedium, color = c.accent)
            }
        }
    }
}

@Composable
private fun DetailHeader(model: DetailUiModel) {
    val colors = LocalNovelColors.current

    val spacing = LocalSpacing.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        NovelCover(
            title = model.title,
            coverFile = model.coverFile,
            coverUrl = model.coverUrl,
            width = 100.dp,
            height = 136.dp,

        )
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.title,
                style = MaterialTheme.typography.headlineSmall.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                color = colors.textPrimary,

            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(
                    R.string.detail_author_source,
                    model.author ?: stringResource(R.string.detail_unknown_author),
                model.sourceName.shortSourceLabel(),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusBadge(status = model.status)
                Text(model.wordText, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }

        }
    }
}

@Composable
private fun RatingRow(model: DetailUiModel, onRate: () -> Unit) {
    val colors = LocalNovelColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("我的评分", Modifier.weight(1f), color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.clickable(onClick = onRate).height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            StarRating(rating = model.rating, starSize = 25.dp)
            Spacer(Modifier.width(12.dp))
            Text(ratingNumberText(model.rating?.div(2.0)), style = MaterialTheme.typography.labelLarge, color = colors.star)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailTags(model: DetailUiModel, edit: () -> Unit) {
    val colors = LocalNovelColors.current
    DetailSectionHeader("我的标签", trailing = { Text("修改", Modifier.clickable(onClick = edit), style = MaterialTheme.typography.labelLarge, color = colors.accent) })
    Column {

        if (model.tags.isEmpty()) {
            Text("暂无标签", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                model.tags.forEach { tag -> DetailTagChip(name = tag) }
            }
        }
    }
}

@Composable
private fun DetailBasicInfo(model: DetailUiModel) {
    DetailSectionHeader("阅读记录")
    listOf("加入书架" to model.createdAt, "最近阅读" to model.lastReadAt, "读完时间" to model.finishedAt)
        .forEach { (label, time) ->
            Text(label + "　" + (time?.let { Formatters.formatDate(it) } ?: "暂无"),
                style = MaterialTheme.typography.bodySmall, color = LocalNovelColors.current.textSecondary)
        }

}

@Composable
private fun DetailIntro(model: DetailUiModel, onRestoreOfficial: () -> Unit) {
    val colors = LocalNovelColors.current
    DetailSectionHeader(
        title = stringResource(R.string.detail_section_intro),
        trailing = if (model.introSource == IntroSource.CUSTOM) {
            {
                TextButton(onClick = onRestoreOfficial) {
                    Text(
                        text = stringResource(R.string.detail_restore_official),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent,
                    )
                }
            }
        } else {
            null
        },
    )
    if (model.hasIntro) {
        ExpandableBodyText(text = model.intro!!, collapsedMaxLines = 3)

    } else {
        Text(
            text = stringResource(R.string.detail_intro_empty),
            style = paperProseStyle(),
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun DetailReview(model: DetailUiModel, onEdit: () -> Unit) {
    val colors = LocalNovelColors.current
    DetailSectionHeader(stringResource(R.string.detail_section_review), trailing = { Text("写评价", Modifier.clickable(onClick = onEdit), style = MaterialTheme.typography.labelLarge, color = colors.accent) })

    if (model.hasReview) {
        ExpandableBodyText(text = model.review!!, collapsedMaxLines = 6)
    } else {
        Text(stringResource(R.string.detail_review_empty), Modifier.clickable(onClick = onEdit),
            style = com.deepseek.novelvault.ui.components.paperProseStyle(), color = colors.textPrimary)
    }
}

private fun openInBrowser(context: Context, url: String?): Boolean {
    if (url.isNullOrBlank() || url.toUri().scheme?.lowercase() !in setOf("https", "http")) return false
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        true
    }.getOrDefault(false)
}