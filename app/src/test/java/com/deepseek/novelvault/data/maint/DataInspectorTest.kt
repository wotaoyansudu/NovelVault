package com.deepseek.novelvault.data.maint

import com.deepseek.novelvault.core.time.Clock
import java.io.File
import java.sql.Connection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

class DataInspectorTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun prepare() {
            MaintenanceTestDb.prepareDriver()
        }
    }

    private class FixedClock : Clock {
        override fun nowMillis(): Long = 1_234L
    }

    private lateinit var db: Connection
    private lateinit var gateway: JdbcMaintenanceGateway
    private lateinit var covers: File
    private lateinit var inspector: DataInspector

    @Before
    fun setUp() {
        db = MaintenanceTestDb.open()
        gateway = JdbcMaintenanceGateway(db)
        covers = MaintenanceTestDb.newCoversDir()
        inspector = DataInspector(gateway, covers, FixedClock())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun coverFile(name: String) {
        File(covers, name).writeBytes(byteArrayOf(1, 2, 3))
    }

    @Test
    fun healthyLibraryReportsNoIssues() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", rating = 8.0, coverFile = "cover.jpg")
        coverFile("cover.jpg")

        val report = inspector.check()

        assertEquals(0, report.orphanTagLinks)
        assertTrue(report.duplicateNovels.isEmpty())
        assertTrue(report.orphanCovers.isEmpty())
        assertTrue(report.missingCovers.isEmpty())
        assertTrue(report.invalidRatings.isEmpty())
        assertTrue(report.emptyTitles.isEmpty())
        assertEquals(1, report.totalNovels)
        assertEquals(1_234L, report.checkedAt)
        assertTrue(report.isHealthy())
    }

    @Test
    fun missingCoverIsListedButDoesNotMakeReportUnhealthy() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", coverFile = "missing.jpg")

        val report = inspector.check()

        assertEquals(listOf(1L), report.missingCovers)
        assertTrue(report.orphanCovers.isEmpty())
        assertTrue(report.isHealthy())
    }

    @Test
    fun orphanTagLinkIsDetected() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来")
        MaintenanceTestDb.insertTag(db, 1L, "仙侠")
        MaintenanceTestDb.insertTagLink(db, 1L, 1L)
        MaintenanceTestDb.setForeignKeys(db, false)
        MaintenanceTestDb.insertTagLink(db, 1L, 999L)
        MaintenanceTestDb.setForeignKeys(db, true)

        val report = inspector.check()

        assertEquals(1, report.orphanTagLinks)
        assertFalse(report.isHealthy())
    }

    @Test
    fun duplicateNovelsAreGroupedByDedupKey() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.dropDedupIndex(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", createdAt = 1_000L)
        MaintenanceTestDb.insertNovel(db, 2L, "剑来", titleNorm = "剑来", createdAt = 2_000L)

        val report = inspector.check()

        assertEquals(1, report.duplicateNovels.size)
        val group = report.duplicateNovels.single()
        assertEquals("剑来", group.titleNorm)
        assertEquals("", group.authorNorm)
        assertEquals(1L, group.sourceId)
        assertEquals(listOf(1L, 2L), group.novels.map { it.id }.sorted())
        assertEquals(listOf(1_000L, 2_000L), group.novels.map { it.createdAt })
        assertEquals(listOf("剑来", "剑来"), group.novels.map { it.title })
        assertFalse(report.isHealthy())
    }

    @Test
    fun orphanCoverFileIsDetected() = runBlocking {
        coverFile("orphan.jpg")

        val report = inspector.check()

        assertEquals(listOf("orphan.jpg"), report.orphanCovers)
        assertFalse(report.isHealthy())
    }

    @Test
    fun invalidRatingsAreDetected() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "过高", titleNorm = "过高", rating = 10.5)
        MaintenanceTestDb.insertNovel(db, 2L, "过低", titleNorm = "过低", rating = -0.5)

        val report = inspector.check()

        assertEquals(listOf(1L, 2L), report.invalidRatings.sorted())
        assertFalse(report.isHealthy())
    }

    @Test
    fun emptyTitlesAreDetected() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "   ", titleNorm = "")

        val report = inspector.check()

        assertEquals(listOf(1L), report.emptyTitles)
        assertFalse(report.isHealthy())
    }

    @Test
    fun checkIsReadOnlyForDataAndFiles() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", rating = 8.0, coverFile = "cover.jpg")
        MaintenanceTestDb.insertTag(db, 1L, "仙侠")
        MaintenanceTestDb.insertTagLink(db, 1L, 1L)
        coverFile("cover.jpg")
        coverFile("orphan.jpg")

        val before = snapshot()
        inspector.check()
        val after = snapshot()

        assertEquals(before, after)
        assertEquals(setOf("cover.jpg", "orphan.jpg"), covers.list()!!.toSet())
    }

    private fun snapshot(): List<String> {
        val result = mutableListOf<String>()
        for (table in listOf("sources", "novels", "tags", "novel_tags")) {
            db.createStatement().use { statement ->
                statement.executeQuery("SELECT * FROM " + table + " ORDER BY rowid").use { rows ->
                    val columns = rows.metaData.columnCount
                    while (rows.next()) {
                        val row = StringBuilder(table).append('|')
                        for (index in 1..columns) row.append(rows.getString(index)).append('|')
                        result += row.toString()
                    }
                }
            }
        }
        return result
    }
}
