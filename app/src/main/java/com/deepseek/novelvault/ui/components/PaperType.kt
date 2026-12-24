package com.deepseek.novelvault.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.ui.theme.LocalFontScale
import com.deepseek.novelvault.ui.theme.PaperFonts
import com.deepseek.novelvault.ui.theme.paperText

/** reports/paper-2.html：窄屏使用移动端边距及标题尺寸。 */
internal val LocalCompactPaper = staticCompositionLocalOf { false }

@Composable fun paperInset() = if (LocalCompactPaper.current) 15.dp else 19.dp
@Composable fun paperBrandStyle() = MaterialTheme.typography.headlineMedium
@Composable fun paperTitleStyle() = MaterialTheme.typography.titleMedium
@Composable fun paperSectionStyle() = MaterialTheme.typography.titleSmall
@Composable fun paperMetaStyle() = MaterialTheme.typography.bodySmall
@Composable fun paperCaptionStyle() = MaterialTheme.typography.labelSmall
@Composable fun paperBadgeStyle() = MaterialTheme.typography.labelSmall
@Composable fun paperLabelStyle() = MaterialTheme.typography.labelMedium
@Composable fun paperNumberStyle() = paperText(PaperFonts.numbers, 26f, 32f, true)
@Composable fun paperHeroStyle() = MaterialTheme.typography.headlineSmall.let {
    if (LocalCompactPaper.current) it.copy(fontSize = 21.sp, lineHeight = 25.2.sp) else it
}
@Composable fun paperProseStyle() = LocalFontScale.current.let {
    paperText(PaperFonts.body, 15f * it, 29.25f * it)
}
