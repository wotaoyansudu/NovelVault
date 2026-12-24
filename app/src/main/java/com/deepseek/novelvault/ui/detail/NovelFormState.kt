package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.core.text.FieldIssue
import com.deepseek.novelvault.core.text.IssueSeverity
import com.deepseek.novelvault.core.text.NovelValidator
import com.deepseek.novelvault.core.text.hasBlocking
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.model.NovelDraft
import com.deepseek.novelvault.data.model.NovelStatus
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** 简介来源三态（docs/04 §5.1 IntroSource、docs/03 §7）。 */
enum class IntroSource {
    /** 没有简介。 */
    EMPTY,

    /** 抓取到的官方简介（intro_official）。 */
    OFFICIAL,

    /** 用户改写（intro_custom 非空时优先展示）。 */
    CUSTOM,
}

/** 新增标签的结果；UI 据此显示 chip 或红字，不抛异常。 */
sealed interface TagAddResult {
    data class Added(val tag: String) : TagAddResult

    data object Duplicate : TagAddResult

    data object LimitReached : TagAddResult

    data class Invalid(val message: String) : TagAddResult
}

/** 表单校验结果（字段级提示 + 汇总 issues）。 */
data class NovelFormValidation(
    val issues: List<FieldIssue> = emptyList(),
    val titleError: String? = null,
    val wordCountError: String? = null,
    val sourceError: String? = null,
    val tagError: String? = null,
    val finishedAtWarning: String? = null,
) {
    val canSave: Boolean get() = !issues.hasBlocking
}

/**
 * 编辑/新建表单的纯逻辑状态（不依赖 Compose/Android，JVM 可测）。
 *
 * 关键契约（docs/02 §6、docs/04 §6）：
 * - 新建与编辑共用这一份字段与校验；M4 用 [NovelFormState.fromDraft] 预填；
 * - 简介：编辑框只改 intro_custom，官方简介 intro_official 原样保留；
 * - 标签：去 # 前缀、去空白、忽略大小写判重，最多 20 个；
 * - 字数/评分的文本态在这里收敛，保存前通过 NovelValidator 统一清洗。
 */
