package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** M6.9 来源/标签管理的仓库层契约：计数、排序、改名冲突、删除解除关联。 */
class ManageRepositoryTest {

    private val sourceDao = FakeSourceDao()
    private val novelDao = FakeNovelDao()
    private val tagDao = FakeTagDao()
    private val transactions = RecordingTransactionRunner()

    private fun sourceRepo() = SourceRepository(sourceDao, novelDao, transactions)

    private fun tagRepo() = TagRepository(tagDao, transactions)

    @Test
    fun 来源按sortOrder返回并带每来源书籍数() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "起点中文网", siteKey = "qidian", sortOrder = 30, builtIn = true)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "番茄小说", siteKey = "fanqie", sortOrder = 10, builtIn = true)
        sourceDao.sources[3L] = SourceEntity(id = 3L, name = "自定义", siteKey = null, sortOrder = 20, builtIn = false)
        sourceDao.bookCounts[1L] = 3
        sourceDao.bookCounts[2L] = 0
        sourceDao.bookCounts[3L] = 7

        val rows = sourceRepo().allWithCount()

        assertEquals(listOf("番茄小说", "自定义", "起点中文网"), rows.map { it.source.name })
        assertEquals(listOf(0, 7, 3), rows.map { it.bookCount })
    }

    @Test
    fun 来源上移下移会重写sortOrder并持久化() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "A", siteKey = null, sortOrder = 10, builtIn = true)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "B", siteKey = null, sortOrder = 20, builtIn = false)
        sourceDao.sources[3L] = SourceEntity(id = 3L, name = "C", siteKey = null, sortOrder = 30, builtIn = false)
        val repo = sourceRepo()

        repo.move(2L, up = true)
        assertEquals(listOf("B", "A", "C"), repo.all().sortedWith(compareBy({ it.sortOrder }, { it.id })).map { it.name })
        assertEquals(listOf(10, 20, 30), repo.all().sortedBy { it.sortOrder }.map { it.sortOrder })

        repo.move(2L, up = false)
        assertEquals(listOf("A", "B", "C"), repo.all().sortedBy { it.sortOrder }.map { it.name })
        assertEquals(listOf(10, 20, 30), repo.all().sortedBy { it.sortOrder }.map { it.sortOrder })
    }

    @Test
    fun 来源sortOrder重复时移动仍得到确定顺序() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "A", siteKey = null, sortOrder = 10, builtIn = true)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "B", siteKey = null, sortOrder = 10, builtIn = false)
        sourceDao.sources[3L] = SourceEntity(id = 3L, name = "C", siteKey = null, sortOrder = 10, builtIn = false)
        val repo = sourceRepo()

        repo.move(2L, up = true)

        assertEquals(listOf("B", "A", "C"), repo.all().sortedBy { it.sortOrder }.map { it.name })
        assertEquals(listOf(10, 20, 30), repo.all().sortedBy { it.sortOrder }.map { it.sortOrder })
    }

    @Test
    fun 来源排序边界不动且不丢数据() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "A", siteKey = null, sortOrder = 10, builtIn = true)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "B", siteKey = null, sortOrder = 20, builtIn = false)
        val repo = sourceRepo()

        repo.move(1L, up = true)
        repo.move(2L, up = false)

        assertEquals(listOf("A", "B"), repo.all().sortedBy { it.sortOrder }.map { it.name })
    }

    @Test
    fun 来源改名唯一冲突且预置来源允许改名() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "起点中文网", siteKey = "qidian", sortOrder = 10, builtIn = true)
        sourceDao.sources[2L] = SourceEntity(id = 2L, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = false)
        val repo = sourceRepo()

        try {
            repo.rename(2L, "起点中文网")
            fail("重名来源应被拒绝")
        } catch (expected: DuplicateSourceNameException) {
            assertEquals("起点中文网", expected.name)
        }

        repo.rename(1L, "起点主站")
        assertEquals("起点主站", sourceDao.byId(1L)!!.name)
        assertTrue(sourceDao.byId(1L)!!.builtIn)
    }

    @Test
    fun 零本书的自定义来源直接删除() = runBlocking {
        sourceDao.sources[1L] = SourceEntity(id = 1L, name = "空来源", siteKey = null, sortOrder = 10, builtIn = false)
        val repo = sourceRepo()

        repo.delete(1L)

        assertFalse(sourceDao.sources.containsKey(1L))
    }

    @Test
    fun 标签删除先解除关联再删标签且书不受影响() = runBlocking {
        tagDao.tags[1L] = TagEntity(id = 1L, name = "仙侠", createdAt = 1L)
        tagDao.tags[2L] = TagEntity(id = 2L, name = "修真", createdAt = 1L)
        tagDao.links += 1L to 1L
        tagDao.links += 2L to 1L
        tagDao.links += 2L to 2L

        tagRepo().delete(1L)

        assertFalse(tagDao.tags.containsKey(1L))
        assertEquals(setOf(2L to 2L), tagDao.links)
        assertEquals(1, transactions.runs)
    }

    @Test
    fun 标签合并去重并保留目标标签() = runBlocking {
        tagDao.tags[1L] = TagEntity(id = 1L, name = "仙侠", createdAt = 1L)
        tagDao.tags[2L] = TagEntity(id = 2L, name = "修真", createdAt = 1L)
        tagDao.links += 1L to 1L
        tagDao.links += 2L to 1L
        tagDao.links += 2L to 2L

        tagRepo().merge(1L, 2L)

        assertEquals(setOf(1L to 2L, 2L to 2L), tagDao.links)
        assertEquals(setOf(2L), tagDao.tags.keys)
        assertEquals(1, transactions.runs)
    }
}
