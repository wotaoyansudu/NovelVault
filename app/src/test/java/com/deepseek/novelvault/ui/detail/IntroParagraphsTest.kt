package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.fetch.model.BookDetail
import com.deepseek.novelvault.ui.add.DraftPrefill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** t28：简介段落切分、折叠阈值、prefill 保留换行。 */
class IntroParagraphsTest {

    @Test
    fun `段落切分过滤空行并保留顺序`() {
        val text = "第一段\n\n第二段  \n第三段\n\n\n第四段"
        assertEquals(listOf("第一段", "第二段", "第三段", "第四段"), introParagraphs(text))
    }

    @Test
    fun `Windows 换行与空白段也能处理`() {
        val text = "甲\r\n\r\n  \r\n乙\r丙"
        assertEquals(listOf("甲", "乙", "丙"), introParagraphs(text))
    }

    @Test
    fun `单段与空串`() {
        assertEquals(listOf("只有一段"), introParagraphs("只有一段"))
        assertTrue(introParagraphs("  \n \n ").isEmpty())
        // 单段路径与多段同一口径：首尾空白/换行被 trim，不会多占折叠行预算（t6 N6）。
        assertEquals(listOf("只有一段"), introParagraphs("  只有一段\n"))
        assertEquals("只有一段", introParagraphs("\n 只有一段 \n").first())
    }

    @Test
    fun `预览正文使用统一行高不额外插入段距`() {
        assertEquals(0f, INTRO_PARAGRAPH_SPACING_DP, 0.001f)
    }

    @Test
    fun `八段一行不折叠九段才折叠`() {
        val eight = foldIntroParagraphs(List(8) { "第${it + 1}段" }, List(8) { 1 })
        assertFalse(eight.truncated)
        assertEquals(8, eight.visible.size)

        val nine = foldIntroParagraphs(List(9) { "第${it + 1}段" }, List(9) { 1 })
        assertTrue(nine.truncated)
        assertEquals(8, nine.visible.size)
        assertEquals((1..8).map { "第${it}段" }, nine.visible.map { it.text })
    }

    @Test
    fun `折叠按总视觉行数而不是段落数`() {
        // 两段各 5 行，共 10 行 > 8：第一段完整、第二段只给剩余 3 行（省略号在第二段末尾）。
        val result = foldIntroParagraphs(listOf("一", "二"), listOf(5, 5))
        assertTrue(result.truncated)
        assertEquals(listOf("一", "二"), result.visible.map { it.text })
        assertEquals(listOf(8, 3), result.visible.map { it.maxLines })
    }

    @Test
    fun `单段超过阈值也折叠`() {
        val result = foldIntroParagraphs(listOf("一"), listOf(9))
        assertTrue(result.truncated)
        assertEquals(1, result.visible.size)
        assertEquals(8, result.visible[0].maxLines)
    }

    @Test
    fun `展开后可见全部段落且仍保留收起入口`() {
        val result = foldIntroParagraphs(listOf("一", "二", "三"), listOf(5, 5, 5), expanded = true)
        assertEquals(3, result.visible.size)
        assertTrue(result.visible.all { it.maxLines == Int.MAX_VALUE })
        // 展开态下 truncated 仍为 true：否则「收起」按钮会消失，用户回不到折叠态。
        assertTrue(result.truncated)
    }

    @Test
    fun `行数量测缺失时按一行兜底不吞段落`() {
        val result = foldIntroParagraphs(listOf("一", "二", "三"), listOf(3))
        assertFalse(result.truncated)
        assertEquals(listOf("一", "二", "三"), result.visible.map { it.text })
    }

    @Test
    fun `抓取 prefill 保留简介换行`() {
        val original = "第一段。\n第二段。\n第三段。"
        val draft = DraftPrefill.fromDetail(
            detail = BookDetail(
                title = "段落测试",
                author = "作者",
                wordCount = null,
                status = null,
                coverUrl = null,
                intro = original,
                siteBookId = "book-1",
                url = "https://example.com/book/1",
            ),
            sourceId = 1L,
        )
        assertEquals(original, draft.introOfficial)

        val form = NovelFormState.fromDraft(draft)
        assertEquals(original, form.introText)
        assertEquals(IntroSource.OFFICIAL, form.introSource)
        assertTrue(form.introText.contains("\n"))
        // 新建表单保存时写回的是 intro_official，换行必须在落库前仍在。
        assertEquals(original, form.toDraft().introOfficial)
    }

    @Test
    fun `恢复官方与编辑保存不抹平换行`() {
        val original = "甲段。\n乙段。"
        val form = NovelFormState(
            introOfficial = original,
            introText = "用户改写",
            introSource = IntroSource.CUSTOM,
        ).restoreOfficialIntro()
        assertEquals(original, form.introText)
        assertEquals(IntroSource.OFFICIAL, form.introSource)

        val edited = NovelFormState.fromDraft(
            NovelDraft(title = "书", sourceId = 1L, introOfficial = original, status = NovelStatus.UNKNOWN),
        ).onIntroChange("用户第一段。\n用户第二段。")
        assertEquals("用户第一段。\n用户第二段。", edited.introText)
        assertEquals("用户第一段。\n用户第二段。", edited.toDraft().introCustom)
    }

    @Test
    fun `全空白简介视为无简介`() {
        val form = NovelFormState.fromDraft(
            NovelDraft(title = "空简介", sourceId = 1L, introOfficial = " \n\n ", status = NovelStatus.UNKNOWN),
        )
        assertEquals(IntroSource.EMPTY, form.introSource)
        assertEquals("", form.introText)
        assertTrue(introParagraphs(" \n\n ").isEmpty())
    }
}
