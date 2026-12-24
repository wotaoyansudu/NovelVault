package com.deepseek.novelvault.data.cover

import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** 封面下载的抽象（单测替换为假实现，避免真的联网）。 */
interface CoverHttpClient {
    suspend fun download(url: String): ByteArray?
}

// 飞卢作品页及历史备份仍使用 http 地址，保持原始 URL 作为本地文件键。
internal fun String.secureCoverUrl(): String =
    if (startsWith("http://img.faloo.com/", ignoreCase = true)) "https://" + substring(7) else this

/** OkHttp 实现：连接/读取/整体均 10s 超时，失败返回 null，不向调用方抛异常。 */
class OkHttpCoverHttpClient(
    private val client: OkHttpClient = defaultClient(),
) : CoverHttpClient {

    override suspend fun download(url: String): ByteArray? = try {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url.secureCoverUrl())
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body ?: return@use null
                if (!response.isSuccessful || body.contentLength() > MAX_BYTES) return@use null
                val stream = body.source()
                if (stream.request(MAX_BYTES + 1)) null else stream.readByteArray()
            }
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        null
    }

    companion object {
        private const val MAX_BYTES = 8L * 1024 * 1024
        const val USER_AGENT: String =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
