package com.deepseek.novelvault.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.deepseek.novelvault.R

/** 与 paper-2.html 使用相同的字体。微软雅黑 TTC 的首个字体为普通版，第二个为 UI 版。 */
internal object PaperFonts {
    val heading = FontFamily(Font(R.font.stkaiti))
    val body = FontFamily(
        Font(R.font.msyh),
        Font(R.font.msyhbd, weight = FontWeight.Bold),
    )
    val numbers = FontFamily(
        Font(R.font.georgia),
        Font(R.font.georgiab, weight = FontWeight.Bold),
    )
}

val LocalFontScale = staticCompositionLocalOf { 1f }

// Android 的默认 Trim.Both 会截掉首末行留白。预览的 CSS 行盒在单行和多行时高度相同。
internal fun paperText(family: FontFamily, size: Float, height: Float, bold: Boolean = false) =
    TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = height.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSynthesis = FontSynthesis.Weight, letterSpacing = 0.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
            trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
        ),
    )

fun novelVaultTypography(fontScale: Float = 1f): Typography {
    val fonts = PaperFonts
    fun heading(size: Float, line: Float) = paperText(fonts.heading, size, line, true)
    fun body(size: Float, line: Float) = paperText(fonts.body, size, line)
    val brand = heading(31f, 37.2f).copy(letterSpacing = 1.sp)
    val section = heading(19f, 22.8f)
    val title = heading(17f * fontScale, 22.95f * fontScale)
        .copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
    val headline = heading(23f, 27.6f).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
    val text = body(14f * fontScale, 20f * fontScale)
    val meta = body(12f, 19.8f)
    val label = body(13f, 18.2f)
    return Typography(
        displayLarge = brand, displayMedium = brand, displaySmall = headline,
        headlineLarge = brand, headlineMedium = brand, headlineSmall = headline,
        titleLarge = heading(18f, 24.3f), titleMedium = title, titleSmall = section,
        bodyLarge = body(15f, 22.5f), bodyMedium = text, bodySmall = meta,
        labelLarge = body(14f, 20f), labelMedium = label, labelSmall = body(11f, 15.4f),
    )
}
