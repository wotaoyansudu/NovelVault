package com.deepseek.novelvault.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.ui.theme.LocalFontScale

/**
 * 把 docs/03 §1.2 里写死的 sp 值按当前字号档位（小 0.9 / 标准 1.0 / 大 1.15）缩放。
 *
 * 主题里的六个字号角色已经由 novelVaultTypography(fontScale) 统一缩放；
 * 只有 docs 单独指定的尺寸（如封面首字 20sp）需要走这里，避免页面里各写一份乘系数。
 */
@Composable
internal fun scaledSp(value: Float): TextUnit = (value * LocalFontScale.current).sp
