package com.deepseek.novelvault.fetch.model

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/**
 * 简介/长文本的段落保真规范化（M5.4/t27）。
 *
 * 背景：四个解析器原先用 Jsoup 的 `element.text()` 或直接取 JSON description，
 * 它会把 `<br>`、`</p>` 与原文里的换行统一折叠成空格 —— 站点上分段的官方简介
 * 到 UI 就变成一整段。这个工具只做「把 HTML 还原成带换行的纯文本」，不做排版。
 *
 * ## 规则（顺序即实现顺序）
 * 1. 块内换行与块边界先转成 `\n`：`<br>`、`<br/>`、`</p>`、`</div>`、`</section>`；
 * 2. 其余标签（`<span>`、`<a>`、`<p>` 开标签等）去掉，只留文字；
 * 3. HTML 实体反转义（`&amp;`、`&lt;`、`&#39;`、`&nbsp;` → 空格）；
 * 4. 水平空白（空格/制表/全角空格/ ）折叠为一个半角空格，**换行保留**；每行首尾去空白；
 * 5. 连续 3 个及以上换行压到 2 个（最多留一个空行）；
 * 6. 首尾 trim；
 * 7. 若结果**完全没有换行**且长度 > [SOFT_SPLIT_MIN_CHARS]（200），按中文句末（。！？）每
 *    [SOFT_SPLIT_SENTENCES]（2）句补一个换行 —— 站点把一整篇塞进一个 JSON 字段时的兜底，
 *    有换行的文本绝不重排（站点自己的分段优先）。
 *
 * 空输入返回 null（契约上 [BookDetail.intro] 允许为 null）。
 */
object IntroText {

    /** 触发兜底断句的最小长度（不含换行时）。 */
    const val SOFT_SPLIT_MIN_CHARS: Int = 200

    /** 兜底断句的句数：每 2 句一个换行（需求给的是 2~3，取 2 更接近原文节奏）。 */
    const val SOFT_SPLIT_SENTENCES: Int = 2

    private val BREAK_TAGS = Regex(
        "(?i)<\\s*br\\s*/?\\s*>|</\\s*(?:p|div|section)\\s*>",
    )
    private val OTHER_TAGS = Regex("</?[a-zA-Z][^>]*>")
    private val HORIZONTAL_SPACE = Regex("[ \\t\\f\\u000B\\u00A0\\u3000]+")
    private val CONSECUTIVE_NEWLINES = Regex("\\n{3,}")

    /**
     * 从 DOM 元素取段落化文本：**不重新序列化 HTML**（Jsoup 的 `html()`/prettyPrint 会把
     * 文本节点里的换行压成空格，这正是简介变一整段的第二个坑）。
     *
     * 走 `childNodes()` 逐个节点取原始文本（[TextNode.wholeText]），
     * `<br>` 与块级元素（p/div/section/li）边界写成 `\n`，最后仍交给 [normalize] 收口。
     */
    fun fromElement(element: Element?): String? {
        if (element == null) return null
        val builder = StringBuilder()
        appendNode(element, builder)
        return normalize(builder.toString())
    }

    private fun appendNode(node: Node, builder: StringBuilder) {
        when (node) {
            is TextNode -> builder.append(node.wholeText)
            is Element -> when (node.normalName()) {
                "br" -> builder.append('\n')
                "p", "div", "section", "li" -> {
                    builder.append('\n')
                    node.childNodes().forEach { child -> appendNode(child, builder) }
                    builder.append('\n')
                }
                else -> node.childNodes().forEach { child -> appendNode(child, builder) }
            }
            else -> node.childNodes().forEach { child -> appendNode(child, builder) }
        }
    }

    fun normalize(rawHtml: String?): String? {
        val raw = rawHtml?.trim().orEmpty()
        if (raw.isEmpty()) return null

        var text = BREAK_TAGS.replace(raw, "\n")
        text = OTHER_TAGS.replace(text, "")
        text = Parser.unescapeEntities(text, false)

        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = HORIZONTAL_SPACE.replace(text, " ")
        text = text.lines().joinToString("\n") { it.trim() }
        text = CONSECUTIVE_NEWLINES.replace(text, "\n\n")
        text = text.trim()
        if (text.isEmpty()) return null

        if (!text.contains('\n') && text.length > SOFT_SPLIT_MIN_CHARS) {
            text = splitLongParagraph(text)
        }
        return text.takeIf { it.isNotEmpty() }
    }

    /**
     * 单段长文本按中文句末补换行：每 [SOFT_SPLIT_SENTENCES] 句一个换行，
     * 不会在结尾留下空行；没有句末标点时原样返回（不硬切）。
     */
    private fun splitLongParagraph(text: String): String {
        val builder = StringBuilder(text.length + 8)
        var sentences = 0
        for (char in text) {
            builder.append(char)
            if (char == '。' || char == '！' || char == '？') {
                sentences += 1
                if (sentences >= SOFT_SPLIT_SENTENCES) {
                    builder.append('\n')
                    sentences = 0
                }
            }
        }
        return builder.toString().trimEnd('\n').trim()
    }
}
