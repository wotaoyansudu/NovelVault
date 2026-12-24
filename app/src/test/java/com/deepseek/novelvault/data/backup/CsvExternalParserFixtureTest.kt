package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.model.NovelStatus
import java.io.File
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 生成一份供**独立解析器**（python csv）复核的 CSV：
 * BOM、列序、逗号/引号/换行转义、未知状态。文件放在 build/tmp/t26/export.csv。
 */
class CsvExternalParserFixtureTest {

    @Test
    fun writesCsvForIndependentParser() {
        val zone = ZoneId.of("Asia/Shanghai")
        val novel = BackupTestData.novel(
            title = "书名,带逗号",
            author = "作者\"引号\"",
            sourceName = "飞卢",
            status = NovelStatus.UNKNOWN,
            wordCount = 123_456,
            rating = 8.5,
            introOfficial = "第一段\n第二段",
            review = "评价第一行\n评价第二行",
            tags = listOf("仙侠", "系统流"),
            createdAt = 1_763_000_000_000L,
        )
        val csv = BackupCsvExporter.export(listOf(novel), zone)
        val output = File("build/tmp/t26/export.csv")
        output.parentFile?.mkdirs()
        output.writeText(csv, Charsets.UTF_8)

        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"第一段\n第二段\""))
        assertTrue(csv.contains("\"评价第一行\n评价第二行\""))
        assertTrue(csv.contains("\"书名,带逗号\""))
        assertTrue(csv.contains("\"作者\"\"引号\"\"\""))
        assertTrue(csv.contains(",未知,"))
    }
}
