package com.deepseek.novelvault.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.ui.theme.LocalNovelColors

@Composable
fun PaperHeader(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val c = LocalNovelColors.current
    Box(Modifier.fillMaxWidth().height(59.dp).padding(horizontal = paperInset() - 7.dp)) {
        IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, androidx.compose.ui.res.stringResource(com.deepseek.novelvault.R.string.manage_back), tint = c.textPrimary)
        }
        Text(title, Modifier.align(Alignment.Center), style = if (LocalCompactPaper.current) paperTitleStyle() else paperSectionStyle(), color = c.textPrimary)
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = actions)
        HorizontalDivider(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp), color = c.outline)
    }
}
