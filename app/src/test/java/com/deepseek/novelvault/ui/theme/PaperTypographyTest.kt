package com.deepseek.novelvault.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineHeightStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class PaperTypographyTest {
    @Test fun previewTypeAndLineBoxes() {
        val type = novelVaultTypography()
        for ((role, size, line) in listOf(
            Triple(type.headlineMedium, 31f, 37.2f),
            Triple(type.headlineSmall, 23f, 27.6f),
            Triple(type.titleSmall, 19f, 22.8f),
            Triple(type.titleMedium, 17f, 22.95f),
            Triple(type.bodyLarge, 15f, 22.5f),
            Triple(type.bodySmall, 12f, 19.8f),
            Triple(type.labelMedium, 13f, 18.2f),
            Triple(type.labelSmall, 11f, 15.4f),
        )) {
            assertEquals(size, role.fontSize.value, .001f)
            assertEquals(line, role.lineHeight.value, .001f)
            assertEquals(LineHeightStyle.Trim.None, role.lineHeightStyle?.trim)
        }
    }

    @Test fun previewUsesSolidInkAndSeparateTint() {
        assertEquals(Color(0xFF2F271F), PaperColors.textPrimary)
        assertEquals(Color(0xFFF1DDC5), PaperColors.tint)
        assertEquals(Color(0xFF47382B), NightColors.tint)
        assertEquals(Color(0xFFE9B672), NightColors.star)
        for (colors in listOf(PaperColors, NightColors)) {
            for (color in listOf(colors.textPrimary, colors.textSecondary, colors.textTertiary, colors.accent, colors.star)) {
                assertEquals(1f, color.alpha, .001f)
            }
        }
    }
}
