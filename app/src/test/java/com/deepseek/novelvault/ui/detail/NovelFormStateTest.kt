package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelSaveResult
import com.deepseek.novelvault.data.model.NovelStatus
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 表单纯逻辑单测（JVM，不依赖 Compose/Room）。 */
class NovelFormStateTest {

    private val source = SourceEntity(id = 2L, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true)
    private val now = 1_764_000_000_000L

    private fun draft(
        title: String = "诡秘之主",
        author: String? = "爱潜水的乌贼",
        sourceId: Long = 2L,
        status: NovelStatus = NovelStatus.COMPLETED,
        wordCount: Int? = 4_467_700,
        rating: Double? = 8.5,
        review: String? = "群像立得住",
        official: String? = "蒸汽与机械的时代",
        custom: String? = null,
        tags: List<String> = listOf("克苏鲁", "西幻"),
        finishedAt: Long? = null,
        manualEntry: Boolean = false,
    ) = NovelDraft(
        title = title,
        sourceId = sourceId,
        author = author,
        status = status,
        wordCount = wordCount,
        introOfficial = official,
        introCustom = custom,
        rating = rating,
        review = review,
        sourceBookId = "1010868264",
        sourceUrl = "https://m.qidian.com/book/1010868264/",
        manualEntry = manualEntry,
        tags = tags,
        finishedAt = finishedAt,
    )

    @Test
    fun 标签选项去重且名称内的空格保留() {
        val options = tagOptions(listOf("Day Dream", "玄幻"), listOf("玄幻", "悬疑"))
        assertEquals(1, options.count { it == "玄幻" })
        assertTrue("Day Dream" in options)
        val form = NovelFormState.fromDraft(draft()).copy(tags = emptyList())
        val selected = form.addTag(" Day Dream ").first
        assertEquals(listOf("Day Dream"), selected.tags)
        assertTrue(selected.removeTag("Day Dream").tags.isEmpty())
    }

    @Test
    fun 已选满仍可以取消再选择() {
        val form = NovelFormState.fromDraft(draft()).copy(tags = List(20) { "标签$it" })
        assertEquals(TagAddResult.LimitReached, form.addTag("科幻").second)
        assertTrue("科幻" in form.removeTag("标签0").addTag("科幻").first.tags)
    }

    @Test
    fun 从草稿初始化时保留全部字段与简介来源() {
        val state = NovelFormState.fromDraft(draft(), novelId = 7L, coverFile = "cover.jpg")
        assertEquals(7L, state.novelId)
        assertEquals("诡秘之主", state.title)
        assertEquals("爱潜水的乌贼", state.author)
        assertEquals(2L, state.sourceId)
        assertEquals(NovelStatus.COMPLETED, state.status)
        assertEquals("4467700", state.wordCountText)
        assertEquals(8.5, state.rating!!, 0.0)
        assertEquals("群像立得住", state.review)
        assertEquals(IntroSource.OFFICIAL, state.introSource)
        assertEquals("蒸汽与机械的时代", state.introText)
        assertEquals(listOf("克苏鲁", "西幻"), state.tags)
        assertEquals("cover.jpg", state.coverFile)
        assertFalse(state.isCreateMode)
    }

    @Test
    fun 新建模式_novelId为空且保留预填状态与手动标记() {
        val state = NovelFormState.fromDraft(draft(status = NovelStatus.UNKNOWN, manualEntry = true))
        assertTrue(state.isCreateMode)
        assertEquals(NovelStatus.UNKNOWN, state.status)
        assertTrue(state.manualEntry)
        assertEquals(IntroSource.OFFICIAL, state.introSource)
    }

    @Test
    fun 自定义简介优先且toDraft只写introCustom() {
        val state = NovelFormState.fromDraft(draft(custom = "我给它的简介"))
        assertEquals(IntroSource.CUSTOM, state.introSource)
        assertEquals("我给它的简介", state.introText)
        val saved = state.toDraft()
        assertEquals("蒸汽与机械的时代", saved.introOfficial)
        assertEquals("我给它的简介", saved.introCustom)
    }

    @Test
    fun 编辑简介后恢复官方会清空introCustom() {
        val state = NovelFormState.fromDraft(draft())
            .onIntroChange("我改写的简介")
        assertEquals(IntroSource.CUSTOM, state.introSource)
        assertEquals("我改写的简介", state.toDraft().introCustom)

        val restored = state.restoreOfficialIntro()
        assertEquals(IntroSource.OFFICIAL, restored.introSource)
        assertNull(restored.toDraft().introCustom)
        assertEquals("蒸汽与机械的时代", restored.toDraft().introOfficial)
        assertEquals("蒸汽与机械的时代", restored.introText)
    }

    @Test
    fun 没有官方简介时恢复官方回到空态() {
        val state = NovelFormState.fromDraft(draft(official = null))
            .onIntroChange("手写简介")
        val restored = state.restoreOfficialIntro()
        assertEquals(IntroSource.EMPTY, restored.introSource)
        assertEquals("", restored.introText)
        assertNull(restored.toDraft().introCustom)
    }

    @Test
    fun 把简介改回官方原文自动恢复官方来源() {
        val state = NovelFormState.fromDraft(draft()).onIntroChange("蒸汽与机械的时代")
        assertEquals(IntroSource.OFFICIAL, state.introSource)
        assertNull(state.toDraft().introCustom)
    }

