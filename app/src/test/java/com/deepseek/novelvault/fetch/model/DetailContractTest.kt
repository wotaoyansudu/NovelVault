package com.deepseek.novelvault.fetch.model

import com.deepseek.novelvault.fetch.selectors.SiteSelectors
import com.deepseek.novelvault.fetch.site.CiweimaoParser
import com.deepseek.novelvault.fetch.site.FanqieParser
import com.deepseek.novelvault.fetch.site.FeilooParser
import com.deepseek.novelvault.fetch.site.Fixtures
import com.deepseek.novelvault.fetch.site.QidianParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 详情字段完整度的「单测表」：四站各跑一遍，断言 [DetailContracts] 说的「哪些字段可以为空」
 * 与解析器的真实行为一致，且**必填字段缺失时是 Parse 失败而不是半截详情**。
 *
 * 数据来源：app/src/test/resources/fixtures 的四份真实页面裁剪（2026-11 录制）。
 */
class DetailContractTest {

    private class SiteCase(
        val siteKey: String,
        val siteName: String,
        val detailUrl: String,
        val fixture: String,
        /** 该站详情页里没有状态文案时，解析器应给 null（飞卢例外：恒为 UNKNOWN）。 */
        val parsesToNullWhenStatusMissing: Boolean,
        val parse: (String, String) -> BookDetail,
        /** fixture 里的真实状态（飞卢恒为 UNKNOWN）。 */
        val fixtureStatus: NovelStatus,
    )

    private val cases = listOf(
        SiteCase(
            siteKey = "qidian",
            siteName = "起点",
            detailUrl = "https://m.qidian.com/book/1010868264/",
            fixture = "qidian_page.html",
            parsesToNullWhenStatusMissing = true,
            parse = QidianParser::parseDetail,
            fixtureStatus = NovelStatus.FINISHED,
        ),
        SiteCase(
            siteKey = "ciweimao",
            siteName = "刺猬猫",
            detailUrl = "https://www.ciweimao.com/book/100509717",
            fixture = "ciweimao_page.html",
            parsesToNullWhenStatusMissing = true,
            parse = CiweimaoParser::parseDetail,
            fixtureStatus = NovelStatus.SERIALIZING,
        ),
        SiteCase(
            siteKey = "fanqie",
            siteName = "番茄",
            detailUrl = "https://fanqienovel.com/page/7075952796322761739",
            fixture = "fanqie_page.html",
            parsesToNullWhenStatusMissing = true,
            parse = FanqieParser::parseDetail,
            fixtureStatus = NovelStatus.SERIALIZING,
        ),
        SiteCase(
            siteKey = "faloo",
            siteName = "飞卢",
            detailUrl = "https://b.faloo.com/1482619.html",
            fixture = "feiloo_page.html",
            parsesToNullWhenStatusMissing = false,
            parse = FeilooParser::parseDetail,
            fixtureStatus = NovelStatus.UNKNOWN,
        ),
    )

    // ---------- 契约表本身 ----------

    @Test
    fun `契约表覆盖已实现的五站且键与选择器一致`() {
        assertEquals(
            setOf("qidian", "ciweimao", "fanqie", "faloo", "sfacg"),
            DetailContracts.SITE_CONTRACTS.keys,
        )
        assertEquals(
            "契约表的站点键必须与 SiteSelectors.SITE_KEY 一致（改键时两边一起改）",
            setOf(
                SiteSelectors.Qidian.SITE_KEY,
                SiteSelectors.Ciweimao.SITE_KEY,
                SiteSelectors.Fanqie.SITE_KEY,
                SiteSelectors.Feiloo.SITE_KEY,
                SiteSelectors.Sfacg.SITE_KEY,
            ),
            DetailContracts.SITE_CONTRACTS.keys,
        )
        for (case in cases) {
            val contract = DetailContracts.forSite(case.siteKey)
            assertEquals(case.siteKey, contract.siteKey)
            assertTrue(
                case.siteName + " 必须允许缺通用可选字段",
                contract.mayBeMissing.containsAll(DetailContracts.COMMON_OPTIONAL_FIELDS),
            )
            assertTrue(
                case.siteName + " 的必填字段不允许出现在 mayBeMissing 里",
                contract.mayBeMissing.none { it in DetailContracts.REQUIRED_FIELDS },
            )
        }
    }

