package com.deepseek.novelvault.data.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream

/** 图片解码/缩放/JPEG 编码（接口化：JVM 单测注入假实现）。 */
interface CoverImageCodec {
    fun encodeJpeg(source: ByteArray, maxHeightPx: Int, quality: Int): ByteArray?
}

/** Android Bitmap 实现：解码 → 等比缩放到高度 ≤600 → JPEG。任何失败返回 null。 */
class AndroidCoverImageCodec : CoverImageCodec {

    override fun encodeJpeg(source: ByteArray, maxHeightPx: Int, quality: Int): ByteArray? = runCatching {
        if (source.isEmpty()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        if (bounds.outWidth > 16384 || bounds.outHeight > 16384) return null
        val target = CoverImageSizing.scaledSize(bounds.outWidth, bounds.outHeight, maxHeightPx)
            ?: return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = CoverImageSizing.sampleSize(bounds.outWidth, bounds.outHeight, maxHeightPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(source, 0, source.size, decodeOptions)
            ?: return null

        var scaled: Bitmap? = null
        try {
            scaled = if (decoded.width == target.width && decoded.height == target.height) {
                decoded
            } else {
                decoded.scale(target.width, target.height, filter = true)
            }
            val output = ByteArrayOutputStream()
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), output)) return null
            output.toByteArray()
        } finally {
            if (scaled != null && scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }.getOrNull()
}
