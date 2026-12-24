package com.deepseek.novelvault.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.ui.theme.LocalNovelColors

@Composable
internal fun PaperSummary(title: String, description: String, modifier: Modifier = Modifier) {
    val c = LocalNovelColors.current
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth().padding(top = 15.dp, bottom = 5.dp)
        .background(Brush.linearGradient(listOf(c.surfaceVariant, c.sky)), shape)
        .border(1.dp, c.outline, shape).padding(17.dp)) {
        Text(title, style = paperSectionStyle(), color = c.textPrimary)
        Text(description, Modifier.padding(vertical = 5.dp), style = paperMetaStyle(), color = c.textSecondary)
    }
}
