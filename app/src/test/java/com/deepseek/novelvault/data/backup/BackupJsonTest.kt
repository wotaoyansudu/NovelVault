package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.model.NovelStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupJsonTest {

    private fun sampleDocument(): BackupDocument {
        val novel = BackupTestData.novel(
            title = "剑来",
            author = null,
            sourceName = "起点中文网",
            status = NovelStatus.COMPLETED,
            wordCount = 12_345_678,
            coverUrl = "https://example.com/a.jpg",
            introOfficial = "官方简介",
            introCustom = null,
            rating = 8.5,
            review = "评价",
            tags = listOf("仙侠", "系统流"),
            sourceBookId = "707",
            sourceUrl = "https://example.com/book/707",
            manualEntry = false,
            createdAt = 1_000L,
            updatedAt = 2_000L,
            lastReadAt = null,
            finishedAt = 3_000L,
        )
        return BackupTestData.document(
            novels = listOf(novel),
            sources = listOf(BackupTestData.source("起点中文网", "qidian", 10, true)),
            tags = listOf(BackupTag("仙侠"), BackupTag("系统流")),
        )
    }

    @Test
    fun 简介段落换行往返保留() {
        val novel = BackupTestData.novel(
            title = "段落书",
            sourceName = "起点中文网",
            introOfficial = "第一段\n第二段\n第三段",
            introCustom = null,
        )
        val document = BackupTestData.document(novels = listOf(novel))

        val parsed = BackupJson.parse(BackupJson.export(document))

        assertEquals("第一段\n第二段\n第三段", parsed.novels.single().introOfficial)
    }

    @Test
    fun exportMatchesDocumentedStructure() {
        val json = BackupJson.export(sampleDocument())
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals(setOf("schemaVersion", "exportedAt", "app", "sources", "tags", "novels"), root.keys)
        assertEquals(1, root["schemaVersion"]!!.jsonPrimitive.content.toInt())
        assertEquals(setOf("name", "versionName"), root["app"]!!.jsonObject.keys)

        val source = root["sources"]!!.jsonArray.single().jsonObject
        assertEquals(setOf("name", "siteKey", "sortOrder", "builtIn"), source.keys)
        assertEquals("qidian", source["siteKey"]!!.jsonPrimitive.content)
        assertEquals(true, source["builtIn"]!!.jsonPrimitive.content.toBoolean())

        val tag = root["tags"]!!.jsonArray.first().jsonObject
        assertEquals(setOf("name"), tag.keys)

        val novel = root["novels"]!!.jsonArray.single().jsonObject
        assertEquals(
            setOf(
                "title", "author", "sourceName", "status", "wordCount", "coverUrl",
                "introOfficial", "introCustom", "rating", "review", "tags", "sourceBookId",
                "sourceUrl", "manualEntry", "createdAt", "updatedAt", "lastReadAt", "finishedAt",
                "readState", "chapter", "chapterTotal", "pinned", "dropReason",
            ),
            novel.keys,
        )
        assertEquals("剑来", novel["title"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, novel["author"] as JsonNull)
        assertEquals("COMPLETED", novel["status"]!!.jsonPrimitive.content)
        assertEquals(8.5, novel["rating"]!!.jsonPrimitive.content.toDouble(), 0.0001)
        assertEquals(listOf("仙侠", "系统流"), novel["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun parseIgnoresUnknownFieldsAndRoundTrips() {
        val original = sampleDocument()
        val root = Json.parseToJsonElement(BackupJson.export(original)).jsonObject
        val withFutureFields = buildJsonObject {
            root.forEach { (key, value) -> put(key, value) }
            put("futureTopLevel", JsonPrimitive("ignored"))
        }
        val novelArray = root["novels"]!!.jsonArray.map { element ->
            val novel = element.jsonObject
            buildJsonObject {
                novel.forEach { (key, value) -> put(key, value) }
                put("futureNovelField", JsonPrimitive(42))
            }
        }
        val documentWithExtras = buildJsonObject {
            withFutureFields.forEach { (key, value) ->
                if (key == "novels") {
                    put("novels", kotlinx.serialization.json.JsonArray(novelArray))
                } else {
                    put(key, value)
                }
            }
        }

        val parsed = BackupJson.parse(documentWithExtras.toString())
        assertEquals(original.novels.single().title, parsed.novels.single().title)
        assertEquals(original.novels.single().rating, parsed.novels.single().rating)
        assertEquals(original.novels.single().finishedAt, parsed.novels.single().finishedAt)
        assertNull(parsed.novels.single().author)
    }

    @Test
    fun schemaVersionTooNewIsRejectedWithReadableMessage() {
        val text = BackupJson.export(sampleDocument()).replace("\"schemaVersion\": 1", "\"schemaVersion\": 2")
        try {
            BackupJson.parse(text)
            fail("高版本应拒绝")
        } catch (expected: BackupVersionTooNewException) {
            assertTrue(expected.message.orEmpty().contains("2"))
            assertTrue(expected.message.orEmpty().contains("升级"))
        }
    }

    @Test
    fun schemaVersionTooOldGoesThroughMigrationPlaceholder() {
        val text = BackupJson.export(sampleDocument()).replace("\"schemaVersion\": 1", "\"schemaVersion\": 0")
        try {
            BackupJson.parse(text)
            fail("低版本应走迁移占位并拒绝")
        } catch (expected: BackupVersionTooOldException) {
            assertTrue(expected.message.orEmpty().contains("过低"))
        }
    }

    @Test
    fun missingTitleIsParseError() {
        val broken = "{\"schemaVersion\":1,\"novels\":[{\"sourceName\":\"起点中文网\"}]}"
        try {
            BackupJson.parse(broken)
            fail("缺 title 应报错")
        } catch (expected: BackupParseException) {
            assertTrue(expected.message.orEmpty().contains("title"))
        }
    }

    @Test
    fun `导出把未知状态写成UNKNOWN`() {
        val document = BackupTestData.document(
            listOf(BackupTestData.novel("飞卢书", sourceName = "飞卢", status = NovelStatus.UNKNOWN)),
        )

        val json = BackupJson.export(document)
        val root = Json.parseToJsonElement(json).jsonObject
        val novel = root["novels"]!!.jsonArray.single().jsonObject

        assertEquals("UNKNOWN", novel["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun `导入接受UNKNOWN大小写不敏感且往返保持`() {
        for (label in listOf("UNKNOWN", "unknown", "Unknown")) {
            val text = "{\"schemaVersion\":1,\"novels\":[{\"title\":\"飞卢书\"," +
                "\"sourceName\":\"飞卢\",\"status\":\"" + label + "\"}]}"
            assertEquals(label, NovelStatus.UNKNOWN, BackupJson.parse(text).novels.single().status)
        }

        // 导出 → 解析：UNKNOWN 不丢、不被改写成连载
        val document = BackupTestData.document(
            listOf(BackupTestData.novel("飞卢书", sourceName = "飞卢", status = NovelStatus.UNKNOWN)),
        )
        val parsed = BackupJson.parse(BackupJson.export(document))
        assertEquals(NovelStatus.UNKNOWN, parsed.novels.single().status)
    }

    @Test
    fun `导入对无法识别的状态字符串回落未知而不是连载`() {
        val text = "{\"schemaVersion\":1,\"novels\":[{\"title\":\"书\"," +
            "\"sourceName\":\"起点中文网\",\"status\":\"SEPIA\"}]}"

        val parsed = BackupJson.parse(text)

        assertEquals(NovelStatus.UNKNOWN, parsed.novels.single().status)
    }

    @Test
    fun `导入缺失状态字段也回落未知`() {
        val text = "{\"schemaVersion\":1,\"novels\":[{\"title\":\"书\",\"sourceName\":\"起点中文网\"}]}"

        assertEquals(NovelStatus.UNKNOWN, BackupJson.parse(text).novels.single().status)
    }
}
