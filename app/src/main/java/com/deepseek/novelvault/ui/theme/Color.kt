package com.deepseek.novelvault.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 「纸书房」色彩令牌（design/paper-study-spec.md §1）。
 *
 * 全应用唯一允许出现十六进制色值的地方：页面与组件只读
 * [MaterialTheme.colorScheme] 与本文件的 [LocalNovelColors]。
 * 深浅两套都是暖色纸感，禁止纯黑 #000 / 纯白 #FFF。
 */
@Immutable
data class NovelVaultColors(
    val bg: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val tint: Color,
    val sky: Color,
    val outline: Color,
    val outlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val star: Color,
    /** 实心 chip / 选中徽标底色。 */
    val inverse: Color,
    /** inverse 底上的文字色。 */
    val onInverse: Color,
    val danger: Color,
    /** 无封面占位首字（浅色 #8A7355 / 深色 accent）。 */
    val coverInitial: Color,
    /**
     * 「未知」徽标文字：状态类信息必须可读（用户裁定 D14，≥4.5:1），
     * 因此不复用 textTertiary（浅 2.71:1 / 深 4.25:1），单独给一档更深的文字色。
     */
    val statusUnknownText: Color,
)

/** 浅色（纸）。 */
val PaperColors: NovelVaultColors = NovelVaultColors(
    bg = Color(0xFFFBF7EF),
    surface = Color(0xFFFFFAF1),
    surfaceVariant = Color(0xFFF2E9DA),
    tint = Color(0xFFF1DDC5),
    sky = Color(0xFFEDE0C9),
    outline = Color(0xFFE1D5C3),
    outlineStrong = Color(0xFFC9B79A),
    textPrimary = Color(0xFF2F271F),
    textSecondary = Color(0xFF736452),
    textTertiary = Color(0xFF736452),
    accent = Color(0xFFA53D25),
    star = Color(0xFF995A22),
    inverse = Color(0xFFA53D25),
    onInverse = Color(0xFFFBF7EF),
    danger = Color(0xFFA33B3B),
    coverInitial = Color(0xFF8A7355),
    // #6B5A42 on #F2E9DA = 5.35:1（WCAG AA 正文门槛 4.5:1）。
    statusUnknownText = Color(0xFF6B5A42),
)

/** 深色（灯下旧书）。 */
val NightColors: NovelVaultColors = NovelVaultColors(
    bg = Color(0xFF191B1C),
    surface = Color(0xFF212324),
    surfaceVariant = Color(0xFF292A29),
    tint = Color(0xFF47382B),
    sky = Color(0xFF38342D),
    outline = Color(0xFF3F3E39),
    outlineStrong = Color(0xFF675B49),
    textPrimary = Color(0xFFF4E8D2),
    textSecondary = Color(0xFFBDB09E),
    textTertiary = Color(0xFFBDB09E),
    accent = Color(0xFFEFBC78),
    star = Color(0xFFE9B672),
    inverse = Color(0xFFEFBC78),
    onInverse = Color(0xFF191B1C),
    danger = Color(0xFFD08A8A),
    coverInitial = Color(0xFFEFBC78),
    // #BDB09E on #292A29 = 5.26:1。
    statusUnknownText = Color(0xFFBDB09E),
)

val LocalNovelColors = staticCompositionLocalOf { PaperColors }

/**
 * M3 语义槽位映射：Material 组件（Dialog/TextField/Menu…）统一吃这套，
 * 避免 M2.5 之后还残留旧的青竹/紫色。
 */
internal val NovelVaultLightColorScheme: ColorScheme = lightColorScheme(
    primary = PaperColors.accent,
    onPrimary = PaperColors.bg,
    primaryContainer = PaperColors.surfaceVariant,
    onPrimaryContainer = PaperColors.textPrimary,
    secondary = PaperColors.textSecondary,
    onSecondary = PaperColors.bg,
    secondaryContainer = PaperColors.surfaceVariant,
    onSecondaryContainer = PaperColors.textPrimary,
    tertiary = PaperColors.star,
    onTertiary = PaperColors.bg,
    background = PaperColors.bg,
    onBackground = PaperColors.textPrimary,
    surface = PaperColors.bg,
    onSurface = PaperColors.textPrimary,
    surfaceVariant = PaperColors.surfaceVariant,
    onSurfaceVariant = PaperColors.textSecondary,
    outline = PaperColors.outline,
    outlineVariant = PaperColors.outline,
    error = PaperColors.danger,
    onError = PaperColors.bg,
    errorContainer = PaperColors.surfaceVariant,
    onErrorContainer = PaperColors.danger,
    inverseSurface = PaperColors.inverse,
    inverseOnSurface = PaperColors.onInverse,
    inversePrimary = PaperColors.accent,
    scrim = Color(0x66000000),
    surfaceTint = PaperColors.accent,
    surfaceBright = PaperColors.bg,
    surfaceDim = PaperColors.surfaceVariant,
    surfaceContainerLowest = PaperColors.bg,
    surfaceContainerLow = PaperColors.surface,
    surfaceContainer = PaperColors.surface,
    surfaceContainerHigh = PaperColors.surfaceVariant,
    surfaceContainerHighest = PaperColors.surfaceVariant,
)

internal val NovelVaultDarkColorScheme: ColorScheme = darkColorScheme(
    primary = NightColors.accent,
    onPrimary = NightColors.bg,
    primaryContainer = NightColors.surfaceVariant,
    onPrimaryContainer = NightColors.textPrimary,
    secondary = NightColors.textSecondary,
    onSecondary = NightColors.bg,
    secondaryContainer = NightColors.surfaceVariant,
    onSecondaryContainer = NightColors.textPrimary,
    tertiary = NightColors.star,
    onTertiary = NightColors.bg,
    background = NightColors.bg,
    onBackground = NightColors.textPrimary,
    surface = NightColors.bg,
    onSurface = NightColors.textPrimary,
    surfaceVariant = NightColors.surfaceVariant,
    onSurfaceVariant = NightColors.textSecondary,
    outline = NightColors.outline,
    outlineVariant = NightColors.outline,
    error = NightColors.danger,
    onError = NightColors.bg,
    errorContainer = NightColors.surfaceVariant,
    onErrorContainer = NightColors.danger,
    inverseSurface = NightColors.inverse,
    inverseOnSurface = NightColors.onInverse,
    inversePrimary = NightColors.accent,
    scrim = Color(0x99000000),
    surfaceTint = NightColors.accent,
    surfaceBright = NightColors.surface,
    surfaceDim = NightColors.bg,
    surfaceContainerLowest = NightColors.bg,
    surfaceContainerLow = NightColors.surface,
    surfaceContainer = NightColors.surface,
    surfaceContainerHigh = NightColors.surfaceVariant,
    surfaceContainerHighest = NightColors.surfaceVariant,
)