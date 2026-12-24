package com.deepseek.novelvault.data.backup

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.EXPORT_TAG_NAMES_SQL
import com.deepseek.novelvault.data.db.NovelTagName
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import java.io.File
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement

/** 测试用 sqlite-jdbc 网关：执行 Room 导出的 schema，行为与生产 DAO 等价。 */
class JdbcBackupGateway(val db: Connection) : BackupGateway {

    override suspend fun <T> transaction(block: suspend () -> T): T {
        db.autoCommit = false
        return try {
            val result = block()
            db.commit()
            result
        } catch (error: Throwable) {
            db.rollback()
            throw error
        } finally {
            db.autoCommit = true
        }
    }

    fun clearAll() {
        db.createStatement().use { statement ->
            statement.executeUpdate("DELETE FROM novel_tags")
            statement.executeUpdate("DELETE FROM novels")
            statement.executeUpdate("DELETE FROM tags")
            statement.executeUpdate("DELETE FROM sources")
        }
    }

    override suspend fun sources(): List<SourceEntity> = queryList("SELECT * FROM sources ORDER BY sort_order ASC, id ASC") { row ->
        SourceEntity(
            id = row.getLong("id"),
            name = row.getString("name"),
            siteKey = row.getString("site_key"),
            sortOrder = row.getInt("sort_order"),
            builtIn = row.getInt("built_in") == 1,
        )
    }

    override suspend fun tags(): List<TagEntity> = queryList("SELECT * FROM tags ORDER BY name ASC") { row ->
        TagEntity(
            id = row.getLong("id"),
            name = row.getString("name"),
            createdAt = row.getLong("created_at"),
        )
    }

    override suspend fun novels(): List<NovelEntity> =
        queryList("SELECT * FROM novels ORDER BY created_at ASC, id ASC") { row -> row.toNovel() }

    var exportTagQueries = 0
        private set

    override suspend fun allTagNamesForExport(): List<NovelTagName> {
        check(!db.autoCommit)
        exportTagQueries++
        return queryList(EXPORT_TAG_NAMES_SQL) { NovelTagName(it.getLong("novel_id"), it.getString("tag_name")) }
    }

    suspend fun tagsOf(novelId: Long): List<TagEntity> =
        queryList(
            "SELECT t.* FROM tags t JOIN novel_tags nt ON nt.tag_id = t.id WHERE nt.novel_id = ? ORDER BY t.name ASC",
            novelId,
        ) { row -> TagEntity(row.getLong("id"), row.getString("name"), row.getLong("created_at")) }

    override suspend fun sourceByName(name: String): SourceEntity? {
        db.prepareStatement("SELECT * FROM sources WHERE name = ? LIMIT 1").use { statement ->
            statement.setString(1, name)
            statement.executeQuery().use { row ->
                if (!row.next()) return null
                return SourceEntity(
                    id = row.getLong("id"),
                    name = row.getString("name"),
                    siteKey = row.getString("site_key"),
                    sortOrder = row.getInt("sort_order"),
                    builtIn = row.getInt("built_in") == 1,
                )
            }
        }
    }

    override suspend fun insertSource(source: SourceEntity): Long {
        db.prepareStatement("INSERT INTO sources (name, site_key, sort_order, built_in) VALUES (?, ?, ?, ?)").use { statement ->
            statement.setString(1, source.name)
            statement.setString(2, source.siteKey)
            statement.setInt(3, source.sortOrder)
            statement.setInt(4, if (source.builtIn) 1 else 0)
            statement.executeUpdate()
        }
        return queryLong("SELECT last_insert_rowid()")
    }

    override suspend fun maxSortOrder(): Int = queryInt("SELECT IFNULL(MAX(sort_order), 0) FROM sources")

    override suspend fun tagByName(name: String): TagEntity? {
        db.prepareStatement("SELECT * FROM tags WHERE name = ? LIMIT 1").use { statement ->
            statement.setString(1, name)
            statement.executeQuery().use { row ->
                if (!row.next()) return null
                return TagEntity(row.getLong("id"), row.getString("name"), row.getLong("created_at"))
            }
        }
    }

