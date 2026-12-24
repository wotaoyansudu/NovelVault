package com.deepseek.novelvault.ui.components

import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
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
import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.ui.theme.LocalNovelColors

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingDialog(
    current: Reading?,
    dismiss: () -> Unit,
    progressOnly: Boolean = false,
    save: (Reading) -> Unit,
) {
    val initial = current ?: Reading()
    var status by rememberSaveable { mutableIntStateOf(initial.state) }
    var chapter by rememberSaveable { mutableStateOf(initial.chapter.takeIf { it > 0 }?.toString().orEmpty()) }
    var total by rememberSaveable { mutableStateOf(initial.total.takeIf { it > 0 }?.toString().orEmpty()) }
    var reason by rememberSaveable { mutableStateOf(initial.reason.orEmpty()) }
    val n = chapter.ifEmpty { "0" }.toIntOrNull()
    val max = total.ifEmpty { "0" }.toIntOrNull()
    val valid = n != null && max != null && n >= 0 && (max == 0 || max >= n)
    val c = LocalNovelColors.current
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = c.bg,
        shape = RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(horizontal = paperInset()).padding(bottom = 20.dp)) {
            Text(if (current == null) "批量修改阅读状态" else if (progressOnly) "更新阅读进度" else "阅读状态",
                style = paperSectionStyle(), color = c.textPrimary)
            val fields = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
                focusedBorderColor = c.accent, unfocusedBorderColor = c.outline)
            val shape = RoundedCornerShape(7.dp)
            if (progressOnly) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("读到第几章", "总章节（选填）").forEachIndexed { index, title ->
                        Column(Modifier.weight(1f)) {
                            Text(title, Modifier.padding(top = 14.dp, bottom = 6.dp),
                                style = paperLabelStyle(), color = c.textSecondary)
                            PaperField(value = if (index == 0) chapter else total,
                                onValueChange = { if (index == 0) chapter = it else total = it },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true, shape = shape, colors = fields, modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (!valid) Text("请检查章节数，已读不能超过总数", color = c.danger)
            } else {
                var menu by remember { mutableStateOf(false) }
                Text("选择状态", Modifier.padding(top = 14.dp, bottom = 6.dp), style = paperLabelStyle(), color = c.textSecondary)
                Box {
                    Row(Modifier.fillMaxWidth().background(c.surface, shape).border(1.dp, c.outline, shape)
                        .clickable { menu = true }.heightIn(min = 48.dp).padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(Reading.labels[status], Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                            color = c.textPrimary)
                        Text("⌄", color = c.textSecondary)
                    }
                    DropdownMenu(menu, { menu = false }, containerColor = c.surface) {
                        Reading.labels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                                onClick = { status = index; menu = false })
                        }
                    }
                }
                if (status == Reading.DROPPED) {
                    Text("弃书原因（选填）", Modifier.padding(top = 14.dp, bottom = 6.dp),
                        style = paperLabelStyle(), color = c.textSecondary)
                    PaperField(value = reason, onValueChange = { reason = it.take(500) },
                        modifier = Modifier.fillMaxWidth(), shape = shape, colors = fields,
                        textStyle = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(13.dp))
            PaperPrimaryButton(if (progressOnly) "记录进度" else "保存", {
                val next = when {
                    !progressOnly -> status
                    max != null && max > 0 && n == max -> Reading.DONE
                    else -> Reading.READING
                }
                save(initial.copy(state = next, chapter = n ?: 0, total = max ?: 0, reason = reason))
                dismiss()
            }, Modifier.fillMaxWidth(), enabled = valid)
        }
    }
}

@Composable
fun ReadingPanel(value: Reading, update: ((Reading) -> Reading) -> Unit, rating: @Composable () -> Unit) {
    val c = LocalNovelColors.current
    var edit by rememberSaveable { mutableIntStateOf(0) }
    if (edit != 0) ReadingDialog(value, { edit = 0 }, progressOnly = edit == 2) { next ->
        update { next.copy(pinned = it.pinned) }
    }
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 5.dp)
        .background(Brush.linearGradient(listOf(c.surfaceVariant, c.sky)), shape)
        .border(1.dp, c.outline, shape)
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Reading.labels[value.state] + " ▾", Modifier.clickable { edit = 1 }, color = c.accent, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            val total = if (value.total > 0) " / ${value.total} 章" else ""
            Text("第 ${value.chapter} 章$total　›", Modifier.clickable { edit = 2 }, style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
        }
        if (value.total > 0) LinearProgressIndicator(
            drawStopIndicator = {}, gapSize = 0.dp, color = c.accent, trackColor = c.outline,
            progress = { value.chapter.toFloat() / value.total }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp))
        Spacer(Modifier.height(14.dp))
        rating()
    }
    if (value.state == Reading.DROPPED) {
        Row(Modifier.fillMaxWidth().clickable { edit = 1 }.heightIn(min = 53.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("弃书原因", color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(10.dp))
            Text(value.reason?.ifBlank { null } ?: "补充原因", Modifier.weight(1f), maxLines = 2,
                overflow = TextOverflow.Ellipsis, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            Text("›", color = c.textSecondary)
        }
        HorizontalDivider(color = c.outline)
    }
}