data class NovelFormState(
    val novelId: Long? = null,
    val title: String = "",
    val author: String = "",
    val sourceId: Long = 0L,
    val status: NovelStatus = NovelStatus.SERIALIZING,
    val wordCountText: String = "",
    val rating: Double? = null,
    val finishedAt: Long? = null,
    val tags: List<String> = emptyList(),
    val introOfficial: String? = null,
    val introText: String = "",
    val introSource: IntroSource = IntroSource.EMPTY,
    val review: String = "",
    val coverUrl: String? = null,
    val coverFile: String? = null,
    val sourceBookId: String? = null,
    val sourceUrl: String? = null,
    val manualEntry: Boolean = true,
    val titleTouched: Boolean = false,
    val submitAttempted: Boolean = false,
) {

    val isCreateMode: Boolean get() = novelId == null

    val hasOfficialIntro: Boolean get() = !introOfficial.isNullOrBlank()

    val wordCount: Int? get() = parseWordCount(wordCountText)

    /** 评分 0 与未评分（null）是两件事（docs/04 §4.3）。 */
    val hasRating: Boolean get() = rating != null

    fun onTitleChange(value: String): NovelFormState = copy(title = value)

    fun onTitleBlur(): NovelFormState = copy(titleTouched = true)

    fun onAuthorChange(value: String): NovelFormState = copy(author = value)

    fun onSourceChange(id: Long): NovelFormState = copy(sourceId = id)

    fun onStatusChange(value: NovelStatus): NovelFormState = copy(status = value)

    /** 字数：只允许数字，最多 9 位（上限 100,000,000 由校验负责）。 */
    fun onWordCountChange(raw: String): NovelFormState {
        val digits = raw.filter { it.isDigit() }.take(9)
        return copy(wordCountText = digits)
    }

    /** 评分滑杆/步进：吸附到 0.5 的倍数，越界钳制；null 表示未评分。 */
    fun setRating(value: Double?): NovelFormState {
        if (value == null) return copy(rating = null)
        return copy(rating = NovelValidator.rating(value).value)
    }

    fun adjustRating(delta: Double): NovelFormState {
        val current = rating ?: if (delta <= 0.0) return copy(rating = null) else 0.0
        return setRating(current + delta)
    }

    fun clearRating(): NovelFormState = copy(rating = null)

    /** 简介编辑：非空即视为「我的改写」；改回官方原文时自动恢复 OFFICIAL。 */
    fun onIntroChange(value: String): NovelFormState {
        val source = when {
            value.isBlank() -> IntroSource.EMPTY
            hasOfficialIntro && value == introOfficial -> IntroSource.OFFICIAL
            else -> IntroSource.CUSTOM
        }
        return copy(introText = value, introSource = source)
    }

    /** 「恢复官方简介」：清掉我的改写；没有官方简介时回到空。 */
    fun restoreOfficialIntro(): NovelFormState {
        val official = introOfficial
        return if (official.isNullOrBlank()) {
            copy(introText = "", introSource = IntroSource.EMPTY)
        } else {
            copy(introText = official, introSource = IntroSource.OFFICIAL)
        }
    }

    fun onReviewChange(value: String): NovelFormState = copy(review = value)

    fun addTag(raw: String): Pair<NovelFormState, TagAddResult> {
        val sanitized = NovelValidator.tagName(raw)
        if (sanitized.issues.hasBlocking) {
            return this to TagAddResult.Invalid(sanitized.issues.first().message)
        }
        val compare = NovelValidator.tagNameForCompare(sanitized.value)
        if (tags.any { NovelValidator.tagNameForCompare(it) == compare }) {
            return this to TagAddResult.Duplicate
        }
        if (tags.size >= MAX_TAGS) return this to TagAddResult.LimitReached
        return copy(tags = tags + sanitized.value) to TagAddResult.Added(sanitized.value)
    }

    fun removeTag(name: String): NovelFormState {
        val compare = NovelValidator.tagNameForCompare(name)
        return copy(tags = tags.filterNot { NovelValidator.tagNameForCompare(it) == compare })
    }

    /** 读完日期：DatePicker 给的是 UTC 当天 00:00，转成设备本地时区的当天 00:00（docs/04 §2）。 */
    fun setFinishedAtFromPicker(pickerUtcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): NovelFormState =
        copy(finishedAt = pickerUtcMillisToLocalDayStart(pickerUtcMillis, zone))

    fun clearFinishedAt(): NovelFormState = copy(finishedAt = null)

    fun touchSubmit(): NovelFormState = copy(submitAttempted = true, titleTouched = true)

    /** 变成仓库层认识的 NovelDraft；清洗/归一化仍由 NovelRepository 兜底。 */
    fun toDraft(): NovelDraft = NovelDraft(
        title = title.trim(),
        sourceId = sourceId,
        author = author.trim().ifEmpty { null },
        status = status,
        wordCount = wordCount,
        coverUrl = coverUrl?.trim()?.ifEmpty { null },
        introOfficial = introOfficial,
        introCustom = if (introSource == IntroSource.CUSTOM) introText.trim().ifEmpty { null } else null,
        rating = rating,
        review = review.trim().ifEmpty { null },
        sourceBookId = sourceBookId?.trim()?.ifEmpty { null },
        sourceUrl = sourceUrl?.trim()?.ifEmpty { null },
        manualEntry = manualEntry,
        tags = tags.map { it.trim() }.filter { it.isNotEmpty() },
        finishedAt = finishedAt,
    )

    /** 与初始值比较：字段原样（标签按判重口径排序，避免增删后顺序造成假脏）。 */
    fun isDirty(baseline: NovelDraft): Boolean =
        toDraft().canonical() != baseline.canonical()

    fun validate(
        sources: List<SourceEntity>,
        nowMillis: Long,
    ): NovelFormValidation {
        val issues = mutableListOf<FieldIssue>()

        val titleResult = NovelValidator.title(title)
        issues += titleResult.issues
        val authorResult = NovelValidator.author(author)
        issues += authorResult.issues
        val wordCountResult = NovelValidator.wordCount(wordCount)
        issues += wordCountResult.issues
        val ratingResult = NovelValidator.rating(rating)
        issues += ratingResult.issues
        issues += NovelValidator.review(review).issues
        issues += NovelValidator.intro(introOfficial).issues
        issues += NovelValidator.intro(if (introSource == IntroSource.CUSTOM) introText else null).issues
        issues += NovelValidator.coverUrl(coverUrl).issues
        val finished = NovelValidator.finishedAt(finishedAt, nowMillis)
        issues += finished.issues
        tags.forEach { raw -> issues += NovelValidator.tagName(raw).issues }

        if (sourceId <= 0L || sources.none { it.id == sourceId }) {
            issues += FieldIssue("V-08", "sourceId", "来源不存在", IssueSeverity.BLOCKING)
        }
        if (tags.size > MAX_TAGS) {
            issues += FieldIssue("V-09", "tags", "标签最多 20 个", IssueSeverity.BLOCKING)
        }

        return NovelFormValidation(
            issues = issues,
            titleError = issues.firstOrNull { it.field == "title" && it.severity == IssueSeverity.BLOCKING }?.message,
            wordCountError = issues.firstOrNull { it.field == "wordCount" && it.severity == IssueSeverity.BLOCKING }?.message,
            sourceError = issues.firstOrNull { it.field == "sourceId" }?.message,
            tagError = issues.firstOrNull { it.field == "tags" || it.field == "tag.name" }?.message,
            finishedAtWarning = finished.issues.firstOrNull()?.message,
        )
    }

    companion object {
        const val MAX_TAGS: Int = 20

        fun fromDraft(
            draft: NovelDraft,
            novelId: Long? = null,
            coverFile: String? = null,
        ): NovelFormState {
            val official = draft.introOfficial?.takeIf { it.isNotBlank() }
            val custom = draft.introCustom?.takeIf { it.isNotBlank() }
            val source = when {
                custom != null -> IntroSource.CUSTOM
                official != null -> IntroSource.OFFICIAL
                else -> IntroSource.EMPTY
            }
            return NovelFormState(
                novelId = novelId,
                title = draft.title,
                author = draft.author.orEmpty(),
                sourceId = draft.sourceId,
                status = draft.status,
                wordCountText = draft.wordCount?.toString().orEmpty(),
                rating = draft.rating,
                finishedAt = draft.finishedAt,
                tags = draft.tags,
                introOfficial = official,
                introText = custom ?: official.orEmpty(),
                introSource = source,
                review = draft.review.orEmpty(),
                coverUrl = draft.coverUrl,
                coverFile = coverFile,
                sourceBookId = draft.sourceBookId,
                sourceUrl = draft.sourceUrl,
                manualEntry = draft.manualEntry,
            )
        }

        fun fromEntity(entity: NovelEntity, tags: List<TagEntity>): NovelFormState = fromDraft(
            draft = NovelDraft(
                title = entity.title,
                sourceId = entity.sourceId,
                author = entity.author,
                status = NovelStatus.fromDb(entity.status),
                wordCount = entity.wordCount,
                coverUrl = entity.coverUrl,
                introOfficial = entity.introOfficial,
                introCustom = entity.introCustom,
                rating = entity.rating,
                review = entity.review,
                sourceBookId = entity.sourceBookId,
                sourceUrl = entity.sourceUrl,
                manualEntry = entity.manualEntry,
                tags = tags.map { it.name },
                finishedAt = entity.finishedAt,
            ),
            novelId = entity.id,
            coverFile = entity.coverFile,
        )

        fun parseWordCount(text: String): Int? = text.trim().toIntOrNull()
    }
}

