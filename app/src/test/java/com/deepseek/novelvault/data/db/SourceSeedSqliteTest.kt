package com.deepseek.novelvault.data.db

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

/** 用真实 SQLite 验证预置来源落库与 UNIQUE(name) 约束（Room 的 onCreate 即执行同一 INSERT）。 */
class SourceSeedSqliteTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun prepare() {
            val temp = File("build/tmp/seed-sqlite").absoluteFile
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
        createSchema(db)
    }

    @Test
    fun upgradeBindsOnlyOriginalBuiltInSourceAndPreservesId() {
        db.createStatement().use { stmt ->
            stmt.execute("INSERT INTO sources VALUES (42, '菠萝包轻小说', NULL, 50, 1)")
            assertEquals(1, stmt.executeUpdate(SourceSeed.UPGRADE_SFACG_SQL))
            assertEquals(0, stmt.executeUpdate(SourceSeed.UPGRADE_SFACG_SQL))
            stmt.executeQuery("SELECT site_key FROM sources WHERE id = 42").use {
                it.next()
                assertEquals("sfacg", it.getString(1))
            }
            stmt.execute("UPDATE sources SET site_key = NULL, built_in = 0")
            assertEquals(0, stmt.executeUpdate(SourceSeed.UPGRADE_SFACG_SQL))
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `七条预置按 sort_order 落库且 UNIQUE(name) 生效`() {
        SourceSeed.INITIAL.forEach { seed ->
            db.prepareStatement(SourceSeed.INSERT_SQL).use { statement ->
                SourceSeed.seedArgs(seed).forEachIndexed { index, value ->
                    statement.setObject(index + 1, value)
                }
                statement.executeUpdate()
            }
        }

        val rows = mutableListOf<SeedSource>()
        db.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT name, site_key, sort_order, built_in FROM sources " +
                    "ORDER BY sort_order ASC, id ASC",
            ).use { cursor ->
                while (cursor.next()) {
                    rows += SeedSource(
                        name = cursor.getString(1),
                        siteKey = cursor.getString(2),
                        sortOrder = cursor.getInt(3),
                        builtIn = cursor.getInt(4) == 1,
                    )
                }
            }
        }

        assertEquals(SourceSeed.INITIAL, rows)
        assertEquals(7, rows.size)
        assertEquals(listOf(10, 20, 30, 40, 50, 60, 999), rows.map { it.sortOrder })
        assertEquals(listOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg", null, null), rows.map { it.siteKey })

        try {
            db.prepareStatement(SourceSeed.INSERT_SQL).use { statement ->
                statement.setObject(1, "其它")
                statement.setObject(2, null)
                statement.setObject(3, 1000)
                statement.setObject(4, 1)
                statement.executeUpdate()
            }
            fail("重复来源名应触发 UNIQUE(name)")
        } catch (expected: SQLException) {
            assertEquals(true, expected.message.orEmpty().contains("UNIQUE"))
        }

        db.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM sources").use { cursor ->
                cursor.next()
                assertEquals(7, cursor.getInt(1))
            }
        }
    }

    @Test
    fun `纯分类来源的 site_key 为 NULL`() {
        SourceSeed.INITIAL.filter { it.siteKey == null }.forEach { seed ->
            assertNull(seed.siteKey)
            assertEquals(false, SourceSeed.isFetchable(seed.siteKey))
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
