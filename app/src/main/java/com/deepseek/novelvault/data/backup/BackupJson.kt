package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.data.model.NovelStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * JSON 备份格式（docs/02 §5.1、docs/04 §7.1）。
 *
 * 为兼容旧/新版本：解析只读取已知字段，未知字段自然忽略；Json 实例仍显式打开
 * ignoreUnknownKeys，给后续改用 @Serializable DTO 时兜底。
 */
object BackupJson {

    const val SCHEMA_VERSION: Int = 1
    const val APP_NAME: String = "NovelVault"
    const val APP_VERSION: String = "1.0.0"

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun export(document: BackupDocument): String {
        val root = buildJsonObject {
            put("schemaVersion", document.schemaVersion)
            put("exportedAt", document.exportedAt)
            putJsonObject("app") {
                put("name", document.app.name)
                put("versionName", document.app.versionName)
            }
            putJsonArray("sources") {
                document.sources.forEach { source -> add(sourceToJson(source)) }
            }
            putJsonArray("tags") {
                document.tags.forEach { tag -> add(buildJsonObject { put("name", tag.name) }) }
            }
            putJsonArray("novels") {
                document.novels.forEach { novel -> add(novelToJson(novel)) }
            }
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    fun parse(rawText: String): BackupDocument {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw BackupParseException("备份文件为空")

        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (error: Exception) {
            null
        } ?: throw BackupParseException("备份文件不是合法的 JSON")

        val version = root.int("schemaVersion")
            ?: throw BackupParseException("备份文件缺少 schemaVersion")
        if (version > SCHEMA_VERSION) throw BackupVersionTooNewException(version, SCHEMA_VERSION)
        if (version < SCHEMA_VERSION) {
            // 旧版本走迁移占位；当前没有可迁移路径，会抛出可读错误。
            BackupMigrations.migrate(
                BackupDocument(version, 0L, BackupApp(), emptyList(), emptyList(), emptyList()),
            )
        }
        return parseDocument(root, version)
    }

    private fun parseDocument(root: JsonObject, version: Int): BackupDocument {
        val appObject = root.obj("app", required = false)
        val app = BackupApp(
            name = appObject?.string("name") ?: APP_NAME,
            versionName = appObject?.string("versionName") ?: APP_VERSION,
        )
        val exportedAt = root.long("exportedAt") ?: 0L

        val sources = root.array("sources", required = false).map { element ->
            val item = element as? JsonObject ?: throw BackupParseException("sources 元素必须是对象")
            BackupSource(
                name = item.requiredString("name", "sources.name"),
                siteKey = item.string("siteKey"),
                sortOrder = item.int("sortOrder") ?: 0,
                builtIn = item.boolean("builtIn") ?: false,
            )
        }

        val tags = root.array("tags", required = false).map { element ->
            when (element) {
                is JsonPrimitive -> BackupTag(element.contentOrNull.orEmpty())
                is JsonObject -> BackupTag(element.requiredString("name", "tags.name"))
                else -> throw BackupParseException("tags 元素必须是字符串或对象")
            }
        }.filter { it.name.isNotBlank() }

        val novels = root.array("novels", required = false).mapIndexed { index, element ->
            val item = element as? JsonObject
                ?: throw BackupParseException("novels[" + index + "] 必须是对象")
            parseNovel(item, index)
        }

        return BackupDocument(
            schemaVersion = version,
            exportedAt = exportedAt,
            app = app,
            sources = sources,
            tags = tags,
            novels = novels,
        )
    }

    private fun parseNovel(item: JsonObject, index: Int): BackupNovel {
        // 状态：接受 SERIALIZING / COMPLETED / UNKNOWN（大小写不敏感）；缺失或无法识别一律「未知」，
        // 绝不回落成「连载」（docs/04 §5.1、用户决策 2026-11-24）。
        val status = NovelStatus.fromLabel(item.string("status"))

        val tags = item.array("tags", required = false).map { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull.orEmpty()
                is JsonObject -> element.string("name").orEmpty()
                else -> ""
            }
        }.filter { it.isNotBlank() }

        return BackupNovel(
            title = item.requiredString("title", "novels[" + index + "].title"),
            author = item.string("author"),
            sourceName = item.requiredString("sourceName", "novels[" + index + "].sourceName"),
            status = status,
            wordCount = item.int("wordCount"),
            coverUrl = item.string("coverUrl"),
            introOfficial = item.string("introOfficial"),
            introCustom = item.string("introCustom"),
            rating = item.double("rating"),
            review = item.string("review"),
            tags = tags,
            sourceBookId = item.string("sourceBookId"),
            sourceUrl = item.string("sourceUrl"),
            manualEntry = item.boolean("manualEntry") ?: false,
            createdAt = item.long("createdAt") ?: 0L,
            updatedAt = item.long("updatedAt") ?: item.long("createdAt") ?: 0L,
            lastReadAt = item.long("lastReadAt"),
            finishedAt = item.long("finishedAt"),
            reading = Reading(
                state = if (item.long("finishedAt") != null) Reading.DONE else
                    item.int("readState")?.takeIf { it in Reading.labels.indices && it != Reading.DONE } ?: 0,
                chapter = (item.int("chapter") ?: 0).coerceAtLeast(0),
                total = item.int("chapterTotal")?.takeIf { it >= (item.int("chapter") ?: 0).coerceAtLeast(0) } ?: 0,
                pinned = item.boolean("pinned") ?: false,
                reason = item.string("dropReason"),
            ),
        )
    }

    private fun sourceToJson(source: BackupSource): JsonObject = buildJsonObject {
        put("name", source.name)
        put("siteKey", source.siteKey?.let(::JsonPrimitive) ?: JsonNull)
        put("sortOrder", source.sortOrder)
        put("builtIn", source.builtIn)
    }

    private fun novelToJson(novel: BackupNovel): JsonObject = buildJsonObject {
        put("title", novel.title)
        put("author", novel.author?.let(::JsonPrimitive) ?: JsonNull)
        put("sourceName", novel.sourceName)
        put("status", novel.status.name)
        put("wordCount", novel.wordCount?.let(::JsonPrimitive) ?: JsonNull)
        put("coverUrl", novel.coverUrl?.let(::JsonPrimitive) ?: JsonNull)
        put("introOfficial", novel.introOfficial?.let(::JsonPrimitive) ?: JsonNull)
        put("introCustom", novel.introCustom?.let(::JsonPrimitive) ?: JsonNull)
        put("rating", novel.rating?.let(::JsonPrimitive) ?: JsonNull)
        put("review", novel.review?.let(::JsonPrimitive) ?: JsonNull)
        putJsonArray("tags") { novel.tags.forEach { add(JsonPrimitive(it)) } }
        put("sourceBookId", novel.sourceBookId?.let(::JsonPrimitive) ?: JsonNull)
        put("sourceUrl", novel.sourceUrl?.let(::JsonPrimitive) ?: JsonNull)
        put("manualEntry", novel.manualEntry)
        put("createdAt", novel.createdAt)
        put("updatedAt", novel.updatedAt)
        put("lastReadAt", novel.lastReadAt?.let(::JsonPrimitive) ?: JsonNull)
        put("readState", novel.reading.state)
        put("chapter", novel.reading.chapter)
        put("chapterTotal", novel.reading.total)
        put("pinned", novel.reading.pinned)
        put("dropReason", novel.reading.reason?.let(::JsonPrimitive) ?: JsonNull)
        put("finishedAt", novel.finishedAt?.let(::JsonPrimitive) ?: JsonNull)
    }

    private fun JsonObject.requiredString(key: String, path: String): String =
        string(key)?.takeIf { it.isNotBlank() }
            ?: throw BackupParseException("缺少必需字段 " + path)

    private fun JsonObject.string(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        return (element as? JsonPrimitive)?.contentOrNull
    }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

    private fun JsonObject.boolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull

    private fun JsonObject.obj(key: String, required: Boolean): JsonObject? {
        val element = this[key]
        if (element == null || element is JsonNull) {
            if (required) throw BackupParseException("缺少必需对象 " + key)
            return null
        }
        return element as? JsonObject ?: throw BackupParseException(key + " 必须是对象")
    }

    private fun JsonObject.array(key: String, required: Boolean): List<JsonElement> {
        val element = this[key]
        if (element == null || element is JsonNull) {
            if (required) throw BackupParseException("缺少必需数组 " + key)
            return emptyList()
        }
        val array = element as? JsonArray ?: throw BackupParseException(key + " 必须是数组")
        return array.toList()
    }
}
