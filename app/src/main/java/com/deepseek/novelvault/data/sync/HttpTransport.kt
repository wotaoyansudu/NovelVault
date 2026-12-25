package com.deepseek.novelvault.data.sync

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 一次 HTTP 往返的最小模型。
 *
 * 刻意不使用 OkHttp 的类型：单测用「假服务器」替换 [HttpTransport] 即可，
 * 不需要 MockWebServer / Robolectric（本项目离线缓存里没有这两个工件）。
 */
data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

data class HttpResponse(
    val code: Int,
    val body: String?,
    val headers: Map<String, String> = emptyMap(),
)

/** HTTP 传输层。生产实现 [OkHttpTransport]，单测用记录请求的假实现。 */
interface HttpTransport {
    suspend fun execute(request: HttpRequest): HttpResponse
}

/**
 * OkHttp 实现：连接/读取均 15s、整体 30s 超时（GitHub 同步是用户主动点击后等待的操作）。
 *
 * 只有这一层知道「网络」：IO 异常统一翻译成 [SyncNetworkException]，
 * 状态码语义由 [OkHttpGitHubApi] 负责。
 */
class OkHttpTransport(
    private val client: OkHttpClient = defaultClient(),
) : HttpTransport {

    override suspend fun execute(request: HttpRequest): HttpResponse = try {
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(request.url)
            request.headers.forEach { (name, value) -> builder.header(name, value) }
            val body = request.body?.toRequestBody(JSON_MEDIA_TYPE)
            client.newCall(builder.method(request.method, body).build()).execute().use { response ->
                HttpResponse(
                    code = response.code,
                    body = response.body?.string(),
                    headers = response.headers.names().associateWith { name ->
                        response.headers.get(name).orEmpty()
                    },
                )
            }
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: IOException) {
        throw SyncNetworkException(error.message ?: error.javaClass.simpleName)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
