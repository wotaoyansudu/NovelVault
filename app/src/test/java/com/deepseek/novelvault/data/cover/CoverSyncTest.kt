package com.deepseek.novelvault.data.cover

import com.deepseek.novelvault.data.db.CoverDao
import com.deepseek.novelvault.data.db.PendingCover
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSyncTest {
    @Test
    fun missingFilesAndFailedDownloadsAreRetriedWithoutSavingDuplicateFiles() = runBlocking {
        val url = "https://example.org/shared.jpg"
        val directory = File("build/tmp/cover-sync-tests/" + UUID.randomUUID())
        val changes = Channel<Unit>(Channel.UNLIMITED)
        val attempts = Channel<String>(Channel.UNLIMITED)
        val links = Channel<Pair<Long, String>>(Channel.UNLIMITED)
        val unlinked = mutableListOf<String>()
        val dao = object : CoverDao {
            override suspend fun linkedFiles() = listOf("missing.jpg")
            override suspend fun unlinkMissing(missing: List<String>) { unlinked.addAll(missing) }
            override suspend fun pending() = listOf(PendingCover(7L, url), PendingCover(8L, url))
            override suspend fun attach(id: Long, url: String, name: String): Int {
                links.send(id to name)
                return 1
            }
        }
        var online = false
        val client = object : CoverHttpClient {
            override suspend fun download(url: String): ByteArray? {
                val result = if (online) byteArrayOf(5) else null
                attempts.send(url)
                return result
            }
        }
        val codec = object : CoverImageCodec {
            override fun encodeJpeg(source: ByteArray, maxHeightPx: Int, quality: Int) = source
        }
        val sync = CoverSync(dao, CoverStore(directory, client, codec, Dispatchers.Unconfined))
        val job = launch { sync.run(changes.receiveAsFlow()) }
        try {
            withTimeout(5000) {
                changes.send(Unit)
                assertEquals(url, attempts.receive())
                assertTrue(links.tryReceive().isFailure)
                assertEquals(listOf("missing.jpg"), unlinked)
                online = true
                sync.retryPending()
                assertEquals(url, attempts.receive())
                val name = CoverFileNames.fileNameFor(url)
                assertEquals(7L to name, links.receive())
                assertEquals(8L to name, links.receive())
                assertTrue(attempts.tryReceive().isFailure)
                assertEquals(listOf(name), directory.list()!!.toList())
            }
        } finally {
            job.cancelAndJoin()
        }
    }
}
