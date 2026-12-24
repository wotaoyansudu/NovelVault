package com.deepseek.novelvault.core.text

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.floor

/** 展示格式化（docs/04 §4.2~§4.4）。全部纯函数，时间一律显式传入 zone，便于测试。 */
object Formatters {

    private val DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    private val DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    const val EMPTY_VALUE = "—"

    /** 字数：NULL 显示破折号；小于 1 万显示「8,540 字」；否则「1,234.5 万字」（不做亿换算）。 */
    fun formatWordCount(wordCount: Int?): String {
        if (wordCount == null) return EMPTY_VALUE
        return if (wordCount < 10_000) {
            String.format(Locale.ROOT, "%,d 字", wordCount)
        } else {
            // 截断而不是四舍五入：12,345,678 字 → 1,234.5 万字（docs/04 §4.2 示例）。
            val tenths = wordCount / 1_000
            String.format(Locale.ROOT, "%,d.%d 万字", tenths / 10, tenths % 10)
        }
    }

    /** 评分：NULL 显示「未评分」；否则「8.5 / 10」。 */
    fun formatRating(rating: Double?): String =
        if (rating == null) "未评分" else String.format(Locale.ROOT, "%.1f / 10", rating)

    /** 五星图：5 颗星中几颗满、是否半星、几颗空。 */
    data class StarRating(val fullStars: Int, val hasHalfStar: Boolean, val emptyStars: Int) {
        init {
            require(fullStars in 0..5) { "fullStars 越界" }
            require(emptyStars >= 0) { "emptyStars 越界" }
            require(fullStars + emptyStars + (if (hasHalfStar) 1 else 0) == 5) { "星数必须恰好 5 颗" }
        }
    }

    /**
     * stars = rating / 2，满星取整；余数达到半颗星（0.25 个整星）就画半星。
     * 这样 8.5 分得到「4 满 + 半星」，与 docs/04 §4.3 示例一致。
     */
    fun starRating(rating: Double?): StarRating {
        if (rating == null) return StarRating(0, false, 5)
        val stars = (rating / 2.0).coerceIn(0.0, 5.0)
        val full = floor(stars).toInt().coerceAtMost(5)
        val remainder = stars - full
        val half = full < 5 && remainder >= 0.25
        val empty = (5 - full - if (half) 1 else 0).coerceAtLeast(0)
        return StarRating(full, half, empty)
    }

    /** 日期：2026-11-24（入库时间 / 读完日期）。 */
    fun formatDate(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DATE_FORMAT.format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    /** CSV 用的「入库时间」：2026-11-24 21:10。 */
    fun formatDateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DATE_TIME_FORMAT.format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    /** 最近阅读：今天 21:10 / 昨天 09:30 / 2026-11-20。 */
    fun formatRelativeRead(
        nowMillis: Long,
        targetMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val target = Instant.ofEpochMilli(targetMillis).atZone(zone)
        return when (ChronoUnit.DAYS.between(target.toLocalDate(), now.toLocalDate())) {
            0L -> "今天 " + TIME_FORMAT.format(target)
            1L -> "昨天 " + TIME_FORMAT.format(target)
            else -> DATE_FORMAT.format(target)
        }
    }

    /** 抓取到的「更新于」：3 天前；超过 7 天显示日期。 */
    fun formatUpdatedAgo(
        nowMillis: Long,
        targetMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val targetDate = Instant.ofEpochMilli(targetMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(targetDate, nowDate)
        return when {
            days <= 0L -> "今天"
            days <= 7L -> days.toString() + " 天前"
            else -> DATE_FORMAT.format(targetDate)
        }
    }
}