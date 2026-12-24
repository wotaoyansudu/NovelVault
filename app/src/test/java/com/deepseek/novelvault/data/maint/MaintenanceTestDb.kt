package com.deepseek.novelvault.data.maint

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

object MaintenanceTestDb {

    fun prepareDriver() {
        val temp = File("build/tmp/maint-sqlite").absoluteFile
        temp.mkdirs()
        System.setProperty("org.sqlite.tmpdir", temp.path)
        System.setProperty("java.io.tmpdir", temp.path)
        Class.forName("org.sqlite.JDBC")
    }

    fun open(): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        connection.createStatement().use { it.execute("PRAGMA foreign_keys = ON") }
        createSchema(connection)
        return connection
    }

    fun newCoversDir(): File {
        val directory = File("build/tmp/maint-tests/" + UUID.randomUUID() + "/covers")
        directory.mkdirs()
        return directory
    }

    fun insertSource(db: Connection, id: Long = 1L, name: String = "起点中文网") {
        db.prepareStatement("INSERT INTO sources (id, name, site_key, sort_order, built_in) VALUES (?, ?, 'qidian', 10, 1)").use {
            it.setLong(1, id)
            it.setString(2, name)
            it.executeUpdate()
        }
    }

    fun insertTag(db: Connection, id: Long, name: String) {
        db.prepareStatement("INSERT INTO tags (id, name, created_at) VALUES (?, ?, 1000)").use {
            it.setLong(1, id)
            it.setString(2, name)
            it.executeUpdate()
        }
    }

    fun insertNovel(
        db: Connection,
        id: Long,
        title: String,
        titleNorm: String = title,
        authorNorm: String = "",
        sourceId: Long = 1L,
        rating: Double? = null,
        coverFile: String? = null,
        createdAt: Long = id * 1_000L,
    ) {
        db.prepareStatement(
            "INSERT INTO novels (id, title, title_norm, author, author_norm, source_id, status, " +
                "rating, cover_file, manual_entry, created_at, updated_at) " +
                "VALUES (?, ?, ?, NULL, ?, ?, 0, ?, ?, 0, ?, ?)",
        ).use { statement ->
            statement.setLong(1, id)
            statement.setString(2, title)
            statement.setString(3, titleNorm)
            statement.setString(4, authorNorm)
            statement.setLong(5, sourceId)
            statement.setObject(6, rating)
            statement.setString(7, coverFile)
            statement.setLong(8, createdAt)
            statement.setLong(9, createdAt)
            statement.executeUpdate()
        }
    }

    fun insertTagLink(db: Connection, novelId: Long, tagId: Long) {
        db.prepareStatement("INSERT INTO novel_tags (novel_id, tag_id) VALUES (?, ?)").use {
            it.setLong(1, novelId)
            it.setLong(2, tagId)
            it.executeUpdate()
        }
    }

    fun setForeignKeys(db: Connection, enabled: Boolean) {
        db.createStatement().use { it.execute("PRAGMA foreign_keys = " + if (enabled) "ON" else "OFF") }
    }

    fun dropDedupIndex(db: Connection) {
        db.createStatement().use { it.execute("DROP INDEX IF EXISTS idx_novels_dedup") }
    }

    fun count(db: Connection, table: String): Int {
        db.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM " + table).use { row ->
                row.next()
                return row.getInt(1)
            }
        }
    }

    private fun createSchema(db: Connection) {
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
        File("schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
        File("app/schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
        File("../app/schemas/com.deepseek.novelvault.data.db.AppDatabase/1.json"),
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
