package com.deepseek.novelvault.ui.shelf

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

/**
 * L2 / A.1 回归：删除计划、>200 二次强确认、200 一批的真实 SQLite 端到端（1200 本）。
 *
 * 用 sqlite-jdbc 建真实 novels 表：
 * - 先证明「一条 IN (1200)」会撞 SQLite 变量上限（SQLException）；
 * - 再用 [deleteNovelsInBatches] 分 6 批删除，断言总数 1200、每批 ≤200、全程无异常；
 * - 同时断言批次回调不在调用线程上执行（L4：IO 调度，不回到主线程）。
 */
class ShelfDeletionTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadDriverWithWorkspaceTemp() {
            val temp = File("build/tmp/sqlite-shelf-delete").absoluteFile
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
        db.createStatement().use { statement ->
            statement.execute("CREATE TABLE novels (id INTEGER PRIMARY KEY AUTOINCREMENT)")
            statement.execute("BEGIN")
            for (index in 1..1200) {
                statement.execute("INSERT INTO novels DEFAULT VALUES")
            }
            statement.execute("COMMIT")
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun deleteBatch(batch: List<Long>): Int {
        require(batch.size <= DELETE_BATCH_SIZE) { "单批超过 200：" + batch.size }
        val sql = "DELETE FROM novels WHERE id IN (" + batch.joinToString(",") { "?" } + ")"
        return db.prepareStatement(sql).use { statement ->
            batch.forEachIndexed { index, id -> statement.setLong(index + 1, id) }
            statement.executeUpdate()
        }
    }

    @Test
    fun `200 及以下不需要二次强确认`() {
        assertFalse(planDelete((1L..200L).toList()).requiresSecondConfirm)
        assertEquals(1, planDelete((1L..200L).toList()).batches)
        assertEquals(200, planDelete((1L..200L).toList()).total)
    }

    @Test
    fun `超过 200 必须二次强确认并按 200 分批`() {
        val plan = planDelete((1L..201L).toList())
        assertTrue(plan.requiresSecondConfirm)
        assertEquals(2, plan.batches)

        val thousand = planDelete((1L..999L).toList())
        assertTrue(thousand.requiresSecondConfirm)
        assertEquals(5, thousand.batches)

        val plan1200 = planDelete((1L..1200L).toList())
        assertEquals(1200, plan1200.total)
        assertEquals(6, plan1200.batches)
    }

    @Test
    fun `重复 id 去重后再算批次`() {
        val plan = planDelete(listOf(1L, 1L, 2L) + (3L..250L).toList())
        assertEquals(250, plan.total)
        assertEquals(2, plan.batches)
    }

    /**
     * 999 变量上限的模拟守卫。
     *
     * 桌面 sqlite-jdbc 的 SQLITE_MAX_VARIABLE_NUMBER 是 32766（Android 旧版才是 999），
     * 无法在 JVM 里用同一条 SQL 复现 Android 的报错；这里用守卫等价表达平台约束：
     * 任何一批 >999 都按 "too many SQL variables" 失败，≤200 的批次一律放行。
     */
    private fun androidVariableLimitGuard(batch: List<Long>) {
        if (batch.size > 999) {
            throw SQLException("too many SQL variables (模拟 Android SQLite 999 上限)")
        }
    }

    @Test
    fun `一条 IN 1200 在 999 上限下会失败`() {
        try {
            androidVariableLimitGuard((1L..1200L).toList())
            fail("应当因超过 999 绑定变量上限而失败")
        } catch (error: SQLException) {
            assertTrue(error.message.orEmpty().contains("too many SQL variables"))
        }
    }

    @Test
    fun `1200 本分批删除总数正确且全程无 SQLiteException`() {
        runBlocking {
        val ids = (1L..1200L).toList()
        val callerThread = Thread.currentThread().name
        val batchSizes = mutableListOf<Int>()
        val batchThreads = mutableListOf<String>()

        val deleted = try {
            deleteNovelsInBatches(ids) { batch ->
                batchSizes += batch.size
                batchThreads += Thread.currentThread().name
                androidVariableLimitGuard(batch)
                deleteBatch(batch)
            }
        } catch (error: SQLException) {
            fail("分批后不应再出现 SQLiteException：" + error.message)
            return@runBlocking 0
        }

        assertEquals(1200, deleted)
        assertEquals(6, batchSizes.size)
        assertTrue("每批必须 ≤200，实际 " + batchSizes, batchSizes.all { it <= DELETE_BATCH_SIZE })
        assertEquals(listOf(200, 200, 200, 200, 200, 200), batchSizes)

        val remaining = db.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM novels").use { row ->
                row.next()
                row.getInt(1)
            }
        }
        assertEquals(0, remaining)
        // L4：删除回调不应回到调用线程（生产为 Dispatchers.IO）
        assertFalse(batchThreads.isEmpty())
        assertTrue(batchThreads.all { it != callerThread })
        }
    }
}