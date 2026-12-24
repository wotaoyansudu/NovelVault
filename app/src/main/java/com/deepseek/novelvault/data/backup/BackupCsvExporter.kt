package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.model.NovelStatus
import java.time.ZoneId
import java.util.Locale

/**
 * CSV 导出（docs/02 §5.3、docs/04 §7.2）。
 * - UTF-8 BOM 开头，逗号分隔，CRLF 换行；
 * - 含逗号/换行/双引号的字段用双引号包裹，内部双引号翻倍；
 * - 日期 yyyy-MM-dd，入库时间 yyyy-MM-dd HH:mm；评分一位小数；标签用 | 连接。
 */
object BackupCsvExporter {

    const val BOM: String = "\uFEFF"

    val HEADER: List<String> = listOf(
        "书名", "作者", "来源", "状态", "字数", "评分",
        "读完日期", "入库时间", "标签", "简介", "评价", "原站链接",
    )

    fun export(novels: List<BackupNovel>, zone: ZoneId = ZoneId.systemDefault()): String =
        buildString {
            append(BOM)
            append(HEADER.joinToString(","))
            append("\r\n")
            novels.forEach { novel ->
                append(row(novel, zone).joinToString(",") { escape(it) })
                append("\r\n")
            }
        }

    private fun row(novel: BackupNovel, zone: ZoneId): List<String> = listOf(
        novel.title,
        novel.author.orEmpty(),
        novel.sourceName,
        statusText(novel.status),
        novel.wordCount?.toString().orEmpty(),
        novel.rating?.let { String.format(Locale.ROOT, "%.1f", it) }.orEmpty(),
        novel.finishedAt?.let { Formatters.formatDate(it, zone) }.orEmpty(),
        Formatters.formatDateTime(novel.createdAt, zone),
        novel.tags.joinToString("|"),
        // 保留简介里的换行；含换行的字段由 escape() 按 RFC4180 加引号。
        novel.introCustom ?: novel.introOfficial.orEmpty(),
        novel.review.orEmpty(),
        novel.sourceUrl.orEmpty(),
    )

    /**
     * 状态列（docs/04 §5.1）：0 连载、1 完结、2 未知（站点不暴露状态，如飞卢）。
     * 按落库值判断，未知脏值也落到「未知」，绝不静默伪装成「连载」。
     */
    private fun statusText(status: NovelStatus): String = when (status.dbValue) {
        0 -> "连载"
        1 -> "完结"
        else -> "未知"
    }

    private fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
