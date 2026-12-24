package com.deepseek.novelvault.fetch.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PageProbe 的纯逻辑单测：probe.js / Cloudflare / 202 空壳 / 正常页面。 */
class PageProbeTest {

    private val probe = PageProbe()

    private fun challenge(page: PageResult): PageProbe.Verdict.Challenge {
        val verdict = probe.inspect(page)
        assertTrue("应判定为反爬挑战页，实际 ${verdict}", verdict is PageProbe.Verdict.Challenge)
        return verdict as PageProbe.Verdict.Challenge
    }

    @Test
    fun `起点 probe_js 探针页判定为挑战`() {
        val page = PageResult(
            url = "https://www.qidian.com/so/测试.html",
            html = "<html><head><script src=\"https://static.example.com/probe.js\"></script></head><body></body></html>",
        )
        val verdict = challenge(page)
        assertEquals(PageProbe.Signal.PROBE_SCRIPT, verdict.signal)
        assertTrue(verdict.evidence.contains("probe.js"))
    }

    @Test
    fun `Cloudflare 的 cf-challenge 判定为挑战且大小写不敏感`() {
        val page = PageResult(
            url = "https://fanqienovel.com/search/x",
            html = "<html><body><div id=\"cf-challenge\">verify you are human</div></body></html>",
        )
        assertEquals(PageProbe.Signal.CLOUDFLARE, challenge(page).signal)

        val upper = PageResult(
            url = "https://fanqienovel.com/search/x",
            html = "<html><body><div id=\"CF-CHALLENGE\"></div></body></html>",
        )
        assertEquals(PageProbe.Signal.CLOUDFLARE, challenge(upper).signal)
    }

    @Test
    fun `Cloudflare 的 just a moment 文案也能识别`() {
        val page = PageResult(
            url = "https://example.com/",
            html = "<html><head><title>Just a moment...</title></head><body></body></html>",
        )
        assertEquals(PageProbe.Signal.CLOUDFLARE, challenge(page).signal)
    }

    @Test
    fun `HTTP 202 空壳判定为挑战`() {
        val page = PageResult(url = "https://www.qidian.com/so/测试.html", html = "", statusCode = 202)
        assertEquals(PageProbe.Signal.STATUS_202_EMPTY, challenge(page).signal)

        val blank = PageResult(url = "https://www.qidian.com/so/测试.html", html = " \n ", statusCode = 202)
        assertEquals(PageProbe.Signal.STATUS_202_EMPTY, challenge(blank).signal)
    }

    @Test
    fun `HTTP 202 但有正文时不误判为 202 空壳`() {
        val page = PageResult(
            url = "https://example.com/book/1",
            html = "<html><body><h1>书名</h1></body></html>",
            statusCode = 202,
        )
        assertFalse(probe.isChallenge(page))
    }

    @Test
    fun `普通搜索结果页判定为正常`() {
        val page = PageResult(
            url = "https://fanqienovel.com/search/诡秘之主",
            html = "<html><body><div class=\"muye-book-card\"><h3>诡秘之主</h3></div></body></html>",
        )
        assertTrue(probe.inspect(page) is PageProbe.Verdict.Clean)
    }

    @Test
    fun `空白页面但没有反爬特征时判定为正常`() {
        val page = PageResult(url = "https://example.com/empty", html = "", statusCode = 200)
        assertTrue(probe.inspect(page) is PageProbe.Verdict.Clean)
    }

    @Test
    fun `可裁剪检测特征（便于站点单独开关）`() {
        val onlyProfile = PageProbe(signals = listOf(PageProbe.Signal.PROBE_SCRIPT))
        val cloudflare = PageResult(url = "https://example.com", html = "<div id=\"cf-challenge\"></div>")
        val probePage = PageResult(url = "https://example.com", html = "<script src=\"probe.js\"></script>")

        assertTrue(onlyProfile.inspect(cloudflare) is PageProbe.Verdict.Clean)
        assertTrue(onlyProfile.inspect(probePage) is PageProbe.Verdict.Challenge)
    }
}
