package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.db.SourceSeed
import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 来源 → 输入模式 / 搜索目标：添加页只认这张表，不在 UI 里写 if-else。 */
class AddBookModeTest {

    @Test
    fun 七个预置来源各自映射到正确的模式() {
        val expected = mapOf(
            "起点中文网" to AddBookMode.SEARCH,
            "番茄小说" to AddBookMode.SEARCH,
            "刺猬猫" to AddBookMode.SEARCH,
            "飞卢" to AddBookMode.SEARCH,
            "菠萝包轻小说" to AddBookMode.SEARCH,
            "次元姬" to AddBookMode.MANUAL_ONLY,
            "其它" to AddBookMode.MANUAL_ONLY,
        )

        assertEquals(7, SourceSeed.INITIAL.size)
        for (seed in SourceSeed.INITIAL) {
            assertEquals(
                "来源「" + seed.name + "」的模式不对",
                expected.getValue(seed.name),
                AddBookModes.modeForSiteKey(seed.siteKey),
            )
        }
    }

    @Test
    fun 纯分类与未知站点一律只能手动填写() {
        assertEquals(AddBookMode.MANUAL_ONLY, AddBookModes.modeForSiteKey(null))
        assertEquals(AddBookMode.MANUAL_ONLY, AddBookModes.modeForSiteKey(""))
        assertEquals(AddBookMode.MANUAL_ONLY, AddBookModes.modeForSiteKey("unknown"))
        assertEquals(AddBookMode.MANUAL_ONLY, AddBookModes.modeForSiteKey("QIDIAN"))
    }

    @Test
    fun 全部只并查可搜索的五站() {
        assertEquals(AddBookMode.SEARCH, AddBookModes.modeFor(AddSourceChoice.All))
        assertEquals(
            listOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg"),
            AddBookModes.searchTargets(AddSourceChoice.All),
        )
        assertTrue("番茄进入「全部」并查", "fanqie" in AddBookModes.searchTargets(AddSourceChoice.All))
    }

    @Test
    fun 具体来源的搜索目标() {
        assertEquals(
            listOf("qidian"),
            AddBookModes.searchTargets(AddSourceChoice.Site(sourceId = 1L, siteKey = "qidian")),
        )
        assertEquals(
            "番茄支持书名搜索",
            listOf("fanqie"),
            AddBookModes.searchTargets(AddSourceChoice.Site(sourceId = 2L, siteKey = "fanqie")),
        )
        assertEquals(
            "纯分类来源不发起搜索",
            emptyList<String>(),
            AddBookModes.searchTargets(AddSourceChoice.Site(sourceId = 5L, siteKey = null)),
        )
        assertEquals(
            listOf("sfacg"),
            AddBookModes.searchTargets(AddSourceChoice.Site(sourceId = 5L, siteKey = "sfacg")),
        )
    }

    @Test
    fun 模式表与来源预置及选择器不会漂移() {
        assertEquals(
            "可搜索站点 = 有适配器的五站",
            SourceSeed.FETCHABLE_SITE_KEYS,
            AddBookModes.SEARCHABLE_SITE_KEYS.toSet(),
        )
        assertEquals(SiteSelectors.Fanqie.SITE_KEY, AddBookModes.PASTE_LINK_SITE_KEY)
        assertEquals(
            setOf(
                SiteSelectors.Qidian.SITE_KEY,
                SiteSelectors.Fanqie.SITE_KEY,
                SiteSelectors.Ciweimao.SITE_KEY,
                SiteSelectors.Feiloo.SITE_KEY,
                SiteSelectors.Sfacg.SITE_KEY,
            ),
            AddBookModes.SEARCHABLE_SITE_KEYS.toSet(),
        )
        for (siteKey in AddBookModes.SEARCHABLE_SITE_KEYS) {
            assertTrue(siteKey + " 必须被 SourceSeed 认作可抓取", SourceSeed.isFetchable(siteKey))
        }
    }
}
