package com.deepseek.novelvault.data.maint

import java.sql.Connection

/** 测试用 sqlite-jdbc 网关（生产实现为 RoomMaintenanceGateway）。 */
class JdbcMaintenanceGateway(private val db: Connection) : MaintenanceGateway {

    override suspend fun totalNovels(): Int = int("SELECT COUNT(*) FROM novels")

    override suspend fun orphanTagLinkCount(): Int = int(
        "SELECT COUNT(*) FROM novel_tags nt " +
            "LEFT JOIN novels n ON n.id = nt.novel_id " +
            "LEFT JOIN tags t ON t.id = nt.tag_id " +
            "WHERE n.id IS NULL OR t.id IS NULL",
    )

    override suspend fun duplicateGroups(): List<DedupKeyGroup> {
        val groups = mutableListOf<DedupKeyGroup>()
        db.prepareStatement(
            "SELECT title_norm, author_norm, source_id, COUNT(*) AS c FROM novels " +
                "GROUP BY title_norm, author_norm, source_id HAVING c >= 2",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                while (rows.next()) {
                    val titleNorm = rows.getString(1)
                    val authorNorm = rows.getString(2)
                    val sourceId = rows.getLong(3)
                    val novels = mutableListOf<DuplicateNovel>()
                    db.prepareStatement(
                        "SELECT id, created_at, title FROM novels WHERE title_norm = ? AND author_norm = ? " +
                            "AND source_id = ? ORDER BY created_at ASC, id ASC",
                    ).use { inner ->
                        inner.setString(1, titleNorm)
                        inner.setString(2, authorNorm)
                        inner.setLong(3, sourceId)
                        inner.executeQuery().use { novelRows ->
                            while (novelRows.next()) {
                                novels += DuplicateNovel(
                                    id = novelRows.getLong(1),
                                    createdAt = novelRows.getLong(2),
                                    title = novelRows.getString(3),
                                )
                            }
                        }
                    }
                    groups += DedupKeyGroup(titleNorm, authorNorm, sourceId, novels)
                }
            }
        }
        return groups
    }

    override suspend fun coverFileRefs(): List<CoverFileRef> {
        val result = mutableListOf<CoverFileRef>()
        db.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT id, cover_file FROM novels " +
                    "WHERE cover_file IS NOT NULL AND TRIM(cover_file) <> ''",
            ).use { rows ->
                while (rows.next()) result += CoverFileRef(rows.getLong(1), rows.getString(2))
            }
        }
        return result
    }

    override suspend fun invalidRatings(): List<Long> = longs(
        "SELECT id FROM novels WHERE rating IS NOT NULL AND (rating < 0 OR rating > 10) ORDER BY id",
    )

    override suspend fun emptyTitles(): List<Long> = longs("SELECT id FROM novels WHERE TRIM(title) = '' ORDER BY id")

    override suspend fun deleteOrphanTagLinks(): Int {
        db.autoCommit = false
        return try {
            val count = orphanTagLinkCount()
            if (count > 0) {
                db.createStatement().use {
                    it.executeUpdate(
                        "DELETE FROM novel_tags WHERE novel_id NOT IN (SELECT id FROM novels) " +
                            "OR tag_id NOT IN (SELECT id FROM tags)",
                    )
                }
            }
            db.commit()
            count
        } catch (error: Throwable) {
            db.rollback()
            throw error
        } finally {
            db.autoCommit = true
        }
    }

    private fun int(sql: String): Int = longs(sql).firstOrNull()?.toInt() ?: 0

    private fun longs(sql: String): List<Long> {
        val result = mutableListOf<Long>()
        db.createStatement().use { statement ->
            statement.executeQuery(sql).use { rows ->
                while (rows.next()) result += rows.getLong(1)
            }
        }
        return result
    }
}