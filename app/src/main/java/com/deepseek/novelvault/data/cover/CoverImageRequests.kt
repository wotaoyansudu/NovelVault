package com.deepseek.novelvault.data.cover

import android.content.Context
import coil3.request.ImageRequest
import java.io.File

/** 展示侧数据源选择：本地文件优先，coverUrl 兜底；两者都没有时返回 null，由 UI 层给占位图。 */
object CoverImageSource {
    fun resolve(coverFile: File?, coverUrl: String?): Any? {
        val local = coverFile?.takeIf { it.isFile }
        if (local != null) return local
        val url = coverUrl?.trim().orEmpty()
        return url.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.secureCoverUrl()
    }
}

/** 供 AsyncImage 使用的 Coil 3 请求；返回 null 表示请 UI 显示占位。 */
fun coverImageRequest(context: Context, coverFile: File?, coverUrl: String?): ImageRequest? {
    val source = CoverImageSource.resolve(coverFile, coverUrl) ?: return null
    return ImageRequest.Builder(context)
        .data(source)
        .build()
}
