package com.deepseek.novelvault.data.cover

import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 封面子系统（docs/02 §4）：
 * - save：下载 → 等比缩放到高度 ≤600 → JPEG q85（>300KB 再降 q70）→ filesDir/covers/{sha1(url)}.jpg；
 * - deleteOrphans：删除 covers 目录中不在有效集合里的文件。
 * 所有失败路径返回 null / 0，不向调用方抛异常（抓取失败不应让保存书籍失败）。
 */
class CoverStore(
    private val directory: File,
    private val httpClient: CoverHttpClient,
    private val codec: CoverImageCodec,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** @param novelId 仅用于将来按书分目录/日志；文件名仍按 docs 用 sha1(url)。 */
    suspend fun save(novelId: Long, url: String?): String? = withContext(ioDispatcher) {
        if (url.isNullOrBlank() || !isHttpUrl(url)) return@withContext null
        val fileName = CoverFileNames.fileNameFor(url)
        if (localFile(fileName) != null) return@withContext fileName

        val rawBytes = safeDownload(url) ?: return@withContext null
        val firstPass = safeEncode(rawBytes, CoverQuality.QUALITY_PRIMARY) ?: return@withContext null
        val finalBytes = if (CoverQuality.needsSecondPass(firstPass.size)) {
            safeEncode(rawBytes, CoverQuality.QUALITY_FALLBACK) ?: firstPass
        } else {
            firstPass
        }

        if (finalBytes.isEmpty()) return@withContext null
        runCatching {
            directory.mkdirs()
            // 同目录原子替换，进程中断时不会把半张图片当成已完成的封面。
            val temp = File.createTempFile("cover-", ".part", directory)
            try {
                temp.writeBytes(finalBytes)
                Files.move(
                    temp.toPath(), File(directory, fileName).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                )
                fileName
            } finally {
                temp.delete()
            }
        }.getOrNull()
    }

    /**
     * 返回实际删除的文件数；目录不存在或不可读时返回 0。
     *
     * 调用方必须在 Room 事务提交之后调用（docs/02 §2.5：删封面文件失败只记日志、不回滚数据），
     * 不要把它放进 withTransaction 里。
     */
    suspend fun deleteOrphans(validNames: Set<String>): Int = withContext(ioDispatcher) {
        val files = directory.listFiles()?.filter { it.isFile } ?: return@withContext 0
        var deleted = 0
        for (file in files) {
            if (file.name !in validNames && file.delete()) deleted += 1
        }
        deleted
    }

    fun localFile(fileName: String?): File? {
        if (fileName.isNullOrBlank() || !CoverFileNames.isValidFileName(fileName)) return null
        return File(directory, fileName).takeIf { it.isFile && it.length() > 0 }
    }

    private suspend fun safeDownload(url: String): ByteArray? = try {
        httpClient.download(url)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        null
    }

    private fun safeEncode(source: ByteArray, quality: Int): ByteArray? = try {
        codec.encodeJpeg(source, CoverImageSizing.MAX_HEIGHT_PX, quality)
    } catch (error: Exception) {
        null
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = runCatching { URI(url).scheme?.lowercase() }.getOrNull()
        return scheme == "http" || scheme == "https"
    }
}