    override suspend fun insertTag(tag: TagEntity): Long {
        db.prepareStatement("INSERT OR IGNORE INTO tags (name, created_at) VALUES (?, ?)").use { statement ->
            statement.setString(1, tag.name)
            statement.setLong(2, tag.createdAt)
            statement.executeUpdate()
        }
        return tagByName(tag.name)?.id ?: -1L
    }

    override suspend fun novelByDedup(titleNorm: String, authorNorm: String, sourceId: Long): NovelEntity? {
        db.prepareStatement(
            "SELECT * FROM novels WHERE title_norm = ? AND author_norm = ? AND source_id = ? LIMIT 1",
        ).use { statement ->
            statement.setString(1, titleNorm)
            statement.setString(2, authorNorm)
            statement.setLong(3, sourceId)
            statement.executeQuery().use { row ->
                if (!row.next()) return null
                return row.toNovel()
            }
        }
    }

    override suspend fun insertNovel(novel: NovelEntity): Long {
        db.prepareStatement(
            "INSERT INTO novels (title, title_norm, author, author_norm, source_id, status, word_count, " +
                "cover_file, cover_url, intro_official, intro_custom, rating, review, source_book_id, " +
                "source_url, manual_entry, created_at, updated_at, last_read_at, finished_at, read_state, chapter, chapter_total, pinned, drop_reason) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).use { statement ->
            bindNovel(statement, novel, bindId = false)
            statement.executeUpdate()
        }
        return queryLong("SELECT last_insert_rowid()")
    }

    override suspend fun updateNovel(novel: NovelEntity) {
        db.prepareStatement(
            "UPDATE novels SET title = ?, title_norm = ?, author = ?, author_norm = ?, source_id = ?, " +
                "status = ?, word_count = ?, cover_file = ?, cover_url = ?, intro_official = ?, " +
                "intro_custom = ?, rating = ?, review = ?, source_book_id = ?, source_url = ?, " +
                "manual_entry = ?, created_at = ?, updated_at = ?, last_read_at = ?, finished_at = ?, read_state = ?, chapter = ?, chapter_total = ?, pinned = ?, drop_reason = ? " +
                "WHERE id = ?",
        ).use { statement ->
            var index = bindNovel(statement, novel, bindId = false)
            statement.setLong(index, novel.id)
            statement.executeUpdate()
        }
    }

    override suspend fun replaceTags(novelId: Long, tagIds: List<Long>) {
        db.prepareStatement("DELETE FROM novel_tags WHERE novel_id = ?").use { statement ->
            statement.setLong(1, novelId)
            statement.executeUpdate()
        }
        if (tagIds.isEmpty()) return
        db.prepareStatement("INSERT OR IGNORE INTO novel_tags (novel_id, tag_id) VALUES (?, ?)").use { statement ->
            tagIds.distinct().forEach { tagId ->
                statement.setLong(1, novelId)
                statement.setLong(2, tagId)
                statement.addBatch()
            }
            statement.executeBatch()
        }
    }

    private fun bindNovel(statement: java.sql.PreparedStatement, novel: NovelEntity, bindId: Boolean): Int {
        var index = 1
        statement.setString(index++, novel.title)
        statement.setString(index++, novel.titleNorm)
        statement.setString(index++, novel.author)
        statement.setString(index++, novel.authorNorm)
        statement.setLong(index++, novel.sourceId)
        statement.setInt(index++, novel.status)
        statement.setObject(index++, novel.wordCount)
        statement.setString(index++, novel.coverFile)
        statement.setString(index++, novel.coverUrl)
        statement.setString(index++, novel.introOfficial)
        statement.setString(index++, novel.introCustom)
        statement.setObject(index++, novel.rating)
        statement.setString(index++, novel.review)
        statement.setString(index++, novel.sourceBookId)
        statement.setString(index++, novel.sourceUrl)
        statement.setInt(index++, if (novel.manualEntry) 1 else 0)
        statement.setLong(index++, novel.createdAt)
        statement.setLong(index++, novel.updatedAt)
        statement.setObject(index++, novel.lastReadAt)
        statement.setObject(index++, novel.finishedAt)
        statement.setInt(index++, novel.reading.state)
        statement.setInt(index++, novel.reading.chapter)
        statement.setInt(index++, novel.reading.total)
        statement.setInt(index++, if (novel.reading.pinned) 1 else 0)
        statement.setString(index++, novel.reading.reason)
        if (bindId) statement.setLong(index++, novel.id)
        return index
    }

