package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.fetch.model.BookCandidate
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.fetch.model.NovelStatus as FetchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 抓取结果 → NovelDraft：判空与状态口径必须与 DetailContracts / docs/04 §5.1 一致。
 *
 * 关键回归点：抓取层的 FINISHED 对应落库层的 COMPLETED（两套枚举名字不同）；
 * 抓取层 UNKNOWN / null 一律落 UNKNOWN(2)，**绝不能被映射成「连载」**。
 */
class DraftPrefillTest {

    private val sourceId = 7L

    private fun detail(
        title: String = "诡秘之主",
        author: String? = "爱潜水的乌贼",
        wordCount: Int? = 4_467_700,
        status: FetchStatus? = FetchStatus.FINISHED,
        coverUrl: String? = "https://bookcover.yuewen.com/1.jpg",
        intro: String? = "蒸汽与机械的时代",
        siteBookId: String = "1010868264",
        url: String = "https://m.qidian.com/book/1010868264/",
    ) = BookDetail(
        title = title,
        author = author,
        wordCount = wordCount,
        status = status,
        coverUrl = coverUrl,
        intro = intro,
        siteBookId = siteBookId,
        url = url,
    )

    @Test
    fun `详情全字段原样预填且不是手动录入`() {
        val draft = DraftPrefill.fromDetail(detail(), sourceId)

        assertEquals("诡秘之主", draft.title)
        assertEquals(sourceId, draft.sourceId)
        assertEquals("爱潜水的乌贼", draft.author)
        assertEquals("抓取层 FINISHED 必须落到落库层 COMPLETED", NovelStatus.COMPLETED, draft.status)
        assertEquals(4_467_700, draft.wordCount)
        assertEquals("https://bookcover.yuewen.com/1.jpg", draft.coverUrl)
        assertEquals("蒸汽与机械的时代", draft.introOfficial)
        assertNull("抓取不写我的改写", draft.introCustom)
        assertEquals("1010868264", draft.sourceBookId)
        assertEquals("https://m.qidian.com/book/1010868264/", draft.sourceUrl)
        assertFalse("来自抓取，不是手动录入", draft.manualEntry)
        assertNull(draft.rating)
        assertNull(draft.review)
        assertEquals(emptyList<String>(), draft.tags)
    }

    @Test
    fun `状态三态显式映射且未知不回落成连载`() {
        assertEquals(
            NovelStatus.SERIALIZING,
            DraftPrefill.fromDetail(detail(status = FetchStatus.SERIALIZING), sourceId).status,
        )
        assertEquals(
            NovelStatus.COMPLETED,
            DraftPrefill.fromDetail(detail(status = FetchStatus.FINISHED), sourceId).status,
        )
        assertEquals(
            "飞卢这类站点显式给 UNKNOWN，落库必须是 UNKNOWN(2)",
            NovelStatus.UNKNOWN,
            DraftPrefill.fromDetail(detail(status = FetchStatus.UNKNOWN), sourceId).status,
        )
        assertEquals(
            "站点没给状态（null）也必须归一成 UNKNOWN，不能变连载",
            NovelStatus.UNKNOWN,
            DraftPrefill.fromDetail(detail(status = null), sourceId).status,
        )
        assertEquals(2, DraftPrefill.fromDetail(detail(status = null), sourceId).status.dbValue)
    }

    @Test
    fun `站点没给的可选字段留空而不是填假值`() {
        val draft = DraftPrefill.fromDetail(
            detail(author = null, wordCount = null, coverUrl = null, intro = null, status = null),
            sourceId,
        )

        assertNull(draft.author)
        assertNull(draft.wordCount)
        assertNull(draft.coverUrl)
        assertNull(draft.introOfficial)
        assertEquals(NovelStatus.UNKNOWN, draft.status)
        assertEquals("诡秘之主", draft.title)
        assertEquals("1010868264", draft.sourceBookId)
    }

    @Test
    fun `空白字符串视为缺失`() {
        val draft = DraftPrefill.fromDetail(
            detail(author = "   ", coverUrl = "", intro = "  \n "),
            sourceId,
        )

        assertNull(draft.author)
        assertNull(draft.coverUrl)
        assertNull(draft.introOfficial)
    }

    @Test
    fun `字数0是真实值不被吞掉`() {
        assertEquals(0, DraftPrefill.fromDetail(detail(wordCount = 0), sourceId).wordCount)
    }

    @Test
    fun `详情失败时用候选字段降级预填`() {
        val candidate = BookCandidate(
            siteKey = "qidian",
            siteBookId = "1010868264",
            url = "https://m.qidian.com/book/1010868264/",
            title = "诡秘之主",
            author = null,
            wordCount = 560_200,
            status = null,
            coverUrl = null,
        )

        val draft = DraftPrefill.fromCandidate(candidate, sourceId)

        assertEquals("诡秘之主", draft.title)
        assertEquals(560_200, draft.wordCount)
        assertEquals("候选没状态也要落 UNKNOWN", NovelStatus.UNKNOWN, draft.status)
        assertNull(draft.author)
        assertNull(draft.coverUrl)
        assertEquals("1010868264", draft.sourceBookId)
        assertEquals("https://m.qidian.com/book/1010868264/", draft.sourceUrl)
        assertFalse(draft.manualEntry)
    }

    @Test
    fun `候选的连载与完结也按同一映射落库`() {
        val serializing = BookCandidate(
            siteKey = "qidian",
            siteBookId = "1",
            url = "https://m.qidian.com/book/1/",
            title = "书",
            author = null,
            wordCount = null,
            status = FetchStatus.SERIALIZING,
            coverUrl = null,
        )

        assertEquals(NovelStatus.SERIALIZING, DraftPrefill.fromCandidate(serializing, sourceId).status)
        assertEquals(
            NovelStatus.COMPLETED,
            DraftPrefill.fromCandidate(serializing.copy(status = FetchStatus.FINISHED), sourceId).status,
        )
        assertEquals(
            NovelStatus.UNKNOWN,
            DraftPrefill.fromCandidate(serializing.copy(status = FetchStatus.UNKNOWN), sourceId).status,
        )
    }

    @Test
    fun `手动填写预填关键词且标记手动录入`() {
        val draft = DraftPrefill.manual(sourceId, "  三体  ")

        assertEquals("三体", draft.title)
        assertEquals(sourceId, draft.sourceId)
        assertEquals("手填没有依据，不猜连载/完结", NovelStatus.UNKNOWN, draft.status)
        assertTrue(draft.manualEntry)
        assertNull(draft.author)
        assertNull(draft.wordCount)
        assertNull(draft.coverUrl)
        assertNull(draft.introOfficial)
        assertNull(draft.sourceBookId)
        assertNull(draft.sourceUrl)
    }

    @Test
    fun `手动填写没有关键词时留空书名交给编辑页校验`() {
        assertEquals("", DraftPrefill.manual(sourceId, null).title)
        assertEquals("", DraftPrefill.manual(sourceId, "   ").title)
        assertTrue(DraftPrefill.manual(sourceId, null).manualEntry)
    }
}