    @Test
    fun `只有飞卢的状态是恒定的而其余三站允许缺状态`() {
        assertFalse(
            "飞卢解析器恒给 UNKNOWN，STATUS 不应出现在 mayBeMissing 里",
            DetailContracts.FALOO.allows(DetailField.STATUS),
        )
        for (case in cases.filter { it.siteKey != "faloo" }) {
            assertTrue(
                case.siteName + " 页面没有状态文案时给 null，STATUS 必须在 mayBeMissing 里",
                DetailContracts.forSite(case.siteKey).allows(DetailField.STATUS),
            )
        }
        // 必填/可选的划分本身
        assertEquals(
            setOf(DetailField.TITLE, DetailField.SITE_BOOK_ID, DetailField.URL),
            DetailContracts.REQUIRED_FIELDS,
        )
        assertEquals(
            setOf(
                DetailField.AUTHOR,
                DetailField.WORD_COUNT,
                DetailField.COVER_URL,
                DetailField.INTRO,
            ),
            DetailContracts.COMMON_OPTIONAL_FIELDS,
        )
    }

    @Test
    fun `未登记站点按最宽松契约处理`() {
        assertEquals(DetailContracts.UNKNOWN_SITE, DetailContracts.forSite(null))
        assertEquals(DetailContracts.UNKNOWN_SITE, DetailContracts.forSite("unknown"))

        val sparse = BookDetail(
            title = "手动录入的书",
            author = null,
            wordCount = null,
            status = null,
            coverUrl = null,
            intro = null,
            siteBookId = "42",
            url = "https://example.com/book/42",
        )
        assertEquals(
            "未登记站点除必填字段外都可以缺",
            emptySet<DetailField>(),
            sparse.contractViolations("unknown"),
        )
        assertEquals(emptySet<DetailField>(), sparse.contractViolations(null))
    }

    // ---------- 真实 fixture 是否满足契约 ----------

    @Test
    fun `四站真实详情都满足各自契约且必填字段齐全`() {
        for (case in cases) {
            val detail = case.parse(Fixtures.read(case.fixture), case.detailUrl)

            assertTrue(case.siteName + " title 不得为空白", detail.title.isNotBlank())
            assertTrue(case.siteName + " siteBookId 不得为空白", detail.siteBookId.isNotBlank())
            assertTrue(case.siteName + " url 不得为空白", detail.url.isNotBlank())
            assertEquals(
                case.siteName + " fixture 违反了契约：" + detail.nullFields(),
                emptySet<DetailField>(),
                detail.contractViolations(case.siteKey),
            )
            assertEquals(
                case.siteName + " fixture 里的状态应被解析出来（飞卢为 UNKNOWN）",
                case.fixtureStatus,
                detail.statusOrUnknown(),
            )
        }
    }

    // ---------- 字段缺失时的真实行为 ----------

    @Test
    fun `番茄缺字数与状态时给null而不是猜值`() {
        // 只保留书名的页面：字数(.info-count-word)与状态(.info-label-yellow)都不存在。
        val sparseHtml = "<html><body><h1 class=\"info-name\">高手下山，我有九个无敌师父！</h1></body></html>"

        val detail = FanqieParser.parseDetail(sparseHtml, cases.first { it.siteKey == "fanqie" }.detailUrl)

        assertEquals("高手下山，我有九个无敌师父！", detail.title)
        assertNull("站点没给字数", detail.wordCount)
        assertNull("站点没给状态", detail.status)
        assertNull(detail.author)
        assertNull(detail.coverUrl)
        assertNull(detail.intro)
        assertEquals(NovelStatus.UNKNOWN, detail.statusOrUnknown())
        assertTrue(detail.nullFields().contains(DetailField.WORD_COUNT))
        assertTrue(detail.nullFields().contains(DetailField.STATUS))
        assertEquals(
            "番茄契约允许缺字数/状态，因此不算违约",
            emptySet<DetailField>(),
            detail.contractViolations("fanqie"),
        )
    }

    @Test
    fun `飞卢缺状态节点时仍显式给UNKNOWN且不算违约`() {
        val sparseHtml = "<html><body><h1 id=\"novelName\">测试书</h1></body></html>"

        val detail = FeilooParser.parseDetail(sparseHtml, "https://b.faloo.com/123456.html")

        assertEquals("测试书", detail.title)
        assertEquals("123456", detail.siteBookId)
        assertNull(detail.author)
        assertNull(detail.wordCount)
        assertNull(detail.coverUrl)
        assertNull(detail.intro)
        assertEquals("飞卢恒给 UNKNOWN，绝不为 null", NovelStatus.UNKNOWN, detail.status)
        assertFalse(detail.nullFields().contains(DetailField.STATUS))
        assertEquals(emptySet<DetailField>(), detail.contractViolations("faloo"))
        assertTrue(detail.isContractSatisfied("faloo"))
    }