    private fun ResultSet.toNovel(): NovelEntity = NovelEntity(
        id = getLong("id"),
        title = getString("title"),
        titleNorm = getString("title_norm"),
        author = getString("author"),
        authorNorm = getString("author_norm") ?: "",
        sourceId = getLong("source_id"),
        status = getInt("status"),
        wordCount = nullableInt("word_count"),
        coverFile = getString("cover_file"),
        coverUrl = getString("cover_url"),
        introOfficial = getString("intro_official"),
        introCustom = getString("intro_custom"),
        rating = nullableDouble("rating"),
        review = getString("review"),
        sourceBookId = getString("source_book_id"),
        sourceUrl = getString("source_url"),
        manualEntry = getInt("manual_entry") == 1,
        createdAt = getLong("created_at"),
        updatedAt = getLong("updated_at"),
        lastReadAt = nullableLong("last_read_at"),
        finishedAt = nullableLong("finished_at"),
        reading = com.deepseek.novelvault.data.db.Reading(
            getInt("read_state"), getInt("chapter"), getInt("chapter_total"), getInt("pinned") == 1, getString("drop_reason"),
        ),
    )

    private fun ResultSet.nullableInt(column: String): Int? {
        val value = getInt(column)
        return if (wasNull()) null else value
    }

    private fun ResultSet.nullableLong(column: String): Long? {
        val value = getLong(column)
        return if (wasNull()) null else value
    }

    private fun ResultSet.nullableDouble(column: String): Double? {
        val value = getDouble(column)
        return if (wasNull()) null else value
    }

    private fun <T> queryList(sql: String, vararg args: Any?, mapper: (ResultSet) -> T): List<T> {
        db.prepareStatement(sql).use { statement ->
            args.forEachIndexed { index, argument -> statement.setObject(index + 1, argument) }
            statement.executeQuery().use { rows ->
                val result = mutableListOf<T>()
                while (rows.next()) result += mapper(rows)
                return result
            }
        }
    }

    private fun queryLong(sql: String): Long {
        db.createStatement().use { statement ->
            statement.executeQuery(sql).use { row ->
                row.next()
                return row.getLong(1)
            }
        }
    }

    private fun queryInt(sql: String): Int = queryLong(sql).toInt()
}

/** 从 Room 导出的 schema JSON 建库（与 RoomSchemaSqliteTest 同一套逻辑）。 */
object TestBackupSchema {

    fun create(db: Connection) {
        val json = locateSchema().readText(Charsets.UTF_8)
        val blocks = json.split("\"tableName\":").drop(1)
        blocks.forEach { block ->
            val table = Regex("^\\s*\"([^\"]+)\"").find(block)?.groupValues?.get(1) ?: return@forEach
            Regex("\"createSql\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block).forEach { match ->
                val sql = unescapeJson(match.groupValues[1]).replace("$" + "{TABLE_NAME}", table)
                db.createStatement().use { it.execute(sql) }
            }
        }
    }

    private fun locateSchema(): File = listOf(
        File("schemas/com.deepseek.novelvault.data.db.AppDatabase/2.json"),
        File("app/schemas/com.deepseek.novelvault.data.db.AppDatabase/2.json"),
        File("../app/schemas/com.deepseek.novelvault.data.db.AppDatabase/2.json"),
    ).firstOrNull { it.isFile } ?: error("找不到 Room schema JSON")

    private fun unescapeJson(raw: String): String {
        val builder = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char == '\\' && index + 1 < raw.length) {
                when (val next = raw[index + 1]) {
                    '\"' -> { builder.append('\"'); index += 2 }
                    '\\' -> { builder.append('\\'); index += 2 }
                    'n' -> { builder.append('\n'); index += 2 }
                    't' -> { builder.append('\t'); index += 2 }
                    'r' -> { builder.append('\r'); index += 2 }
                    else -> { builder.append(next); index += 2 }
                }
            } else {
                builder.append(char)
                index += 1
            }
        }
        return builder.toString()
    }
}
