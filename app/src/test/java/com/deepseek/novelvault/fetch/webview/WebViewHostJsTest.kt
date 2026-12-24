package com.deepseek.novelvault.fetch.webview

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * WebViewHost 的唯一纯 JVM 可测部分：把 evaluateJavascript 返回的 JSON 字符串字面量解回 HTML。
 * （WebView 本身需要设备/Robolectric，M5.1 以 fetch 队列的假 PageLoader 覆盖管线逻辑。）
 */
class WebViewHostJsTest {

    @Test
    fun `普通 HTML 字面量可解码`() {
        assertEquals(
            "<html><body><h1>书名</h1></body></html>",
            WebViewHost.decodeJsString("\"<html><body><h1>书名</h1></body></html>\""),
        )
    }

    @Test
    fun `转义引号与换行可解码`() {
        assertEquals(
            "<div class=\"card\">\n  <h3>书名</h3>\n</div>",
            WebViewHost.decodeJsString("\"<div class=\\\"card\\\">\\n  <h3>书名</h3>\\n</div>\""),
        )
    }

    @Test
    fun `null 与字符串 null 解码为空串`() {
        assertEquals("", WebViewHost.decodeJsString(null))
        assertEquals("", WebViewHost.decodeJsString("null"))
        assertEquals("", WebViewHost.decodeJsString("\"\""))
    }
}
