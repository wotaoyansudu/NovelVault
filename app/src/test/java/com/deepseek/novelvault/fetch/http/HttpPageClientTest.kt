package com.deepseek.novelvault.fetch.http

import java.nio.charset.Charset
import org.junit.Assert.assertTrue
import org.junit.Test

/** GB2312/GBK 解码回归：飞卢是 GBK 页面，缺了这步中文全是乱码。 */
class HttpPageClientTest {

    @Test
    fun `meta charset 为 gb2312 时按 GBK 解码`() {
        val text = "<html><head><meta http-equiv=\"content-type\" content=\"text/html;charset=gb2312\"></head>" +
            "<body>综漫：我和万界天之骄女五感互通</body></html>"
        val bytes = text.toByteArray(Charset.forName("GBK"))

        val decoded = OkHttpPageClient.decodeHtml(bytes, "text/html")

        assertTrue(decoded.contains("综漫：我和万界天之骄女五感互通"))
    }

    @Test
    fun `Content-Type 的 charset 优先`() {
        val bytes = "我的格斗仪怎么有点奇怪？".toByteArray(Charsets.UTF_8)

        val decoded = OkHttpPageClient.decodeHtml(bytes, "text/html; charset=UTF-8")

        assertTrue(decoded.contains("我的格斗仪怎么有点奇怪？"))
    }

    @Test
    fun `没有 charset 时按 UTF-8 解码`() {
        val bytes = "番茄小说".toByteArray(Charsets.UTF_8)

        val decoded = OkHttpPageClient.decodeHtml(bytes, null)

        assertTrue(decoded.contains("番茄小说"))
    }
}
