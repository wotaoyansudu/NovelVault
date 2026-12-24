package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.ui.components.paperInset
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.theme.LocalSizes
import com.deepseek.novelvault.ui.theme.LocalSpacing

/**
 * 书架搜索框（design/paper-study-spec.md §3：高 44、圆角 4、1dp 描边）。
 *
 * 交互按 FR-BROWSE-02：输入不触发查询，按回车（IME Search / 硬件 Enter）才提交；
 * 有内容时右侧出现 ×，点击清空输入并回到全库。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ShelfSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val sizes = LocalSizes.current
    val colors = LocalNovelColors.current
    val radius = LocalRadius.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val fieldDescription = stringResource(R.string.shelf_search_field_content_description)

    fun finishEditing() {
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = paperInset()),
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceVariant,

    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = sizes.searchHeight)
                .padding(start = spacing.m, end = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(spacing.s))
            Box(
                modifier = Modifier.weight(1f),
                // 占位与输入框同处一个 Box：默认 TopStart 会让占位偏上，垂直居中后两者基线一致。
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    // Compose 1.8.3 的 BasicTextField 单行行盒把基线放得比同 style 的 Text 低约 2dp
                    // （实测字形整体低 5px@2.625），占位补同样的偏移后才与输入文字基线一致。
                    Text(
                        text = stringResource(R.string.shelf_search_hint),
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,

                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            onCommit()
                            finishEditing()
                        },
                    ),
                    // 垂直高度交给 Row 的 44dp（spec 搜索框高）：占位与输入同为行盒居中，
                    // 不再给输入框单独加垂直 padding，否则占位与输入的基线会差约 2dp。
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                            if (isEnter && event.type == KeyEventType.KeyUp) {
                                onCommit()
                                finishEditing()
                                true
                            } else {
                                false
                            }
                        }
                        .semantics { contentDescription = fieldDescription },
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onClear()
                        finishEditing()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = stringResource(R.string.shelf_search_clear),
                        tint = colors.textTertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
