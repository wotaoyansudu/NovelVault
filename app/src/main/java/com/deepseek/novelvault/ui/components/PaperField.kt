package com.deepseek.novelvault.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.ui.theme.LocalNovelColors

/** 对齐预览的 11px 内边距，保留 Material 的焦点、错误信息及输入法行为。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperField(
    value: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle,
    colors: TextFieldColors,
    shape: Shape,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    isError: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    supportingText: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
) {
    val c = LocalNovelColors.current
    val interaction = remember { MutableInteractionSource() }
    Column {
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = singleLine,
            minLines = minLines, maxLines = if (singleLine) 1 else maxLines,
            modifier = modifier.heightIn(min = 48.dp),
            interactionSource = interaction, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            textStyle = textStyle.copy(color = c.textPrimary), cursorBrush = SolidColor(c.accent),
        ) { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value, innerTextField = inner, enabled = true, singleLine = singleLine,
                visualTransformation = VisualTransformation.None, interactionSource = interaction,
                isError = isError, colors = colors, placeholder = placeholder, suffix = suffix,
                contentPadding = PaddingValues(11.dp),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = true, isError = isError, interactionSource = interaction,
                        colors = colors, shape = shape, focusedBorderThickness = 1.dp,
                    )
                },
            )
        }
        if (supportingText != null) {
            ProvideTextStyle(MaterialTheme.typography.bodySmall) { supportingText() }
        }
    }
}
