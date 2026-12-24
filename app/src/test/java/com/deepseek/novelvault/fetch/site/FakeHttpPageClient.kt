package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.http.HttpPageClient

/** JVM 单测用的假 HTTP：记录请求顺序，响应由 lambda 决定，不联网。 */
class FakeHttpPageClient(
    private val handler: suspend (url: String, userAgent: String) -> HttpPage,
) : HttpPageClient {

    private val recorded = mutableListOf<String>()

    val requestedUrls: List<String>
        get() = synchronized(recorded) { recorded.toList() }

    override suspend fun get(url: String, userAgent: String): HttpPage {
        synchronized(recorded) { recorded += url }
        return handler(url, userAgent)
    }
}
