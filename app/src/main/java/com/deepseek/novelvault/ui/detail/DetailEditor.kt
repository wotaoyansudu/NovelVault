package com.deepseek.novelvault.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.ui.components.PaperField
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.components.paperSectionStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors

internal enum class DetailSheet { RATING, NOTE }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DetailEditor(kind: DetailSheet, model: DetailUiModel, vm: DetailViewModel,
    busy: Boolean, error: String?, dismiss: () -> Unit) {
    val c = LocalNovelColors.current
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() }, containerColor = c.bg,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = paperInset()).padding(bottom = 20.dp).imePadding()) {
            val rating = kind == DetailSheet.RATING
            Text(if (rating) "我的评分" else "读书记录", style = paperSectionStyle(), color = c.textPrimary)
            Spacer(Modifier.height(12.dp))
            if (error != null) Text(error, color = c.danger)
            if (rating) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (n in 1..10) {
                        val selected = model.rating == n.toDouble()
                        Text((n / 2.0).toString(),
                            Modifier.background(if (selected) c.tint else c.surfaceVariant, RoundedCornerShape(6.dp))
                                .clickable(enabled = !busy) { vm.saveStars(n / 2.0) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            color = if (selected) c.accent else c.textPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(13.dp))
                PaperSecondaryButton("清除评分", { if (!busy) vm.saveStars(null) }, Modifier.fillMaxWidth())
            } else {
                val saved by produceState(emptyList<String>(), model.id) { value = vm.tagNames() }
                var tags by rememberSaveable(model.id) { mutableStateOf<List<String>>(model.tags.toList()) }
                var review by rememberSaveable(model.id) { mutableStateOf(model.review.orEmpty()) }
                var message by remember { mutableStateOf<String?>(null) }
                TagSelector(tags, saved, message) { name ->
                    val form = NovelFormState(tags = tags)
                    val (added, result) = form.addTag(name)
                    tags = if (result == TagAddResult.Duplicate) form.removeTag(name).tags else added.tags
                    message = when (result) {
                        TagAddResult.LimitReached -> "标签最多 20 个"
                        is TagAddResult.Invalid -> result.message
                        else -> null
                    }
                }
                Text("我的评价", Modifier.padding(top = 14.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                PaperField(value = review, onValueChange = { review = it }, minLines = 4, maxLines = 7,
                    textStyle = MaterialTheme.typography.bodyLarge, shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
                        focusedBorderColor = c.accent, unfocusedBorderColor = c.outline))
                Spacer(Modifier.height(13.dp))
                PaperPrimaryButton("保存", { vm.saveNote(tags, review) }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
    }
}
