package com.deepseek.novelvault.ui.shelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.components.PaperBottomSheet
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperSectionStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 高级筛选抽屉（docs/03 §4 / docs/01 FR-BROWSE-04）。
 *
 * 规则（docs/03 §4 / v1.8）：来源/状态/标签只走书架筛选行 chip，本面板**不重复**；
 * 这里只保留评分/字数/入库区间/读完年份/仅手动。任何条件变化只改草稿并实时重算计数；
 * 点「查看 N 本结果」才应用并关闭；「重置」只清本面板的高级条件，不动 chip 维度。
 * 草稿与已生效条件分离，取消/下滑关闭不会误改书架。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfFilterSheet(
    draft: NovelFilter,
    nowMillis: Long,
    count: Int?,
    onDraftChange: (NovelFilter) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val radius = LocalRadius.current
    val colorScheme = MaterialTheme.colorScheme
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val maxHeight = with(LocalDensity.current) { (windowHeight * 0.8f).toDp() }

    var wordMinText by remember { mutableStateOf(formatWan(draft.wordMin)) }
    var wordMaxText by remember { mutableStateOf(formatWan(draft.wordMax)) }
    var dateTarget by remember { mutableStateOf<DateTarget?>(null) }

    val zone = ZoneId.systemDefault()
    val todayEnd = endOfDayMillis(Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate(), zone)
    val createdToText = when {
        draft.createdTo == null -> stringResource(R.string.shelf_filter_date_any)
        draft.createdTo == todayEnd -> stringResource(R.string.shelf_filter_date_today)
        else -> Formatters.formatDate(draft.createdTo, zone)
    }

    PaperBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.l)
                .padding(bottom = spacing.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.shelf_filter_title),
                    style = paperTitleStyle().copy(fontSize = 18.sp, lineHeight = 24.sp),
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        wordMinText = ""
                        wordMaxText = ""
                        onReset()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.shelf_filter_reset),
                        color = LocalNovelColors.current.accent,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shelf_filter_rating),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = draft.ratingMin?.let { String.format(Locale.ROOT, "%.1f", it) }
                        ?: stringResource(R.string.shelf_filter_rating_any),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurface,
                )
            }
            Slider(
                value = (draft.ratingMin ?: 0.0).toFloat(),
                onValueChange = { value ->
                    val snapped = (value * 2f).roundToInt() / 2f
                    onDraftChange(
                        draft.copy(ratingMin = if (snapped <= 0f) null else snapped.toDouble()),
                    )
                },
                valueRange = 0f..10f,
                steps = 19,
            )

            SectionTitle(text = stringResource(R.string.shelf_filter_words))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WordField(
                    value = wordMinText,
                    placeholder = stringResource(R.string.shelf_filter_words_min_hint),
                    onValueChange = { text ->
                        wordMinText = text
                        onDraftChange(draft.copy(wordMin = parseWan(text)))
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.shelf_filter_words_to),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.outline,
                    modifier = Modifier.padding(horizontal = spacing.s),
                )
                WordField(
                    value = wordMaxText,
                    placeholder = stringResource(R.string.shelf_filter_words_max_hint),
                    onValueChange = { text ->
                        wordMaxText = text
                        onDraftChange(draft.copy(wordMax = parseWan(text)))
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            SectionTitle(text = stringResource(R.string.shelf_filter_created))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DateField(
                    text = draft.createdFrom?.let { Formatters.formatDate(it) }
                        ?: stringResource(R.string.shelf_filter_date_any),
                    onClick = { dateTarget = DateTarget.FROM },
                    onClear = draft.createdFrom?.let { { onDraftChange(draft.copy(createdFrom = null)) } },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.shelf_filter_words_to),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.outline,
                    modifier = Modifier.padding(horizontal = spacing.s),
                )
                DateField(
                    text = createdToText,
                    onClick = { dateTarget = DateTarget.TO },
                    onClear = draft.createdTo?.let { { onDraftChange(draft.copy(createdTo = null)) } },
                    modifier = Modifier.weight(1f),
                )
            }

            SectionTitle(text = stringResource(R.string.shelf_filter_finished_year))
            var yearMenuOpen by remember { mutableStateOf(false) }
            Box(modifier = Modifier.fillMaxWidth()) {
                PickerField(
                    text = draft.finishedYear?.toString() ?: stringResource(R.string.shelf_filter_all),
                    onClick = { yearMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownMenu(
                    expanded = yearMenuOpen,
                    onDismissRequest = { yearMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.shelf_filter_all)) },
                        onClick = {
                            yearMenuOpen = false
                            onDraftChange(draft.copy(finishedYear = null))
                        },
                        leadingIcon = if (draft.finishedYear == null) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                    )
                    finishedYearOptions(nowMillis).forEach { year ->
                        DropdownMenuItem(
                            text = { Text(year.toString()) },
                            onClick = {
                                yearMenuOpen = false
                                onDraftChange(draft.copy(finishedYear = year))
                            },
                            leadingIcon = if (draft.finishedYear == year) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onDraftChange(draft.copy(manualOnly = !draft.manualOnly)) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = draft.manualOnly, onCheckedChange = null)
                Spacer(modifier = Modifier.width(spacing.s))
                Text(
                    text = stringResource(R.string.shelf_filter_manual_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(spacing.l))
            Button(
                onClick = onApply,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(radius.m),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = LocalNovelColors.current.inverse,
                    contentColor = LocalNovelColors.current.onInverse,
                ),
            ) {
                Text(
                    text = count?.let { stringResource(R.string.shelf_filter_apply_count, it) }
                        ?: stringResource(R.string.shelf_filter_apply_loading),
                    style = paperMetaStyle().copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }

    dateTarget?.let { target ->
        key(target) {
            val initialMillis = when (target) {
                DateTarget.FROM -> draft.createdFrom
                DateTarget.TO -> draft.createdTo
            }
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = initialMillis?.let { toUtcDateMillis(it) },
            )
            DatePickerDialog(
                onDismissRequest = { dateTarget = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { picked ->
                                onDraftChange(applyPickedDate(target, picked, draft))
                            }
                            dateTarget = null
                        },
                    ) {
                        Text(stringResource(R.string.shelf_filter_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dateTarget = null }) {
                        Text(stringResource(R.string.shelf_filter_cancel))
                    }
                },
                // 与其它对话框一致：圆角 6、surface 底；该日期选择器叠在筛选面板上，默认底色会发灰。
                shape = RoundedCornerShape(6.dp),
                colors = DatePickerDefaults.colors(containerColor = LocalNovelColors.current.surface),
            ) {
                DatePicker(
                    state = datePickerState,
                    colors = DatePickerDefaults.colors(containerColor = LocalNovelColors.current.surface),
                )
            }
        }
    }
}

