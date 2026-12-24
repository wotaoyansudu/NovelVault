package com.deepseek.novelvault.data.maint

import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.data.cover.CoverHttpClient
import com.deepseek.novelvault.data.cover.CoverImageCodec
import com.deepseek.novelvault.data.cover.CoverStore
import java.io.File
import java.sql.Connection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

class DataMaintenanceTest {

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
    private lateinit var maintenance: DataMaintenance
    private lateinit var inspector: DataInspector

    @Before
    fun setUp() {
        db = MaintenanceTestDb.open()
        gateway = JdbcMaintenanceGateway(db)
        covers = MaintenanceTestDb.newCoversDir()
        val coverStore = CoverStore(
            directory = covers,
            httpClient = object : CoverHttpClient {
                override suspend fun download(url: String): ByteArray? = null
            },
            codec = object : CoverImageCodec {
                override fun encodeJpeg(source: ByteArray, maxHeightPx: Int, quality: Int): ByteArray? = null
            },
            ioDispatcher = Dispatchers.Unconfined,
        )
        maintenance = DataMaintenance(gateway, coverStore)
        inspector = DataInspector(gateway, covers, FixedClock())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun cleanOrphanTagLinksOnlyRemovesOrphans() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来")
        MaintenanceTestDb.insertTag(db, 1L, "仙侠")
        MaintenanceTestDb.insertTagLink(db, 1L, 1L)
        MaintenanceTestDb.setForeignKeys(db, false)
        MaintenanceTestDb.insertTagLink(db, 1L, 999L)
        MaintenanceTestDb.setForeignKeys(db, true)

        val removed = maintenance.cleanOrphanTagLinks()

        assertEquals(1, removed)
        assertEquals(1, MaintenanceTestDb.count(db, "novel_tags"))
        assertEquals(0, maintenance.cleanOrphanTagLinks())
    }

    @Test
    fun cleanOrphanCoversOnlyRemovesUnreferencedFiles() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", coverFile = "keep.jpg")
        File(covers, "keep.jpg").writeBytes(byteArrayOf(1))
        File(covers, "orphan.jpg").writeBytes(byteArrayOf(2))
        File(covers, "note.tmp").writeBytes(byteArrayOf(3))

        val report = inspector.check()
        assertEquals(listOf("note.tmp", "orphan.jpg"), report.orphanCovers)

        val removed = maintenance.cleanOrphanCovers(report)

        assertEquals(2, removed)
        assertTrue(File(covers, "keep.jpg").isFile)
        assertFalse(File(covers, "orphan.jpg").exists())
        assertFalse(File(covers, "note.tmp").exists())
        val after = inspector.check()
        assertTrue(after.orphanCovers.isEmpty())
        assertTrue(after.isHealthy())
    }

    @Test
    fun cleanOrphanCoversDoesNothingForMissingCover() = runBlocking {
        MaintenanceTestDb.insertSource(db)
        MaintenanceTestDb.insertNovel(db, 1L, "剑来", titleNorm = "剑来", coverFile = "missing.jpg")

        val report = inspector.check()
        assertEquals(listOf(1L), report.missingCovers)
        assertEquals(0, maintenance.cleanOrphanCovers(report))

        val after = inspector.check()
        assertEquals(listOf(1L), after.missingCovers)
        assertTrue(after.isHealthy())
    }
}