    @Test
    fun 评分吸附到半点并区分null与0() {
        assertEquals(8.5, NovelFormState().setRating(8.3).rating!!, 0.0)
        assertEquals(10.0, NovelFormState().setRating(10.2).rating!!, 0.0)
        assertEquals(0.0, NovelFormState().setRating(-0.2).rating!!, 0.0)
        assertNull(NovelFormState().setRating(null).rating)
        assertEquals(1.0, NovelFormState().setRating(0.5).adjustRating(0.5).rating!!, 0.0)
        assertNull(NovelFormState().adjustRating(-0.5).rating)
    }

    @Test
    fun 字数输入只保留数字且允许空() {
        assertEquals("4467700", NovelFormState().onWordCountChange("4,467,700").wordCountText)
        assertEquals("123", NovelFormState().onWordCountChange("1a2b3").wordCountText)
        assertEquals("", NovelFormState().onWordCountChange("").wordCountText)
        assertNull(NovelFormState.parseWordCount(""))
        assertEquals(0, NovelFormState.parseWordCount("0"))
    }

    @Test
    fun 标签去重忽略空白与大小写并限制20个() {
        val state = NovelFormState()
        val (afterFirst, firstResult) = state.addTag("  #仙侠  ")
        assertTrue(firstResult is TagAddResult.Added)
        assertEquals("仙侠", (firstResult as TagAddResult.Added).tag)

        val (afterDuplicate, duplicate) = afterFirst.addTag("仙 侠")
        assertEquals(TagAddResult.Duplicate, duplicate)
        assertEquals(1, afterDuplicate.tags.size)

        val full = (1..20).fold(NovelFormState()) { acc, i -> acc.addTag("标签" + i).first }
        assertEquals(20, full.tags.size)
        assertEquals(TagAddResult.LimitReached, full.addTag("第21个").second)

        val (_, invalid) = state.addTag("   ")
        assertTrue(invalid is TagAddResult.Invalid)
    }

    @Test
    fun 标签补全排除已选并按前缀优先() {
        val suggestions = tagSuggestions(
            input = "仙",
            allTags = listOf("仙侠", "仙草", "武侠", "仙侠"),
            selected = listOf("仙草"),
        )
        assertEquals(listOf("仙侠"), suggestions)
        assertTrue(tagSuggestions("", listOf("B", "A"), emptyList()).take(2) == listOf("A", "B"))
    }

    @Test
    fun 校验_书名空与来源不存在阻断保存() {
        val state = NovelFormState.fromDraft(draft(title = "   ", sourceId = 99L))
        val result = state.validate(listOf(source), now)
        assertFalse(result.canSave)
        assertEquals("书名不能为空", result.titleError)
        assertEquals("来源不存在", result.sourceError)
    }

    @Test
    fun 校验_未来读完日期只提示不阻断() {
        val tomorrow = LocalDate.now(ZoneId.systemDefault()).plusDays(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val result = NovelFormState.fromDraft(draft(finishedAt = tomorrow)).validate(listOf(source), now)
        assertTrue(result.canSave)
        assertTrue(result.finishedAtWarning!!.contains("未来"))
    }

    @Test
    fun 脏检查_标题改动与评分0算脏_标签顺序不算() {
        val baseline = draft()
        val initial = NovelFormState.fromDraft(baseline)
        assertFalse(initial.isDirty(baseline))
        assertTrue(initial.onTitleChange("诡秘之主 2").isDirty(baseline))
        assertTrue(initial.copy(rating = 0.0).isDirty(baseline))
        assertFalse(initial.copy(tags = listOf("西幻", "克苏鲁")).isDirty(baseline))
        assertFalse(initial.setRating(8.5).isDirty(baseline))
    }

    @Test
    fun 读完日期按本地当天零点存取() {
        val zone = ZoneId.of("Asia/Shanghai")
        val pickerUtc = LocalDate.of(2026, 3, 14)
            .atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val local = pickerUtcMillisToLocalDayStart(pickerUtc, zone)
        assertEquals(
            LocalDate.of(2026, 3, 14),
            java.time.Instant.ofEpochMilli(local).atZone(zone).toLocalDate(),
        )
        assertEquals(pickerUtc, localDayStartToPickerUtcMillis(local, zone))
    }

    @Test
    fun 从实体初始化_保留UNKNOWN状态与标签() {
        val entity = NovelEntity(
            id = 9L,
            title = "飞卢怪谈",
            titleNorm = "飞卢怪谈",
            author = "佚名",
            authorNorm = "佚名",
            sourceId = 4L,
            status = NovelStatus.UNKNOWN.dbValue,
            createdAt = 1L,
            updatedAt = 1L,
        )
        val state = NovelFormState.fromEntity(
            entity,
            listOf(TagEntity(id = 1L, name = "怪谈", createdAt = 1L)),
        )
        assertEquals(9L, state.novelId)
        assertEquals(NovelStatus.UNKNOWN, state.status)
        assertEquals(listOf("怪谈"), state.tags)
        assertEquals(IntroSource.EMPTY, state.introSource)
    }

    @Test
    fun 仓库保存结果映射到UI结果() {
        assertEquals(EditSaveOutcome.Saved(5L, true), NovelSaveResult.Saved(5L).toEditSaveOutcome(true))
        assertEquals(EditSaveOutcome.Duplicate(3L), NovelSaveResult.Duplicate(3L).toEditSaveOutcome(false))
        assertEquals(EditSaveOutcome.Duplicate(null), NovelSaveResult.Duplicate(null).toEditSaveOutcome(false))
        val invalid = NovelSaveResult.Invalid(emptyList()).toEditSaveOutcome(false)
        assertTrue(invalid is EditSaveOutcome.Invalid)
    }
}
