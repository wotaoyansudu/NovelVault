package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 详情展示模型单测：简介优先级、0 与未评分、UNKNOWN、删除确认。 */
class DetailModelsTest {

    private fun entity(
        id: Long = 1L,
        title: String = "诡秘之主",
        status: Int = NovelStatus.COMPLETED.dbValue,
        rating: Double? = 8.5,
        official: String? = "蒸汽与机械的时代",
        custom: String? = null,
        review: String? = null,
        sourceUrl: String? = "https://m.qidian.com/book/1/",
        coverFile: String? = null,
        wordCount: Int? = 4_400_000,
    ) = NovelEntity(
        id = id,
        title = title,
        titleNorm = title,
        author = "爱潜水的乌贼",
        authorNorm = "爱潜水的乌贼",
        sourceId = 2L,
        status = status,
        wordCount = wordCount,
        coverFile = coverFile,
        coverUrl = null,
        introOfficial = official,
        introCustom = custom,
        rating = rating,
        review = review,
        sourceUrl = sourceUrl,
        createdAt = 10L,
        updatedAt = 11L,
        lastReadAt = null,
        finishedAt = null,
    )

    @Test
    fun 简介优先级_改写优先于官方() {
        assertEquals(IntroSource.OFFICIAL, introSourceOf("官方", null))
        assertEquals(IntroSource.CUSTOM, introSourceOf("官方", "改写"))
        assertEquals(IntroSource.CUSTOM, introSourceOf(null, "改写"))
        assertEquals(IntroSource.EMPTY, introSourceOf(null, "  "))
        assertEquals("改写", effectiveIntro("官方", "改写"))
        assertEquals("官方", effectiveIntro("官方", null))
        assertNull(effectiveIntro(null, " "))
    }

    @Test
    fun 详情模型_展示改写简介与标签() {
        val model = entity(custom = "我的简介").toDetailUiModel(
            sourceName = "起点中文网",
            tags = listOf(TagEntity(id = 1, name = "克苏鲁", createdAt = 1)),
        )
        assertEquals("我的简介", model.intro)
        assertEquals(IntroSource.CUSTOM, model.introSource)
        assertEquals(listOf("克苏鲁"), model.tags)
        assertEquals("440.0 万字", model.wordText)
        assertEquals("8.5 / 10", model.ratingText)
        assertTrue(model.canOpenSource)
        assertFalse(model.hasReview)
    }

    @Test
    fun 未评分与0分可区分() {
        val unrated = entity(rating = null).toDetailUiModel("起点", emptyList())
        val zero = entity(rating = 0.0).toDetailUiModel("起点", emptyList())
        assertFalse(unrated.hasRating)
        assertTrue(zero.hasRating)
        assertEquals("未评分", unrated.ratingText)
        assertEquals("0.0 / 10", zero.ratingText)
    }

    @Test
    fun UNKNOWN状态不被当成完结或连载() {
        val model = entity(status = NovelStatus.UNKNOWN.dbValue).toDetailUiModel("飞卢", emptyList())
        assertEquals(NovelStatus.UNKNOWN, model.status)
        assertTrue(model.isStatusUnknown)
        assertFalse(model.isStatusUnknown && model.status == NovelStatus.COMPLETED)
    }

    @Test
    fun 无原站链接时不显示打开原站() {
        assertFalse(entity(sourceUrl = "  ").toDetailUiModel("起点", emptyList()).canOpenSource)
        assertFalse(entity(sourceUrl = null).toDetailUiModel("起点", emptyList()).canOpenSource)
    }

    @Test
    fun 删除确认含书名且只匹配当前书() {
        val model = entity(id = 9L, title = "雪中悍刀行").toDetailUiModel("刺猬猫", emptyList())
        val confirm = DeleteConfirmState.forNovel(model)
        assertEquals(9L, confirm.novelId)
        assertTrue(confirm.dialogTitle.contains("雪中悍刀行"))
        assertTrue(confirm.canConfirm)
        assertTrue(confirm.matches(9L))
        assertFalse(confirm.matches(10L))
    }
}
