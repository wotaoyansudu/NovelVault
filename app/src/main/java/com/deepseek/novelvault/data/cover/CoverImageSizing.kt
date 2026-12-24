package com.deepseek.novelvault.data.cover

/** 封面等比缩放的纯计算部分（JVM 可测，不依赖 Android Bitmap）。 */
object CoverImageSizing {

    const val MAX_HEIGHT_PX: Int = 600

    data class PixelSize(val width: Int, val height: Int)

    /** 高度不足上限时保持原尺寸；否则按宽度等比缩到 maxHeightPx（最小 1px）。 */
    fun scaledSize(
        sourceWidth: Int,
        sourceHeight: Int,
        maxHeightPx: Int = MAX_HEIGHT_PX,
    ): PixelSize? {
        if (sourceWidth <= 0 || sourceHeight <= 0 || maxHeightPx <= 0) return null
        if (sourceHeight <= maxHeightPx) return PixelSize(sourceWidth, sourceHeight)
        val scaledWidth = (sourceWidth.toLong() * maxHeightPx / sourceHeight).toInt().coerceAtLeast(1)
        return PixelSize(scaledWidth, maxHeightPx)
    }

    /** 解码时的 2 的幂采样率，避免大图先解成全尺寸再缩放导致 OOM。 */
    fun sampleSize(sourceWidth: Int, sourceHeight: Int, maxHeightPx: Int): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0 || maxHeightPx <= 0) return 1
        var sample = 1
        while (sourceHeight / (sample * 2) >= maxHeightPx) sample *= 2
        return sample
    }
}

/** 二次压缩策略（docs/02 §4）：q85 后仍 >300KB 则降到 q70。 */
object CoverQuality {
    const val QUALITY_PRIMARY: Int = 85
    const val QUALITY_FALLBACK: Int = 70
    const val SIZE_THRESHOLD_BYTES: Int = 300 * 1024

    fun needsSecondPass(byteSize: Int): Boolean = byteSize > SIZE_THRESHOLD_BYTES
}