package com.deepseek.novelvault.data.cover

import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverStoreTest {

    private class FakeHttpClient(
        private val responder: (String) -> ByteArray?,
    ) : CoverHttpClient {
        val calls = mutableListOf<String>()

        override suspend fun download(url: String): ByteArray? {
            calls += url
            return responder(url)
        }
    }

    private class FakeCodec(
        private val responses: Map<Int, ByteArray?>,
    ) : CoverImageCodec {
        val qualities = mutableListOf<Int>()
        val maxHeights = mutableListOf<Int>()

        override fun encodeJpeg(source: ByteArray, maxHeightPx: Int, quality: Int): ByteArray? {
            qualities += quality
            maxHeights += maxHeightPx
            return responses[quality]
        }
    }

    private fun freshDirectory(): File =
        File("build/tmp/cover-store-tests/" + UUID.randomUUID())

    private fun store(
        directory: File,
        http: CoverHttpClient,
        codec: CoverImageCodec,
    ) = CoverStore(directory, http, codec, Dispatchers.Unconfined)

    @Test
    fun repeatedSaveUsesPersistentFileWithoutNetworking() = runBlocking {
        val directory = freshDirectory()
        val url = "https://example.com/shared.jpg"
        val http = FakeHttpClient { byteArrayOf(1) }
        val codec = FakeCodec(mapOf(85 to byteArrayOf(3)))
        val name = store(directory, http, codec).save(1L, url)!!
        assertEquals(name, store(directory, http, codec).save(2L, url))
        assertEquals(listOf(url), http.calls)
        assertEquals(listOf(name), directory.list()!!.toList())
        File(directory, name).writeBytes(byteArrayOf())
        assertEquals(name, store(directory, http, codec).save(3L, url))
        assertEquals(2, http.calls.size)
    }

    @Test
    fun falooUsesHttpsForLegacyCoversOnlyOnExactHost() {
        assertEquals("https://img.faloo.com/a.jpg", "http://img.faloo.com/a.jpg".secureCoverUrl())
        val other = "http://img.faloo.com.example.org/a.jpg"
        assertEquals(other, other.secureCoverUrl())
    }

    @Test
    fun saveWritesSha1FileNameAndReturnsIt() = runBlocking {
        val directory = freshDirectory()
        val url = "https://example.com/a.jpg"
        val http = FakeHttpClient { byteArrayOf(1, 2, 3) }
        val codec = FakeCodec(mapOf(85 to ByteArray(1000) { 7 }))

        val fileName = store(directory, http, codec).save(novelId = 1L, url = url)

        assertEquals(CoverFileNames.fileNameFor(url), fileName)
        val saved = File(directory, fileName!!)
        assertTrue(saved.isFile)
        assertArrayEquals(ByteArray(1000) { 7 }, saved.readBytes())
        assertEquals(listOf(85), codec.qualities)
        assertEquals(listOf(CoverImageSizing.MAX_HEIGHT_PX), codec.maxHeights)
    }

    @Test
    fun oversizedFirstPassIsReencodedAtQuality70() = runBlocking {
        val directory = freshDirectory()
        val firstPass = ByteArray(CoverQuality.SIZE_THRESHOLD_BYTES + 1)
        val secondPass = ByteArray(4321)
        val codec = FakeCodec(mapOf(85 to firstPass, 70 to secondPass))

        val fileName = store(directory, FakeHttpClient { byteArrayOf(9) }, codec)
            .save(1L, "https://example.com/big.jpg")

        assertEquals(listOf(85, 70), codec.qualities)
        assertEquals(secondPass.size.toLong(), File(directory, fileName!!).length())
    }

    @Test
    fun exactlyThresholdDoesNotTriggerSecondPass() = runBlocking {
        val directory = freshDirectory()
        val firstPass = ByteArray(CoverQuality.SIZE_THRESHOLD_BYTES)
        val codec = FakeCodec(mapOf(85 to firstPass, 70 to ByteArray(1)))

        store(directory, FakeHttpClient { byteArrayOf(1) }, codec)
            .save(1L, "https://example.com/exact.jpg")

        assertEquals(listOf(85), codec.qualities)
    }

    @Test
    fun invalidOrNullUrlReturnsNullWithoutDownloading() = runBlocking {
        val http = FakeHttpClient { error("should not download") }
        val codec = FakeCodec(mapOf(85 to ByteArray(1)))
        val store = store(freshDirectory(), http, codec)

        assertNull(store.save(1L, null))
        assertNull(store.save(1L, "   "))
        assertNull(store.save(1L, "ftp://example.com/a.jpg"))
        assertNull(store.save(1L, "not a url"))
        assertTrue(http.calls.isEmpty())
    }

    @Test
    fun downloadFailureReturnsNullAndDoesNotThrow() = runBlocking {
        val http = FakeHttpClient { throw RuntimeException("network down") }
        val codec = FakeCodec(mapOf(85 to ByteArray(1)))

        assertNull(store(freshDirectory(), http, codec).save(1L, "https://example.com/x.jpg"))
    }

    @Test
    fun codecFailureReturnsNullAndDoesNotWriteFile() = runBlocking {
        val directory = freshDirectory()
        val codec = FakeCodec(mapOf(85 to null))

        val fileName = store(directory, FakeHttpClient { byteArrayOf(1) }, codec)
            .save(1L, "https://example.com/broken.jpg")

        assertNull(fileName)
        assertFalse(directory.exists() && directory.listFiles()?.isNotEmpty() == true)
    }

    @Test
    fun deleteOrphansOnlyRemovesFilesNotInValidSet() = runBlocking {
        val directory = freshDirectory().apply { mkdirs() }
        File(directory, "keep.jpg").writeBytes(byteArrayOf(1))
        File(directory, "orphan.jpg").writeBytes(byteArrayOf(2))
        File(directory, "temp.tmp").writeBytes(byteArrayOf(3))

        val deleted = store(directory, FakeHttpClient { null }, FakeCodec(emptyMap()))
            .deleteOrphans(setOf("keep.jpg"))

        assertEquals(2, deleted)
        assertTrue(File(directory, "keep.jpg").isFile)
        assertFalse(File(directory, "orphan.jpg").exists())
        assertFalse(File(directory, "temp.tmp").exists())
    }

    @Test
    fun deleteOrphansOnMissingDirectoryReturnsZero() = runBlocking {
        val deleted = store(freshDirectory(), FakeHttpClient { null }, FakeCodec(emptyMap()))
            .deleteOrphans(setOf("a.jpg"))
        assertEquals(0, deleted)
    }
}
