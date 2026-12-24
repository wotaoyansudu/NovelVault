package com.deepseek.novelvault.ui.manage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalSizes

/** 管理页顶栏：返回 + 标题 + 可选右侧文字动作（新增）。 */
@Composable
fun ManageTopBar(
    title: String,
    onBack: () -> Unit,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    com.deepseek.novelvault.ui.components.PaperHeader(title, onBack) {
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionText, style = MaterialTheme.typography.labelMedium, color = LocalNovelColors.current.accent)
            }
        }
    }
}

@Composable
fun ManageDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = LocalNovelColors.current.outline,
        modifier = Modifier.padding(horizontal = com.deepseek.novelvault.ui.components.paperInset()),
    )
}

@Composable
fun ManageEmpty(text: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = paperMetaStyle(),
            color = LocalNovelColors.current.textTertiary,
        )
    }
}

/** 单选目标行（迁移来源 / 合并目标）。 */
@Composable
fun ManageRadioRow(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalNovelColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
            if (detail != null) {
                Text(text = detail, style = paperMetaStyle(), color = colors.textSecondary)
            }
        }
    }
}

@Composable
fun manageErrorText(kind: ManageErrorKind): String = stringResource(kind.messageRes())
