package com.deepseek.novelvault.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 间距令牌（design/paper-study-spec.md §3）。
 * 统一走 CompositionLocal，页面不写魔法数字。
 */
@Immutable
data class NovelVaultSpacing(
    val xs: Dp = 7.dp,
    val s: Dp = 8.dp,
    val m: Dp = 12.dp,
    val l: Dp = 16.dp,
    val xl: Dp = 24.dp,
)

/** 圆角令牌：封面 2 / chip 4 / 按钮 6 / 底部抽屉 20（spec §3）。 */
@Immutable
data class NovelVaultRadius(
    val xs: Dp = 2.dp,
    val s: Dp = 7.dp,
    val m: Dp = 10.dp,
    val l: Dp = 20.dp,
)

/** 尺寸令牌（spec §3）。 */
@Immutable
data class NovelVaultSizes(
    val listItemHeight: Dp = 110.dp,
    val coverThumbWidth: Dp = 61.dp,
    val coverThumbHeight: Dp = 83.dp,
    val coverDetailWidth: Dp = 102.dp,
    val coverDetailHeight: Dp = 136.dp,
    val fabSize: Dp = 56.dp,
    val bottomBarHeight: Dp = 80.dp,
    val topBarHeight: Dp = 56.dp,
    val icon: Dp = 24.dp,
    val touchTarget: Dp = 48.dp,
    val searchHeight: Dp = 42.dp,
    val chipHeight: Dp = 32.dp,
    val badgeHeight: Dp = 22.dp,
    val buttonHeight: Dp = 48.dp,
    /** 列表分隔线左缩进到文字起点：16 + 56 + 12（spec §4.8）。 */
    val dividerIndent: Dp = 84.dp,
)

val LocalSpacing = staticCompositionLocalOf { NovelVaultSpacing() }
val LocalRadius = staticCompositionLocalOf { NovelVaultRadius() }
val LocalSizes = staticCompositionLocalOf { NovelVaultSizes() }