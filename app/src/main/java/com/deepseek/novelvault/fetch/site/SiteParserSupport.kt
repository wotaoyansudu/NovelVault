package com.deepseek.novelvault.fetch.site

import com.deepseek.novelvault.fetch.http.HttpPage
import com.deepseek.novelvault.fetch.model.FetchError
import com.deepseek.novelvault.fetch.model.NovelStatus
import java.net.URLEncoder

/**
 * 各站解析共用的文本工具：状态/字数/作者/URL 归一化与 JSON 字符串提取。
 *
 * 只对「已经取到的公开页面文本」做规整，不做任何站点请求；纯函数，JVM 可单测。
 */
internal object SiteText {

    private val WORD_WAN = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*万")
    private val DIGITS = Regex("([0-9]{2,})")
    private val AUTHOR_SUFFIX = Regex("\\s*/\\s*著\\s*$")

    /** 「连载中 / 连载」→ SERIALIZING；「完本 / 已完结 / 完结」→ FINISHED；其余不猜。 */
    fun status(raw: String?): NovelStatus? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        return when {
            text.contains("已完结") || text.contains("完结") || text.contains("完本") -> NovelStatus.FINISHED
            text.contains("连载") -> NovelStatus.SERIALIZING
            else -> null
        }
    }

    /** 「1091.6万字」→ 10916000；「161052」→ 161052。万级是详情页的约数，可再手改。 */
    fun wordCount(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        WORD_WAN.find(raw)?.let { match ->
            return (match.groupValues[1].toDouble() * 10_000).toInt()
        }
        return DIGITS.find(raw)?.groupValues?.get(1)?.toIntOrNull()
    }

    /** 「小殇殇 / 著」→「小殇殇」；空串返回 null。 */
    fun author(raw: String?): String? =
        raw?.replace(AUTHOR_SUFFIX, "")?.trim()?.takeIf { it.isNotEmpty() }

    /** 协议相对 URL（//img...）补成 https；空串返回 null。 */
    fun normalizeUrl(raw: String?): String? {
        val url = raw?.trim().orEmpty()
        if (url.isEmpty()) return null
        return when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") || url.startsWith("https://") -> url
            else -> null
        }
    }

    /** 关键词转 URL 片段（空格用 %20，不用 +）。 */
    fun encodeKeyword(keyword: String): String =
        URLEncoder.encode(keyword, "UTF-8").replace("+", "%20")

    /** 从页面里提取第一个 `"key":"..."` 的字符串值（用于 ld+json，不引入 JSON 库）。 */
    fun jsonString(html: String, key: String): String? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            .find(html)
            ?.groupValues
            ?.get(1)
            ?.let(::unescapeJson)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /** 提取 ld+json 里 author 对象的 name。 */
    fun jsonAuthorName(html: String): String? =
        Regex("\"author\"\\s*:\\s*\\{[^{}]*?\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            .find(html)
            ?.groupValues
            ?.get(1)
            ?.let(::unescapeJson)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /** 提取 ld+json 的 additionalProperty 中指定 name 的 value（如「连载状态」→「完本」）。 */
    fun jsonAdditionalProperty(html: String, propertyName: String): String? =
        Regex("\"name\"\\s*:\\s*\"" + Regex.escape(propertyName) +
            "\"\\s*,\\s*\"value\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            .find(html)
            ?.groupValues
            ?.get(1)
            ?.let(::unescapeJson)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun unescapeJson(raw: String): String {
        if (!raw.contains('\\')) return raw
        val out = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char != '\\') {
                out.append(char)
                index++
                continue
            }
            index++
            if (index >= raw.length) break
            when (val escaped = raw[index]) {
                '"' -> out.append('"')
                '\\' -> out.append('\\')
                '/' -> out.append('/')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> {
                    val hex = raw.substring(index + 1, minOf(index + 5, raw.length))
                    val code = hex.takeIf { it.length == 4 }?.toIntOrNull(16)
                    if (code != null) {
                        out.append(code.toChar())
                        index += 4
                    } else {
                        out.append(escaped)
                    }
                }
                else -> out.append(escaped)
            }
            index++
        }
        return out.toString()
    }
}

/** HTTP 结果校验：非 2xx 转成抓取错误（403/429/503 视为站点拦截 → Blocked）。 */
internal fun HttpPage.requireHtml(): String = when (statusCode) {
    in 200..299 -> html
    403, 429, 503 -> throw FetchError.Blocked()
    else -> throw FetchError.Network()
}
