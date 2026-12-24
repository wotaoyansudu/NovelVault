package com.deepseek.novelvault.data.repo

import java.time.LocalDate
import java.time.ZoneId

/**
 * 动态筛选 SQL 构造（docs/02 §2.6）。
 * 只拼接固定的 WHERE 片段，用户输入一律走 ? 参数绑定；排序走 [NovelSortKey] 白名单。
 */
object NovelQueryBuilder {

    data class WhereClause(val sql: String, val args: List<Any?>)

    fun where(filter: NovelFilter, zone: ZoneId = ZoneId.systemDefault()): WhereClause {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any?>()

        val keyword = filter.keyword?.trim().orEmpty()
        if (keyword.isNotEmpty()) {
            val like = "%" + keyword + "%"
            conditions += "(" +
                "title LIKE ? OR " +
                "IFNULL(author, '') LIKE ? OR " +
                "IFNULL(intro_custom, IFNULL(intro_official, '')) LIKE ? OR " +
                "IFNULL(review, '') LIKE ? OR " +
                "id IN (SELECT nt.novel_id FROM novel_tags nt JOIN tags t ON t.id = nt.tag_id WHERE t.name LIKE ?)" +
                ")"
            repeat(5) { args += like }
        }
        if (filter.sourceIds.isNotEmpty()) {
            conditions += "source_id IN (" + filter.sourceIds.joinToString(",") { "?" } + ")"
            args.addAll(filter.sourceIds.toList())
        }
        filter.readingState?.let { conditions += "read_state = ?"; args += it }
        filter.status?.let {
            conditions += "status = ?"
            args += it.dbValue
        }
        filter.ratingMin?.let {
            conditions += "(rating IS NOT NULL AND rating >= ?)"
            args += it
        }
        filter.wordMin?.let {
            conditions += "(word_count IS NOT NULL AND word_count >= ?)"
            args += it
        }
        filter.wordMax?.let {
            conditions += "(word_count IS NOT NULL AND word_count <= ?)"
            args += it
        }
        filter.createdFrom?.let {
            conditions += "created_at >= ?"
            args += it
        }
        filter.createdTo?.let {
            conditions += "created_at <= ?"
            args += it
        }
        filter.finishedYear?.let { year ->
            conditions += "finished_at BETWEEN ? AND ?"
            args += yearStartMillis(year, zone)
            args += yearEndMillis(year, zone)
        }
        if (filter.manualOnly) {
            conditions += "manual_entry = 1"
        }
        if (filter.tagIds.isNotEmpty()) {
            conditions += "id IN (SELECT novel_id FROM novel_tags WHERE tag_id IN (" +
                filter.tagIds.joinToString(",") { "?" } + "))"
            args.addAll(filter.tagIds.toList())
        }

        return WhereClause(
            sql = if (conditions.isEmpty()) "1=1" else conditions.joinToString(" AND "),
            args = args,
        )
    }

    fun selectSql(filter: NovelFilter, sort: NovelSortKey, zone: ZoneId = ZoneId.systemDefault()): WhereClause {
        val clause = where(filter, zone)
        return WhereClause("SELECT * FROM novels WHERE " + clause.sql + " ORDER BY " + sort.sql, clause.args)
    }

    fun countSql(filter: NovelFilter, zone: ZoneId = ZoneId.systemDefault()): WhereClause {
        val clause = where(filter, zone)
        return WhereClause("SELECT COUNT(*) FROM novels WHERE " + clause.sql, clause.args)
    }

    fun yearStartMillis(year: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun yearEndMillis(year: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
}