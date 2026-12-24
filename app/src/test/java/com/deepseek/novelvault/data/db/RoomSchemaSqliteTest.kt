package com.deepseek.novelvault.data.db

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

/**
 * 用 Room 导出的 schema（app/schemas/.../1.json）在真实 SQLite 上建库并验证约束/查询。
 *
 * 离线缓存中没有 Robolectric 与 room-testing，因此这里不启动 Android，而是直接执行 Room 生成的
 * createSql + 索引 SQL，行为与 Room 建库后的库结构一致（唯一索引、外键 RESTRICT/CASCADE 都是 SQLite 语义）。
 * DAO 里的查询语句在本测试中以等价 SQL 出现，用于固定行为。
 */
class RoomSchemaSqliteTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadDriverWithWorkspaceTemp() {
            val temp = File("build/tmp/sqlite-native").absoluteFile
            temp.mkdirs()
            System.setProperty("org.sqlite.tmpdir", temp.path)
            System.setProperty("java.io.tmpdir", temp.path)
            Class.forName("org.sqlite.JDBC")
        }
    }

    private lateinit var db: Connection

    @Before
    fun setUp() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        db.createStatement().use { it.execute("PRAGMA foreign_keys = ON") }
        createSchemaFromRoomJson(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun schemaCreatesAllFourBusinessTables() {
        val tables = queryStrings("SELECT name FROM sqlite_master WHERE type = 'table'")
        assertTrue(tables.contains("sources"))
        assertTrue(tables.contains("novels"))
        assertTrue(tables.contains("tags"))
        assertTrue(tables.contains("novel_tags"))
    }

    @Test
    fun novelsHaveAllDocumentedColumns() {
        val columns = queryStrings("PRAGMA table_info('novels')", columnIndex = 1)
        val expected = listOf(
            "id", "title", "title_norm", "author", "author_norm", "source_id", "status",
            "word_count", "cover_file", "cover_url", "intro_official", "intro_custom", "rating",
            "review", "source_book_id", "source_url", "manual_entry", "created_at", "updated_at",
            "last_read_at", "finished_at",
        )
        assertEquals(expected, columns)
    }

    @Test
    fun dedupIndexIsUniqueAndAllDocumentedIndexesExist() {
        val indexes = queryIndexes("novels")
        assertEquals(1, indexes["idx_novels_dedup"])
        assertNotNull(indexes["idx_novels_created"])
        assertNotNull(indexes["idx_novels_source_status"])
        assertNotNull(indexes["idx_novels_rating"])
        assertNotNull(indexes["idx_novels_last_read"])
        assertNotNull(indexes["idx_novels_word"])
        assertNotNull(queryIndexes("novel_tags")["idx_novel_tags_tag"])
    }

    @Test
    fun foreignKeysRestrictSourceDeleteAndCascadeNovelDelete() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "剑来", "剑来", "", 1L)
        try {
            db.createStatement().use { it.execute("DELETE FROM sources WHERE id = 1") }
            fail("sources 被 novels 引用时应 RESTRICT")
        } catch (expected: SQLException) {
            assertTrue(expected.message.orEmpty().contains("FOREIGN KEY", ignoreCase = true))
        }

        db.createStatement().use { it.execute("DELETE FROM novels WHERE id = 1") }
        assertEquals(0, queryInt("SELECT COUNT(*) FROM novels"))
    }

    @Test
    fun deletingNovelCascadesNovelTags() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "剑来", "剑来", "", 1L)
        insertTag(1L, "仙侠")
        insertLink(1L, 1L)
        assertEquals(1, queryInt("SELECT COUNT(*) FROM novel_tags"))

        db.createStatement().use { it.execute("DELETE FROM novels WHERE id = 1") }
        assertEquals(0, queryInt("SELECT COUNT(*) FROM novel_tags"))
        assertEquals(1, queryInt("SELECT COUNT(*) FROM tags"))
    }

    @Test
    fun deletingTagCascadesNovelTags() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "剑来", "剑来", "", 1L)
        insertTag(1L, "仙侠")
        insertLink(1L, 1L)

        db.createStatement().use { it.execute("DELETE FROM tags WHERE id = 1") }
        assertEquals(0, queryInt("SELECT COUNT(*) FROM novel_tags"))
    }

    @Test
    fun duplicateNovelViolatesUniqueDedupIndex() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "剑来", "剑来", "烽火戏诸侯", 1L)
        try {
            insertNovel(2L, "剑来（重复）", "剑来", "烽火戏诸侯", 1L)
            fail("同 title_norm + author_norm + source_id 应触发唯一约束")
        } catch (expected: SQLException) {
            assertTrue(expected.message.orEmpty().contains("UNIQUE", ignoreCase = true))
        }
    }

    @Test
    fun sameTitleWithDifferentAuthorOrSourceIsAllowed() {
        insertSource(1L, "起点中文网")
        insertSource(2L, "番茄小说")
        insertNovel(1L, "剑来", "剑来", "烽火戏诸侯", 1L)
        insertNovel(2L, "剑来", "剑来", "另一位作者", 1L)
        insertNovel(3L, "剑来", "剑来", "烽火戏诸侯", 2L)
        assertEquals(3, queryInt("SELECT COUNT(*) FROM novels"))
    }

    @Test
    fun recentlyReadQueryReturnsTopFiveInDescendingOrder() {
        insertSource(1L, "起点中文网")
        for (index in 1..7) {
            insertNovel(
                id = index.toLong(),
                title = "书" + index,
                titleNorm = "书" + index,
                authorNorm = "",
                sourceId = 1L,
                lastReadAt = if (index <= 5) index * 100L else null,
            )
        }
        val ids = queryLongs(
            "SELECT id FROM novels WHERE last_read_at IS NOT NULL ORDER BY last_read_at DESC LIMIT 5",
        )
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), ids)
    }

    @Test
    fun bySourceWithNullableStatusFiltersCorrectly() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "连载书", "连载书", "", 1L, status = 0)
        insertNovel(2L, "完本书", "完本书", "", 1L, status = 1)

        val all = queryLongs("SELECT id FROM novels WHERE source_id = 1 AND (NULL IS NULL OR status = NULL) ORDER BY created_at DESC")
        assertEquals(2, all.size)

        val serializing = queryLongs("SELECT id FROM novels WHERE source_id = 1 AND (0 IS NULL OR status = 0)")
        assertEquals(listOf(1L), serializing)
    }

    @Test
    fun tagMergeMovesLinksAndAvoidsDuplicatePrimaryKeys() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "书一", "书一", "", 1L)
        insertNovel(2L, "书二", "书二", "", 1L)
        insertTag(1L, "仙侠")
        insertTag(2L, "修真")
        insertLink(1L, 1L)
        insertLink(2L, 1L)
        insertLink(1L, 2L)

        // 等价于 TagDao.moveLinks / deleteLinks / deleteById，在一个事务内执行。
        db.autoCommit = false
        db.createStatement().use { statement ->
            statement.execute("INSERT OR IGNORE INTO novel_tags (novel_id, tag_id) SELECT novel_id, 2 FROM novel_tags WHERE tag_id = 1")
            statement.execute("DELETE FROM novel_tags WHERE tag_id = 1")
            statement.execute("DELETE FROM tags WHERE id = 1")
        }
        db.commit()
        db.autoCommit = true

        assertEquals(2, queryInt("SELECT COUNT(*) FROM novel_tags WHERE tag_id = 2"))
        assertEquals(0, queryInt("SELECT COUNT(*) FROM tags WHERE id = 1"))
        assertEquals(1, queryInt("SELECT COUNT(*) FROM novel_tags WHERE novel_id = 1"))
    }

    @Test
    fun keywordLikeSearchesTitleAuthorIntroAndReview() {
        insertSource(1L, "起点中文网")
        insertNovel(1L, "剑来", "剑来", "烽火", 1L, author = "烽火", intro = "少年游侠", review = "文笔极好")
        insertNovel(2L, "雪中悍刀行", "雪中悍刀行", "烽火", 1L, author = "烽火")

        val hits = queryLongs(
            "SELECT id FROM novels WHERE title LIKE '%烽火%' OR IFNULL(author, '') LIKE '%烽火%' " +
                "OR IFNULL(intro_custom, IFNULL(intro_official, '')) LIKE '%烽火%' OR IFNULL(review, '') LIKE '%烽火%' ORDER BY id",
        )
        assertEquals(listOf(1L, 2L), hits)
    }

    private fun createSchemaFromRoomJson(connection: Connection) {
        val schemaFile = locateSchema()
        val json = schemaFile.readText(Charsets.UTF_8)
        val blocks = json.split("\"tableName\":").drop(1)
        blocks.forEach { block ->
            val table = Regex("^\\s*\"([^\"]+)\"").find(block)?.groupValues?.get(1) ?: return@forEach
            Regex("\"createSql\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block).forEach { match ->
                val sql = unescapeJson(match.groupValues[1]).replace("$" + "{TABLE_NAME}", table)
                connection.createStatement().use { it.execute(sql) }
            }
        }
    }

    private fun locateSchema(): File {
        val candidates = listOf(
            File("schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
            File("app/schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
            File("../app/schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("找不到 Room schema JSON；请先运行 assembleDebug/KSP。cwd=" + File(".").absolutePath)
    }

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

    private fun insertSource(id: Long, name: String) {
        db.prepareStatement("INSERT INTO sources (id, name, site_key, sort_order, built_in) VALUES (?, ?, NULL, 10, 1)").use {
            it.setLong(1, id)
            it.setString(2, name)
            it.executeUpdate()
        }
    }

    private fun insertNovel(
        id: Long,
        title: String,
        titleNorm: String,
        authorNorm: String,
        sourceId: Long,
        author: String? = null,
        status: Int = 0,
        intro: String? = null,
        review: String? = null,
        lastReadAt: Long? = null,
    ) {
        db.prepareStatement(
            "INSERT INTO novels (id, title, title_norm, author, author_norm, source_id, status, " +
                "intro_official, review, manual_entry, created_at, updated_at, last_read_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 1000, 1000, ?)",
        ).use { statement ->
            statement.setLong(1, id)
            statement.setString(2, title)
            statement.setString(3, titleNorm)
            statement.setString(4, author)
            statement.setString(5, authorNorm)
            statement.setLong(6, sourceId)
            statement.setInt(7, status)
            statement.setString(8, intro)
            statement.setString(9, review)
            if (lastReadAt == null) statement.setNull(10, java.sql.Types.INTEGER) else statement.setLong(10, lastReadAt)
            statement.executeUpdate()
        }
    }

    private fun insertTag(id: Long, name: String) {
        db.prepareStatement("INSERT INTO tags (id, name, created_at) VALUES (?, ?, 1000)").use {
            it.setLong(1, id)
            it.setString(2, name)
            it.executeUpdate()
        }
    }

    private fun insertLink(novelId: Long, tagId: Long) {
        db.prepareStatement("INSERT INTO novel_tags (novel_id, tag_id) VALUES (?, ?)").use {
            it.setLong(1, novelId)
            it.setLong(2, tagId)
            it.executeUpdate()
        }
    }

    private fun queryStrings(sql: String, columnIndex: Int = 0): List<String> {
        val result = mutableListOf<String>()
        db.createStatement().use { statement ->
            statement.executeQuery(sql).use { cursor ->
                while (cursor.next()) result += cursor.getString(columnIndex + 1)
            }
        }
        return result
    }

    private fun queryLongs(sql: String): List<Long> {
        val result = mutableListOf<Long>()
        db.createStatement().use { statement ->
            statement.executeQuery(sql).use { cursor ->
                while (cursor.next()) result += cursor.getLong(1)
            }
        }
        return result
    }

    private fun queryInt(sql: String): Int {
        db.createStatement().use { statement ->
            statement.executeQuery(sql).use { cursor ->
                cursor.next()
                return cursor.getInt(1)
            }
        }
    }

    /** indexName -> unique 标记（1=唯一索引）。 */
    private fun queryIndexes(table: String): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        db.createStatement().use { statement ->
            statement.executeQuery("PRAGMA index_list('" + table + "')").use { cursor ->
                while (cursor.next()) {
                    result[cursor.getString(2)] = cursor.getInt(3)
                }
            }
        }
        return result
    }
}
