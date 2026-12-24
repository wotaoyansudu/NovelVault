package com.deepseek.novelvault.data.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverImageSizingTest {

    @Test
    fun tallImageScalesToMaxHeight600() {
        val size = CoverImageSizing.scaledSize(1200, 900)
        assertEquals(600, size!!.height)
        assertEquals(800, size.width)
    }

    @Test
    fun shortImageKeepsOriginalSize() {
        val size = CoverImageSizing.scaledSize(400, 300)
        assertEquals(400, size!!.width)
        assertEquals(300, size.height)
        assertEquals(600, CoverImageSizing.MAX_HEIGHT_PX)
    }

    @Test
    fun veryTallImageKeepsAspectRatioAndAtLeastOnePixelWidth() {
        val size = CoverImageSizing.scaledSize(1, 5000)
        assertEquals(600, size!!.height)
        assertEquals(1, size.width)

        assertEquals(300, CoverImageSizing.scaledSize(600, 1200)!!.width)
        assertEquals(600, CoverImageSizing.scaledSize(600, 1200)!!.height)
    }

    @Test
    fun invalidDimensionsReturnNull() {
        assertNull(CoverImageSizing.scaledSize(0, 100))
        assertNull(CoverImageSizing.scaledSize(100, -1))
        assertNull(CoverImageSizing.scaledSize(100, 100, maxHeightPx = 0))
    }

    @Test
    fun sampleSizeIsPowerOfTwoAndNotTooSmall() {
        assertEquals(1, CoverImageSizing.sampleSize(400, 300, 600))
        assertEquals(2, CoverImageSizing.sampleSize(1200, 1200, 600))
        assertEquals(8, CoverImageSizing.sampleSize(6000, 6000, 600))
    }

    @Test
    fun secondPassOnlyWhenOver300Kb() {
        assertFalse(CoverQuality.needsSecondPass(CoverQuality.SIZE_THRESHOLD_BYTES))
        assertTrue(CoverQuality.needsSecondPass(CoverQuality.SIZE_THRESHOLD_BYTES + 1))
        assertEquals(300 * 1024, CoverQuality.SIZE_THRESHOLD_BYTES)
        assertEquals(85, CoverQuality.QUALITY_PRIMARY)
        assertEquals(70, CoverQuality.QUALITY_FALLBACK)
    }
}