/** 标签补全候选：未选中的已有标签，前缀匹配优先，最多 [limit] 个。 */
fun tagSuggestions(
    input: String,
    allTags: List<String>,
    selected: List<String>,
    limit: Int = 8,
): List<String> {
    val selectedKeys = selected.map { NovelValidator.tagNameForCompare(it) }.toSet()
    val needle = NovelValidator.tagNameForCompare(input)
    return allTags
        .filter { NovelValidator.tagNameForCompare(it) !in selectedKeys }
        .distinctBy { NovelValidator.tagNameForCompare(it) }
        .filter { needle.isEmpty() || NovelValidator.tagNameForCompare(it).contains(needle) }
        .sortedWith(
            compareByDescending<String> { NovelValidator.tagNameForCompare(it).startsWith(needle) }
                .thenBy { it },
        )
        .take(limit)
}

/** DatePicker 的 UTC 当天 00:00 → 本地时区当天 00:00 的 epoch 毫秒。 */
fun pickerUtcMillisToLocalDayStart(pickerUtcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(pickerUtcMillis)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

/** 本地当天 00:00 → DatePicker 需要的 UTC 当天 00:00。 */
fun localDayStartToPickerUtcMillis(localMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(localMillis)
        .atZone(zone)
        .toLocalDate()
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

private fun NovelDraft.canonical(): NovelDraft = copy(
    title = title.trim(),
    author = author?.trim()?.ifEmpty { null },
    coverUrl = coverUrl?.trim()?.ifEmpty { null },
    introOfficial = introOfficial?.trim()?.ifEmpty { null },
    introCustom = introCustom?.trim()?.ifEmpty { null },
    review = review?.trim()?.ifEmpty { null },
    sourceBookId = sourceBookId?.trim()?.ifEmpty { null },
    sourceUrl = sourceUrl?.trim()?.ifEmpty { null },
    tags = tags
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { NovelValidator.tagNameForCompare(it) }
        .sortedBy { NovelValidator.tagNameForCompare(it) },
)