private enum class DateTarget { FROM, TO }

@Composable
private fun SectionTitle(text: String) {
    val spacing = LocalSpacing.current
    Text(
        text = text,
        style = paperSectionStyle(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = spacing.l, bottom = spacing.s),
    )
}

@Composable
private fun WordField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(sanitizeNumber(raw)) },
        modifier = modifier,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.outline,
            )
        },
        trailingIcon = {
            Text(
                text = stringResource(R.string.shelf_filter_words_unit),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.bodySmall,
        shape = RoundedCornerShape(4.dp),
    )
}

@Composable
private fun DateField(
    text: String,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Surface(
        modifier = modifier.heightIn(min = 48.dp),
        shape = shape,
        color = Color.Transparent,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = spacing.m, end = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClear != null) {
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = stringResource(R.string.shelf_filter_date_clear),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerField(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Surface(
        modifier = modifier.heightIn(min = 48.dp),
        shape = shape,
        color = Color.Transparent,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = spacing.m, vertical = spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 万为单位的输入格式化：整万不带小数点，其余保留最多两位。 */
private fun formatWan(value: Int?): String {
    if (value == null) return ""
    if (value % 10_000 == 0) return (value / 10_000).toString()
    val text = String.format(Locale.ROOT, "%.2f", value / 10_000.0)
    return text.trimEnd('0').trimEnd('.')
}

/** 输入框过滤：只保留数字与一个小数点。 */
internal fun sanitizeNumber(raw: String): String {
    val filtered = raw.filter { it.isDigit() || it == '.' }
    val firstDot = filtered.indexOf('.')
    if (firstDot < 0) return filtered
    return filtered.substring(0, firstDot + 1) +
        filtered.substring(firstDot + 1).replace(".", "")
}

/** 「万」输入 → 字数；空/0 视为不限。 */
private fun parseWan(text: String): Int? {
    val value = text.toDoubleOrNull() ?: return null
    if (value <= 0.0) return null
    return (value * 10_000).roundToInt()
}

private fun Set<Long>.toggle(id: Long): Set<Long> = toMutableSet().apply {
    if (!add(id)) remove(id)
}

private fun applyPickedDate(
    target: DateTarget,
    pickedUtcMillis: Long,
    draft: NovelFilter,
): NovelFilter {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(pickedUtcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return when (target) {
        DateTarget.FROM -> draft.copy(
            createdFrom = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        DateTarget.TO -> draft.copy(
            createdTo = endOfDayMillis(date, zone),
        )
    }
}

/** 本地日期 → 日期选择器要求的「UTC 零点毫秒」。 */
private fun toUtcDateMillis(localMillis: Long): Long {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(localMillis).atZone(zone).toLocalDate()
    return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

private fun endOfDayMillis(date: LocalDate, zone: ZoneId): Long =
    date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1