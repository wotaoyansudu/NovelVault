package com.deepseek.novelvault.ui.detail

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.ui.theme.LocalNovelColors

import androidx.compose.ui.res.stringResource
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.NovelValidator

internal val starterTags = listOf("玄幻", "仙侠", "奇幻", "都市", "科幻", "悬疑", "历史", "轻小说", "校园", "冒险", "同人", "游戏")

internal fun tagOptions(selected: List<String>, saved: List<String>): List<String> =
    (saved + selected + starterTags).distinctBy(NovelValidator::tagNameForCompare)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagSelector(state: EditUiState, vm: EditViewModel) {
    TagSelector(state.form.tags, state.allTags, state.tagMessage, vm::toggleTag)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagSelector(chosen: List<String>, allTags: List<String>, message: String?, toggle: (String) -> Unit) {
    val c = LocalNovelColors.current
    var create by rememberSaveable { mutableStateOf(false) }
    var expand by rememberSaveable { mutableStateOf(false) }
    val options = remember(chosen, allTags) { tagOptions(chosen, allTags) }
    val selected = chosen.map(NovelValidator::tagNameForCompare).toSet()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.edit_field_tags), style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Text("  ${chosen.size} / 20", Modifier.weight(1f), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
        TextButton(contentPadding = PaddingValues(0.dp), onClick = { create = true }, enabled = chosen.size < NovelFormState.MAX_TAGS) {
            Text("＋ 新建标签", style = MaterialTheme.typography.labelMedium)
        }
    }
    val visible = if (expand) options else options.filterIndexed { index, name ->
        index < 12 || NovelValidator.tagNameForCompare(name) in selected
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        visible.forEach { name ->
            val checked = NovelValidator.tagNameForCompare(name) in selected
            FilterChip(
                selected = checked, onClick = { toggle(name) },
                label = { Text(if (checked) "✓ $name" else name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                shape = RoundedCornerShape(6.dp), border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = c.surfaceVariant, labelColor = c.textSecondary,
                    selectedContainerColor = c.tint, selectedLabelColor = c.accent,
                ),
            )
        }
    }
    if (options.size > 12) TextButton(contentPadding = PaddingValues(0.dp), onClick = { expand = !expand }) {
        Text(if (expand) "收起" else "查看全部 ${options.size} 个标签", style = MaterialTheme.typography.labelMedium)
    }
    message?.let { Text(it, color = c.danger) }
    if (create) NewTagDialog(allTags + chosen, { create = false }) { name ->
        toggle(name)
        create = false
    }
}

@Composable
internal fun NewTagDialog(existing: List<String>, close: () -> Unit, confirm: (String) -> Unit) {
    var raw by rememberSaveable { mutableStateOf("") }
    val result = NovelValidator.tagName(raw)
    val error = result.issues.firstOrNull()?.message ?: if (existing.any {
        NovelValidator.tagNameForCompare(it) == NovelValidator.tagNameForCompare(result.value)
    }) "标签已存在，请直接选择" else null
    AlertDialog(
        onDismissRequest = close, title = { Text("新建标签") },
        text = {
            OutlinedTextField(value = raw, onValueChange = { raw = it }, singleLine = true,
                label = { Text("标签名称") }, isError = raw.isNotEmpty() && error != null,
                supportingText = { Text(if (raw.isNotEmpty() && error != null) error else "每次新建一个标签，最多 20 字") })
        },
        confirmButton = { TextButton(enabled = error == null, onClick = { confirm(result.value) }) { Text("创建") } },
        dismissButton = { TextButton(onClick = close) { Text("取消") } },
    )
}
