package com.deepseek.novelvault.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F4：批量标签聚合。
 *
 * - 调用次数 = ceil(n / 200)，不是 n（无 N+1）；
 * - 每批 IN ≤200；
 * - 每个请求 id 都有 key（无标签为空 list）；
 * - 1200 本时第 1001~1200 本的标签也完整返回。
 */
class TagAggregationTest {

    private fun fakeRepo(novelTagDao: FakeNovelTagDao = FakeNovelTagDao()): NovelRepository =
        NovelRepository(
            novelDao = FakeNovelDao(),
            novelTagDao = novelTagDao,
            tagDao = FakeTagDao(),
            sourceDao = FakeSourceDao(),
            transactionRunner = RecordingTransactionRunner(),
            clock = FakeClock(),
            coverFileStore = RecordingCoverFileStore(),
        )

    @Test
    fun 空集合不发起查询() = runBlocking {
        val dao = FakeNovelTagDao()
        val repo = fakeRepo(dao)
        assertEquals(emptyMap<Long, List<String>>(), repo.tagsForNovels(emptyList()))
        assertEquals(0, dao.tagNamesForNovelsCalls)
        assertEquals(0, dao.tagsForNovelCalls)
    }

    @Test
    fun 批量1200本按200分6批且后200本标签完整() = runBlocking {
        val dao = FakeNovelTagDao()
        val repo = fakeRepo(dao)
        val ids = (1L..1200L).toList()
        ids.forEach { id -> dao.tagNamesByNovel[id] = listOf("标签" + id, "共享") }

        val tags = repo.tagsForNovels(ids)

        assertEquals("1200 本应分 6 批", 6, dao.tagNamesForNovelsCalls)
        assertEquals("每批 ≤200", 6, dao.tagNamesForNovelsBatches.size)
        dao.tagNamesForNovelsBatches.forEach { batch ->
            assertTrue("批大小 " + batch.size + " 超过 200", batch.size <= 200)
            assertEquals(200, batch.size)
        }
        assertEquals(1200, tags.size)
        assertEquals(listOf("标签1001", "共享"), tags[1001L])
        assertEquals(listOf("标签1200", "共享"), tags[1200L])
        assertEquals("无逐本查询（无 N+1）", 0, dao.tagsForNovelCalls)
    }

    @Test
    fun 批量200与201的边界分批() = runBlocking {
        val dao = FakeNovelTagDao()
        val repo = fakeRepo(dao)
        (1L..201L).forEach { id -> dao.tagNamesByNovel[id] = listOf("t" + id) }

        repo.tagsForNovels((1L..200L).toList())
        assertEquals(1, dao.tagNamesForNovelsCalls)

        dao.tagNamesForNovelsCalls = 0
        dao.tagNamesForNovelsBatches.clear()
        repo.tagsForNovels((1L..201L).toList())
        assertEquals(2, dao.tagNamesForNovelsCalls)
        assertEquals(listOf(200, 1), dao.tagNamesForNovelsBatches.map { it.size })
    }

    @Test
    fun 每本多标签完整且无标签也有key() = runBlocking {
        val dao = FakeNovelTagDao()
        val repo = fakeRepo(dao)
        dao.tagNamesByNovel[1L] = listOf("仙侠", "宗门流", "系统流")
        dao.tagNamesByNovel[2L] = listOf("都市")
        // 3 号没有任何标签

        val tags = repo.tagsForNovels(listOf(1L, 2L, 3L))

        assertEquals(listOf("仙侠", "宗门流", "系统流"), tags[1L])
        assertEquals(listOf("都市"), tags[2L])
        assertEquals(emptyList<String>(), tags[3L])
        assertEquals(setOf(1L, 2L, 3L), tags.keys)
        assertEquals(0, dao.tagsForNovelCalls)
    }

    @Test
    fun 重复id去重且只查一次() = runBlocking {
        val dao = FakeNovelTagDao()
        val repo = fakeRepo(dao)
        dao.tagNamesByNovel[1L] = listOf("a")
        dao.tagNamesByNovel[2L] = listOf("b")

        val tags = repo.tagsForNovels(listOf(1L, 1L, 2L))

        assertEquals(1, dao.tagNamesForNovelsCalls)
        assertEquals(listOf(1L, 2L), dao.tagNamesForNovelsBatches.first())
        assertEquals(setOf(1L, 2L), tags.keys)
    }
}
