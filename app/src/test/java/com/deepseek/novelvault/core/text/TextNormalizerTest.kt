package com.deepseek.novelvault.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun fullWidthPunctuationBecomesHalfWidth() {
        assertEquals(
            "高手下山,我有九个无敌师父!",
            TextNormalizer.normalizeTitle("高手下山，我有九个无敌师父！"),
        )
    }

    @Test
    fun bookTitleMarksAndSpacesAreRemoved() {
        assertEquals("斗罗大陆", TextNormalizer.normalizeTitle("《 斗罗 大陆 》"))
        assertEquals("惊鸿", TextNormalizer.normalizeTitle("「惊鸿」"))
        assertEquals("某某", TextNormalizer.normalizeTitle("『某某』"))
    }

    @Test
    fun edgeQuotesAreRemoved() {
        assertEquals("斗罗大陆", TextNormalizer.normalizeTitle("“斗罗大陆”"))
        assertEquals("斗罗大陆", TextNormalizer.normalizeTitle("'斗罗大陆'"))
    }

    @Test
    fun allWhitespaceIsRemoved() {
        assertEquals("斗罗大陆", TextNormalizer.normalizeTitle("斗 罗\n大\t陆"))
        assertEquals("abc", TextNormalizer.normalizeTitle(" a b c "))
    }

    @Test
    fun englishIsLowercased() {
        assertEquals("abcdef", TextNormalizer.normalizeTitle("ABC Def"))
    }

    @Test
    fun asciiAndChineseAreKept() {
        assertEquals("剑来2026", TextNormalizer.normalizeTitle("剑来 2026"))
    }

    @Test
    fun nullAuthorNormalizesToEmptyString() {
        assertEquals("", TextNormalizer.normalizeAuthor(null))
        assertEquals("小殇殇", TextNormalizer.normalizeAuthor(" 小殇殇 "))
    }

    @Test
    fun dedupKeyUsesUnitSeparatorAndEmptyAuthor() {
        val expected = "书名" + Char(1) + "" + Char(1) + "2"
        assertEquals(expected, TextNormalizer.dedupKey("书名", null, 2L))
    }

    @Test
    fun dedupKeyDiffersBySourceAndAuthor() {
        val a = TextNormalizer.dedupKey("同名", "作者", 1L)
        val b = TextNormalizer.dedupKey("同名", "作者", 2L)
        val c = TextNormalizer.dedupKey("同名", "别人", 1L)
        assertNotEquals(a, b)
        assertNotEquals(a, c)
    }

    @Test
    fun toHalfWidthKeepsAsciiAndTurnsIdeographicSpace() {
        assertEquals("a b", TextNormalizer.toHalfWidth("a\u3000b"))
        assertEquals("abc", TextNormalizer.toHalfWidth("abc"))
    }
}
