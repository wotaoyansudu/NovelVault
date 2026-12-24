package com.deepseek.novelvault.fetch.http

import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** 一次 HTTP 页面抓取的结果（只用于搜索/详情页的公开元数据）。 */
data class HttpPage(
    val url: String,
    val statusCode: Int,
    val html: String,
)

/** 页面 HTTP 抓取的抽象；单测注入假实现，不真的联网。 */
interface HttpPageClient {
    /** [userAgent] 由站点选择器决定（移动/桌面）。超时按 docs/02 §3.5：连接 8s / 读取 12s。 */
    suspend fun get(url: String, userAgent: String): HttpPage
}

/**
 * OkHttp 实现：不做自动重试、不带 Referer、不压站。
 *
 * **可取消（t11）**：改用 enqueue + [suspendCancellableCoroutine]，调用方取消（例如
 * 番茄详情给 HTTP 直取设的 8s 上限到点）时会 `call.cancel()` 真正断开连接。
 * 之前的 `withContext(Dispatchers.IO) { execute() }` 是阻塞调用，取消只能等它自己返回：
 * 上层 `withTimeoutOrNull` 会一直等到 callTimeout（20s），整条失败收口因此被拖长。
 */
class OkHttpPageClient(
    private val client: OkHttpClient = defaultClient(),
) : HttpPageClient {

    override suspend fun get(url: String, userAgent: String): HttpPage {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Accept", "text/html,application/xhtml+xml")
            .build()

        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, failure: IOException) {
                        continuation.resumeSafelyWithException(failure)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use { completed ->
                                val bytes = completed.body?.bytes() ?: ByteArray(0)
                                val page = HttpPage(
                                    url = completed.request.url.toString(),
                                    statusCode = completed.code,
                                    html = decodeHtml(bytes, completed.header("Content-Type")),
                                )
                                if (continuation.isActive) continuation.resume(page)
                            }
                        } catch (failure: Throwable) {
                            // 读 body 失败（连接中断/取消）：交给调用方按网络失败处理。
                            continuation.resumeSafelyWithException(failure)
                        }
                    }
                },
            )
        }
    }

    /** 取消之后 OkHttp 仍可能回调 onFailure(Canceled)：此时静默丢弃，不抛给协程。 */
    private fun CancellableContinuation<HttpPage>.resumeSafelyWithException(failure: Throwable) {
        if (isActive) resumeWithException(failure)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        /**
         * 按 Content-Type → &lt;meta charset&gt; → UTF-8 的顺序解码。
         * 飞卢是 GB2312 页面，缺了这一步所有中文都会变成乱码（t14 实测）。
         */
        internal fun decodeHtml(bytes: ByteArray, contentType: String?): String {
            val headerCharset = contentType
                ?.let { CHARSET_REGEX.find(it)?.groupValues?.get(1) }
            val charsetName = headerCharset
                ?: META_CHARSET_REGEX.find(String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1))
                    ?.groupValues?.get(1)
                ?: "UTF-8"
            return String(bytes, normalizeCharset(charsetName))
        }

        private fun normalizeCharset(name: String): Charset = runCatching {
            // GB2312/GBK 统一按 GBK（GB18030 的超集）解码，覆盖飞卢的 gb2312 页面。
            when (name.lowercase()) {
                "gb2312", "gbk", "gb18030" -> Charset.forName("GBK")
                else -> Charset.forName(name)
            }
        }.getOrDefault(Charsets.UTF_8)

        private val CHARSET_REGEX = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)
        private val META_CHARSET_REGEX = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)
    }
}
