package com.deepseek.novelvault.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/04 §1「预置数据」与 docs/01 FR-SRC-01 的一致性检查。
 * 纯 JVM 测试：不启动 Android，也不碰 Room，跑得足够快，适合每次构建前跑。
 */
class SourceSeedTest {

    @Test
    fun `预置来源为 7 条且顺序与 docs 一致`() {
        assertEquals(
            listOf("起点中文网", "番茄小说", "刺猬猫", "飞卢", "菠萝包轻小说", "次元姬", "其它"),
            SourceSeed.INITIAL.map { it.name },
        )
    }

    @Test
    fun `site_key 与 sort_order 按 docs 04 落定`() {
        val seeds = SourceSeed.INITIAL
        assertEquals(
            listOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg", null, null),
            seeds.map { it.siteKey },
        )
        assertEquals(listOf(10, 20, 30, 40, 50, 60, 999), seeds.map { it.sortOrder })
        assertTrue(seeds.all { it.builtIn })
    }

    @Test
    fun `isFetchable 仅对五站为 true`() {
        assertEquals(setOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg"), SourceSeed.FETCHABLE_SITE_KEYS)
        listOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg").forEach { key ->
            assertTrue("应可抓取: " + key, SourceSeed.isFetchable(key))
        }
        listOf(null, "", "unknown", "FALOO").forEach { key ->
            assertFalse("应仅手动: " + key, SourceSeed.isFetchable(key))
        }
        SourceSeed.INITIAL.forEach { seed ->
            assertEquals(
                seed.siteKey in SourceSeed.FETCHABLE_SITE_KEYS,
                SourceSeed.isFetchable(seed.siteKey),
            )
        }
    }

    @Test
    fun `名称唯一，不会触发 UNIQUE 约束`() {
        val names = SourceSeed.INITIAL.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `绑定参数顺序与 INSERT 占位符一致`() {
        val args = SourceSeed.seedArgs(SourceSeed.INITIAL.first())
        assertEquals("起点中文网", args[0])
        assertEquals("qidian", args[1])
        assertEquals(10, args[2])
        assertEquals(1, args[3])
        assertEquals(4, SourceSeed.INSERT_SQL.count { it == '?' })
    }

    @Test
    fun `实体映射不丢字段`() {
        val entity = SourceSeed.INITIAL[3].toEntity()
        assertEquals("飞卢", entity.name)
        assertEquals("faloo", entity.siteKey)
        assertEquals(40, entity.sortOrder)
        assertTrue(entity.builtIn)
        assertEquals(0L, entity.id) // 自增主键交给 Room
        assertEquals("sfacg", SourceSeed.INITIAL[4].siteKey)
        assertNull(SourceSeed.INITIAL[5].siteKey)
    }
}
