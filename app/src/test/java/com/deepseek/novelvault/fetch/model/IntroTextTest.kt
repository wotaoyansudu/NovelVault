package com.deepseek.novelvault.fetch.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 简介规范化（M5.4/t27）：实体、<br>、块边界、空白与换行、连续空行、长段兜底断句。
 */
class IntroTextTest {

    @Test
    fun nullOrBlankReturnsNull() {
        assertNull(IntroText.normalize(null))
        assertNull(IntroText.normalize(""))
        assertNull(IntroText.normalize("   \n\t  "))
        assertNull(IntroText.normalize("<p>  </p>"))
    }

    @Test
    fun paragraphAndBlockTagsBecomeNewlines() {
        assertEquals("第一段\n第二段", IntroText.normalize("<p>第一段</p><p>第二段</p>"))
        assertEquals("甲\n乙\n丙", IntroText.normalize("<div>甲</div><section>乙</section><p>丙</p>"))
    }

    @Test
    fun brVariantsBecomeNewlines() {
        assertEquals("一\n二", IntroText.normalize("一<br>二"))
        assertEquals("一\n二", IntroText.normalize("一<br/>二"))
        assertEquals("一\n二", IntroText.normalize("一<br />二"))
        assertEquals("一\n二", IntroText.normalize("一<BR>二"))
    }

    @Test
    fun entitiesAreUnescaped() {
        assertEquals("A&B", IntroText.normalize("A&amp;B"))
        assertEquals("<不是标签>", IntroText.normalize("&lt;不是标签&gt;"))
        assertEquals("引号'与\"", IntroText.normalize("引号&#39;与&quot;"))
        // &nbsp; 先变成空白，再按「水平空白折叠」处理
        assertEquals("甲 乙", IntroText.normalize("甲&nbsp;乙"))
        assertEquals("甲 乙", IntroText.normalize("甲&#160;乙"))
    }

    @Test
    fun horizontalWhitespaceCollapsesButNewlinesStay() {
        val raw = "  甲   乙\t\t丙\u3000\u3000丁\n  戊  \n\t己  "
        assertEquals("甲 乙 丙 丁\n戊\n己", IntroText.normalize(raw))
    }

    @Test
    fun threeOrMoreNewlinesCollapseToTwo() {
        assertEquals("甲\n\n乙", IntroText.normalize("甲\n\n\n\n乙"))
        assertEquals("甲\n\n乙", IntroText.normalize("甲\r\n\r\n\r\n乙"))
        // 两个换行（一个空行）保留
        assertEquals("甲\n\n乙", IntroText.normalize("甲\n\n乙"))
    }

    @Test
    fun trimsLeadingAndTrailingBlankLines() {
        assertEquals("甲\n乙", IntroText.normalize("\n\n  甲\n乙  \n\n"))
    }

    @Test
    fun leftoverTagsAreRemovedWithoutJoiningWords() {
        assertEquals("甲乙丙", IntroText.normalize("<span style=\"color:red\">甲</span><a href='x'>乙</a><b>丙</b>"))
        val normalized = IntroText.normalize("<p>正文<b>加粗</b>结束</p>")!!
        assertFalse(normalized.contains("<"))
        assertFalse(normalized.contains(">"))
    }

    @Test
    fun longSingleParagraphSplitsOnChineseSentenceEnds() {
        val sentence = "这是一句测试用的长句子，用来验证兜底断句是否生效。"
        val longer = sentence.repeat(10) // 每句 25 字，10 句共 250 字 > 200 阈值
        assertTrue("样本需超过阈值", longer.length > IntroText.SOFT_SPLIT_MIN_CHARS)

        val normalized = IntroText.normalize(longer)!!

        assertTrue("长段应被切成多段", normalized.lines().count { it.isNotBlank() } >= 2)
        assertTrue("切分后仍保留原句", normalized.replace("\n", "").contains(sentence.trim()))
        assertFalse("不应在结尾留下换行", normalized.endsWith("\n"))
        // 每 2 句一个换行：第 2 个句号后应紧跟换行
        assertTrue(normalized.contains("。\n"))
    }

    @Test
    fun longParagraphWithExistingNewlinesIsNotResplit() {
        val line = "这是站点自己分好的一段。".repeat(4)
        val raw = line + "\n" + line + "\n" + line

        val normalized = IntroText.normalize(raw)!!

        assertEquals(3, normalized.lines().size)
        assertTrue("有换行时不应再按句切分", normalized.lines().all { it.length > 30 })
    }

    @Test
    fun shortSingleParagraphStaysOneLine() {
        val raw = "很短的一句话，不触发兜底断句。"
        val normalized = IntroText.normalize(raw)!!
        assertEquals(1, normalized.lines().size)
        assertEquals(raw, normalized)
    }
}
