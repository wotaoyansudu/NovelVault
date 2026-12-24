package com.deepseek.novelvault.ui.components

import androidx.compose.ui.graphics.Color
import com.deepseek.novelvault.ui.theme.NightColors
import com.deepseek.novelvault.ui.theme.PaperColors
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 裁定 D14：「未知」是状态类信息，必须 ≥4.5:1；其余辅助文字保持柔和。
 * 这里直接对 Theme 里的真实 token 做 WCAG 计算，防止以后把文字色改回 textTertiary。
 */
class StatusBadgeContrastTest {

    private fun channel(value: Float): Double {
        val c = value.toDouble()
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun ratio(foreground: Color, background: Color): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    @Test
    fun `浅色未知徽标对比度达到 4_5`() {
        val measured = ratio(PaperColors.statusUnknownText, PaperColors.surfaceVariant)
        assertTrue("实测 " + measured, measured >= 4.5)
    }

    @Test
    fun `深色未知徽标对比度达到 4_5`() {
        val measured = ratio(NightColors.statusUnknownText, NightColors.surfaceVariant)
        assertTrue("实测 " + measured, measured >= 4.5)
    }

    @Test
    fun `辅助文字在两套页面背景均达到 4_5`() {
        val light = ratio(PaperColors.textTertiary, PaperColors.bg)
        val night = ratio(NightColors.textTertiary, NightColors.bg)
        assertTrue("light=" + light, light >= 4.5)
        assertTrue("night=" + night, night >= 4.5)
    }
}