    @Test
    fun `起点与刺猬猫缺可选节点时也只留必填字段`() {
        val qidian = QidianParser.parseDetail(
            "<html><body><h1 class=\"detail__header-detail__title\">诡秘之主</h1></body></html>",
            "https://m.qidian.com/book/1010868264/",
        )
        assertEquals("诡秘之主", qidian.title)
        assertEquals("1010868264", qidian.siteBookId)
        assertNull(qidian.wordCount)
        assertNull(qidian.status)
        assertEquals(NovelStatus.UNKNOWN, qidian.statusOrUnknown())
        assertEquals(emptySet<DetailField>(), qidian.contractViolations("qidian"))

        val ciweimao = CiweimaoParser.parseDetail(
            "<html><body><h1 class=\"title\">我的格斗仪怎么有点奇怪？</h1></body></html>",
            "https://www.ciweimao.com/book/100509717",
        )
        assertEquals("我的格斗仪怎么有点奇怪？", ciweimao.title)
        assertNull(ciweimao.wordCount)
        assertNull(ciweimao.status)
        assertEquals(NovelStatus.UNKNOWN, ciweimao.statusOrUnknown())
        assertEquals(emptySet<DetailField>(), ciweimao.contractViolations("ciweimao"))
    }

    @Test
    fun `必填字段缺失时四站都抛Parse而不是返回半截详情`() {
        val emptyPage = "<html><body>空页：没有书名也没有书籍 id</body></html>"

        for (case in cases) {
            try {
                case.parse(emptyPage, case.detailUrl)
                fail(case.siteName + " 缺少书名时应抛 FetchError.Parse")
            } catch (expected: FetchError.Parse) {
                assertTrue(case.siteName + " 的 Parse 应带可读原因", expected.message!!.isNotEmpty())
            }
        }
    }

    // ---------- 契约助手本身 ----------

    @Test
    fun `违约字段能被指出而不是静默通过`() {
        // 飞卢契约不允许 STATUS 缺失：手工构造一条 status=null 的飞卢详情必须被判违约。
        val brokenFaloo = BookDetail(
            title = "书",
            author = null,
            wordCount = null,
            status = null,
            coverUrl = null,
            intro = null,
            siteBookId = "1",
            url = "https://b.faloo.com/1.html",
        )
        assertEquals(setOf(DetailField.STATUS), brokenFaloo.contractViolations("faloo"))
        assertFalse(brokenFaloo.isContractSatisfied("faloo"))

        // 必填字段缺失在任何站点都是违约
        val noTitle = brokenFaloo.copy(title = "   ", status = NovelStatus.UNKNOWN)
        assertTrue(noTitle.contractViolations("faloo").contains(DetailField.TITLE))
        assertTrue(noTitle.contractViolations(null).contains(DetailField.TITLE))
        assertTrue(noTitle.nullFields().contains(DetailField.TITLE))
    }

    @Test
    fun `空白字符串也算缺失且statusOrUnknown不猜`() {
        val blankAuthor = BookDetail(
            title = "书",
            author = "  ",
            wordCount = 0,
            status = null,
            coverUrl = "",
            intro = "",
            siteBookId = "9",
            url = "https://www.ciweimao.com/book/9",
        )

        assertEquals(
            setOf(
                DetailField.AUTHOR,
                DetailField.STATUS,
                DetailField.COVER_URL,
                DetailField.INTRO,
            ),
            blankAuthor.nullFields(),
        )
        // 字数为 0 是一个真实值（不是缺失）
        assertFalse(blankAuthor.nullFields().contains(DetailField.WORD_COUNT))
        assertEquals(NovelStatus.UNKNOWN, blankAuthor.statusOrUnknown())
        assertEquals(NovelStatus.FINISHED, blankAuthor.copy(status = NovelStatus.FINISHED).statusOrUnknown())
        assertEquals(NovelStatus.SERIALIZING, blankAuthor.copy(status = NovelStatus.SERIALIZING).statusOrUnknown())
    }
}
