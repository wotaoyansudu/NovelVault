package com.deepseek.novelvault.ui.theme

import com.deepseek.novelvault.ui.components.LocalCompactPaper
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * NovelVault「纸书房」主题入口（design/paper-study-spec.md）。
 *
 * @param darkTheme 是否使用深色配色，默认跟随系统；设置页可强制浅/深。
 * @param dynamicColor 兼容旧调用保留但已失效：纸书房是固定令牌，不再跟随壁纸取色。
 * @param fontScale 字号档位系数：小 0.9 / 标准 1.0 / 大 1.15；只缩放正文/辅助字号（见 Type.kt）。
 */
@Composable
fun NovelVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = true,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) NightColors else PaperColors

    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    CompositionLocalProvider(
        LocalCompactPaper provides (width < 390.dp),
        LocalFontScale provides fontScale,
        LocalNovelColors provides colors,
        LocalSpacing provides NovelVaultSpacing(),
        LocalRadius provides NovelVaultRadius(),
        LocalSizes provides NovelVaultSizes(),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) NovelVaultDarkColorScheme else NovelVaultLightColorScheme,
            typography = novelVaultTypography(fontScale),
            content = content,
        )
    }
}
