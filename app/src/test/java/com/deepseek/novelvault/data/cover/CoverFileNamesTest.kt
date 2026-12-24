package com.deepseek.novelvault.data.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverFileNamesTest {

    @Test
    fun sha1MatchesKnownVectors() {
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", CoverFileNames.sha1Hex(""))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", CoverFileNames.sha1Hex("abc"))
    }

    @Test
    fun fileNameIsSha1PlusJpg() {
        val fileName = CoverFileNames.fileNameFor("https://example.com/cover.jpg")
        assertEquals(44, fileName.length)
        assertTrue(fileName.endsWith(".jpg"))
        assertEquals(fileName, CoverFileNames.fileNameFor("https://example.com/cover.jpg"))
        assertNotEquals(fileName, CoverFileNames.fileNameFor("https://example.com/cover2.jpg"))
    }

    @Test
    fun onlyBareJpgFileNamesAreAccepted() {
        assertTrue(CoverFileNames.isValidFileName("abc.jpg"))
        assertFalse(CoverFileNames.isValidFileName("../abc.jpg"))
        assertFalse(CoverFileNames.isValidFileName("dir/abc.jpg"))
        assertFalse(CoverFileNames.isValidFileName("abc.png"))
        assertFalse(CoverFileNames.isValidFileName(""))
    }
}
