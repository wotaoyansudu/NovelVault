package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.webview.FakePageLoader
import com.deepseek.novelvault.fetch.webview.FetchQueue
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleSearchTest {
    @Test
    fun gbkRequestRetriesAndRejectsRecommendations() = runBlocking {
        var attempts = 0
        val fetcher = FeilooFetcher(FakeHttpPageClient { url, _ ->
            assertTrue(url.contains("%BB%C4%B5%BA%C7%F3%C9%FA"))
            if (++attempts == 1) throw IOException()
            HttpPage(url, 200, """
                <div id="BookContent"><div class="TwoBox02_02">
                <div class="TwoBox02_08"><h1><a href="/1538779.html">综漫：荒岛求生</a></h1></div>
                </div></div>
            """)
        })
        assertEquals("1538779", fetcher.search("荒岛求生").single().siteBookId)
        assertEquals(2, attempts)
    }

    @Test
    fun authorDirectoryVerifiesAndReusesExactDetail() = runBlocking {
        val queue = FetchQueue(FakePageLoader { error("unexpected WebView") }, timeoutMillis = 5000)
        val http = FakeHttpPageClient { url, _ ->
            val body = when {
                url.endsWith("/author-page/42") -> """<h2 class="title"><a href="/page/7143038691944959011">作品</a></h2>"""
                url.contains("/page/") -> """window.__INITIAL_STATE__={"page":{"bookName":"十日终焉","wordNumber":"3201288"}};"""
                else -> """window.__INITIAL_STATE__={"home":{"writerList":[{"uid":"42","introduction":"代表作《十日终焉》"}]}};"""
            }
            HttpPage(url, 200, body)
        }
        try {
            val site = FanqieFetcher(queue, http)
            val hit = site.search("十日终焉").single()
            assertEquals(3201288, site.detail(hit).wordCount)
            assertEquals(3, http.requestedUrls.size)
        } finally {
            queue.close()
        }
    }

    @Test
    fun wrongCanonicalIdRejected() {
        val page = """<meta property="og:url" content="https://b.faloo.com/1234567.html">
            <h1 id="novelName">同名小说</h1>"""
        org.junit.Assert.assertThrows(FetchError.Parse::class.java) {
            FeilooParser.parseDetail(page, "https://b.faloo.com/1538779.html")
        }
    }
}
