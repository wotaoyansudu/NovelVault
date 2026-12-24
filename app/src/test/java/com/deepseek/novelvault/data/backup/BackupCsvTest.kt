package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.model.NovelStatus
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCsvTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun startsWithBomAndDocumentedHeader() {
        val csv = BackupCsvExporter.export(emptyList(), zone)
        assertTrue(csv.startsWith("\uFEFF书名,作者,来源,状态,字数,评分,读完日期,入库时间,标签,简介,评价,原站链接"))
        assertEquals(12, BackupCsvExporter.HEADER.size)
        assertEquals(12, csv.removePrefix("\uFEFF").split("\r\n").first().split(",").size)
    }

    @Test
    fun escapesCommaQuoteAndNewline() {
        val novel = BackupTestData.novel(
            title = "书名,带逗号",
            author = "作者\"引号\"",
            sourceName = "起点中文网",
            review = "第一行\n第二行",
            createdAt = millis(2026, 11, 24, 21, 10),
        )
        val csv = BackupCsvExporter.export(listOf(novel), zone)

        assertTrue(csv.contains("\"书名,带逗号\""))
        assertTrue(csv.contains("\"作者\"\"引号\"\"\""))
        assertTrue(csv.contains("\"第一行\n第二行\""))
    }

    @Test
    fun formatsColumnsDatesRatingAndTags() {
        val novel = BackupTestData.novel(
            title = "剑来",
            author = "烽火戏诸侯",
            sourceName = "番茄小说",
            status = NovelStatus.COMPLETED,
            wordCount = 12_345_678,
            introOfficial = "官方简介",
            introCustom = "自定义简介\n第二行",
            rating = 8.5,
            tags = listOf("仙侠", "系统流"),
            createdAt = millis(2026, 11, 24, 21, 10),
            finishedAt = millis(2026, 11, 20),
        )
        val csv = BackupCsvExporter.export(listOf(novel), zone)

        // 简介里的换行必须保留，并按 RFC4180 用双引号包起来（不能被压成空格）。
        assertTrue(csv.contains("\"自定义简介\n第二行\""))
        assertTrue(csv.contains("剑来,烽火戏诸侯,番茄小说,完结,12345678,8.5,2026-11-20,2026-11-24 21:10,仙侠|系统流,"))
    }

    @Test
    fun nullRatingAndDatesBecomeEmptyFields() {
        val novel = BackupTestData.novel(
            title = "未评分",
            sourceName = "起点中文网",
            rating = null,
            finishedAt = null,
            createdAt = millis(2026, 11, 24, 8, 5),
        )
        val csv = BackupCsvExporter.export(listOf(novel), zone)
        val line = csv.removePrefix("\uFEFF").split("\r\n")[1]
        val columns = line.split(",")
        assertEquals(12, columns.size)
        assertEquals("", columns[5])
        assertEquals("", columns[6])
        assertEquals("2026-11-24 08:05", columns[7])
    }

    @Test
    fun `状态列三态分别写连载完结未知`() {
        val novels = listOf(
            BackupTestData.novel("连载书", status = NovelStatus.SERIALIZING),
            BackupTestData.novel("完结书", status = NovelStatus.COMPLETED),
            BackupTestData.novel("未知书", sourceName = "飞卢", status = NovelStatus.UNKNOWN),
        )

        val csv = BackupCsvExporter.export(novels, zone)
        val rows = csv.removePrefix("\uFEFF").split("\r\n").filter { it.isNotEmpty() }.drop(1)

        assertEquals(3, rows.size)
        assertEquals(listOf("连载", "完结", "未知"), rows.map { it.split(",")[3] })
        // 未知不能被静默写成「连载」
        assertEquals("未知", rows[2].split(",")[3])
    }
}
