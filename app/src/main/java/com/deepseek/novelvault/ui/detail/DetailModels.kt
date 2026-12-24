package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.core.text.FieldIssue
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelSaveResult
import com.deepseek.novelvault.data.model.NovelStatus

/**
 * 详情页的只读展示模型（ui/detail 纯逻辑，JVM 可测）。
 *
 * 简介优先级（docs/01 FR-EDIT-05、docs/04 §2）：intro_custom 非空优先，否则 intro_official；
 * 两者都空时 EMPTY。这个函数是详情页与编辑表单判定的唯一口径。
 */
data class DetailUiModel(
    val id: Long,
    val title: String,
    val author: String?,
    val sourceName: String,
    val status: NovelStatus,
    val rating: Double?,
    val wordCount: Int?,
    val coverFile: String?,
    val coverUrl: String?,
    val intro: String?,
    val introSource: IntroSource,
    val review: String?,
    val tags: List<String>,
    val createdAt: Long,
    val finishedAt: Long?,
    val lastReadAt: Long?,
    val sourceUrl: String?,
    val sourceBookId: String?,
    val manualEntry: Boolean,
    val reading: Reading = Reading(),
) {
    val hasIntro: Boolean get() = !intro.isNullOrBlank()

    val hasReview: Boolean get() = !review.isNullOrBlank()

    /** 未评分不画星；0.0 是「明确打 0 分」，必须区分（docs/04 §4.3）。 */
    val hasRating: Boolean get() = rating != null

    val canOpenSource: Boolean get() = !sourceUrl.isNullOrBlank()

    /** 站点没给状态：详情页显示提示「官网未提供状态」而不是猜连载/完结。 */
    val isStatusUnknown: Boolean get() = status == NovelStatus.UNKNOWN

    val wordText: String get() = Formatters.formatWordCount(wordCount)

    val ratingText: String get() = Formatters.formatRating(rating)
}

/** intro_custom 优先；官方简介只读保留，供「恢复官方」使用。 */
fun introSourceOf(official: String?, custom: String?): IntroSource = when {
    !custom.isNullOrBlank() -> IntroSource.CUSTOM
    !official.isNullOrBlank() -> IntroSource.OFFICIAL
    else -> IntroSource.EMPTY
}

/** 简介正文：有我的改写用改写，否则官方；都没有返回 null。 */
fun effectiveIntro(official: String?, custom: String?): String? =
    custom?.takeIf { it.isNotBlank() } ?: official?.takeIf { it.isNotBlank() }

fun NovelEntity.toDetailUiModel(sourceName: String?, tags: List<TagEntity>): DetailUiModel {
    val source = introSourceOf(introOfficial, introCustom)
    return DetailUiModel(
        id = id,
        title = title,
        author = author?.takeIf { it.isNotBlank() },
        sourceName = sourceName?.takeIf { it.isNotBlank() } ?: "—",
        status = NovelStatus.fromDb(status),
        rating = rating,
        wordCount = wordCount,
        coverFile = coverFile,
        coverUrl = coverUrl,
        intro = effectiveIntro(introOfficial, introCustom),
        introSource = source,
        review = review?.takeIf { it.isNotBlank() },
        tags = tags.map { it.name },
        createdAt = createdAt,
        finishedAt = finishedAt,
        reading = reading,
        lastReadAt = lastReadAt,
        sourceUrl = sourceUrl?.takeIf { it.isNotBlank() },
        sourceBookId = sourceBookId?.takeIf { it.isNotBlank() },
        manualEntry = manualEntry,
    )
}

/**
 * 删除二次确认的状态（docs/03 §7；FR-EDIT-10）。
 * 只允许确认当前请求的那本书，避免「弹窗期间换书」误删。
 */
data class DeleteConfirmState(val novelId: Long, val title: String) {
    val dialogTitle: String get() = "删除《" + title + "》？"

    val canConfirm: Boolean get() = title.isNotBlank()

    fun matches(id: Long): Boolean = id == novelId

    companion object {
        fun forNovel(model: DetailUiModel): DeleteConfirmState =
            DeleteConfirmState(novelId = model.id, title = model.title)
    }
}

/** 编辑/新建保存的 UI 结果（仓库层 NovelSaveResult 的展示侧映射）。 */
sealed interface EditSaveOutcome {
    data class Saved(val id: Long, val created: Boolean) : EditSaveOutcome

    data class Duplicate(val existingId: Long?) : EditSaveOutcome

    data class Invalid(val issues: List<FieldIssue>) : EditSaveOutcome

    data class Failed(val message: String?) : EditSaveOutcome
}

fun NovelSaveResult.toEditSaveOutcome(created: Boolean): EditSaveOutcome = when (this) {
    is NovelSaveResult.Saved -> EditSaveOutcome.Saved(id, created)
    is NovelSaveResult.Duplicate -> EditSaveOutcome.Duplicate(existingId)
    is NovelSaveResult.Invalid -> EditSaveOutcome.Invalid(issues)
}
