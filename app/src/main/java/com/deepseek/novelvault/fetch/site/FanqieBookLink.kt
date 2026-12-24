package com.deepseek.novelvault.fetch.site

import java.net.URI

/**
 * 番茄书籍链接识别（M5.3「粘贴链接解析」）。
 *
 * 接受的形式（用户从浏览器地址栏或 App 分享里复制出来的都算）：
 * - `https://fanqienovel.com/page/{id}`；
 * - 带尾斜杠、带查询参数/追踪参数（`?share_token=…&utm_source=…`）；
 * - www / m 等子域，域名与协议大小写不敏感；
 * - 纯数字书籍 id；
 * - 分享文案里夹带的链接（`《书名》 https://… 复制打开`）——取文案里第一个 http(s) 链接。
 *
 * 只做纯解析、不联网，JVM 可直接单测；不认识的输入返回 null，由调用方给可读错误。
 */
internal object FanqieBookLink {

    private val BARE_ID = Regex("[0-9]{6,}")
    private val PAGE_PATH = Regex("/page/([0-9]+)", RegexOption.IGNORE_CASE)
    private val URL_IN_TEXT = Regex("https?://[^\\s\"<>]+", RegexOption.IGNORE_CASE)

    /** 提取书籍 id；无法识别返回 null。 */
    fun extractId(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        BARE_ID.matchEntire(text)?.let { return it.value }

        directUrl(text)?.let { url -> parsePageId(url)?.let { return it } }

        // App 分享文案：「《书名》 https://… 复制打开」——取文案里第一个链接再解析。
        val embedded = URL_IN_TEXT.find(text)?.value ?: return null
        return parsePageId(embedded)
    }

    private fun directUrl(text: String): String? {
        if (text.startsWith("//")) return "https:$text"
        if (text.contains("://")) return text
        // 允许省略协议：fanqienovel.com/page/{id}
        if (text.contains('/')) return "https://" + text.trimStart('/')
        return null
    }

    private fun parsePageId(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null

        val host = uri.host?.lowercase() ?: return null
        if (host != "fanqienovel.com" && !host.endsWith(".fanqienovel.com")) return null

        return PAGE_PATH.find(uri.path ?: return null)?.groupValues?.get(1)
    }
}
