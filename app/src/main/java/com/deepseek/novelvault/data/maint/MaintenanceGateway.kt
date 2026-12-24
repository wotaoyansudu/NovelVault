package com.deepseek.novelvault.data.maint

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.deepseek.novelvault.data.db.AppDatabase
import com.deepseek.novelvault.data.repo.TransactionRunner
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 自检所需的最小查询/清理接口（生产 Room，测试 sqlite-jdbc）。 */
interface MaintenanceGateway {
    suspend fun totalNovels(): Int
    suspend fun orphanTagLinkCount(): Int
    suspend fun duplicateGroups(): List<DedupKeyGroup>
    suspend fun coverFileRefs(): List<CoverFileRef>
    suspend fun invalidRatings(): List<Long>
    suspend fun emptyTitles(): List<Long>

    /** 删除指向不存在书/标签的 novel_tags，返回删除行数（事务内）。 */
    suspend fun deleteOrphanTagLinks(): Int
}

data class CoverFileRef(val novelId: Long, val coverFile: String)

@Singleton
class RoomMaintenanceGateway @Inject constructor(
    private val database: AppDatabase,
    private val transactionRunner: TransactionRunner,
) : MaintenanceGateway {

    private val db: SupportSQLiteDatabase get() = database.openHelper.writableDatabase

    override suspend fun totalNovels(): Int = withContext(Dispatchers.IO) {
        readInt("SELECT COUNT(*) FROM novels")
    }

    override suspend fun orphanTagLinkCount(): Int = withContext(Dispatchers.IO) {
        readInt(
            "SELECT COUNT(*) FROM novel_tags nt " +
                "LEFT JOIN novels n ON n.id = nt.novel_id " +
                "LEFT JOIN tags t ON t.id = nt.tag_id " +
                "WHERE n.id IS NULL OR t.id IS NULL",
        )
    }

    override suspend fun duplicateGroups(): List<DedupKeyGroup> = withContext(Dispatchers.IO) {
        val groups = mutableListOf<DedupKeyGroup>()
        read(
            "SELECT title_norm, author_norm, source_id, COUNT(*) AS c FROM novels " +
                "GROUP BY title_norm, author_norm, source_id HAVING c >= 2",
        ) { cursor ->
            val titleNorm = cursor.getString(0)
            val authorNorm = cursor.getString(1)
            val sourceId = cursor.getLong(2)
            val novels = read(
                "SELECT id, created_at, title FROM novels WHERE title_norm = ? AND author_norm = ? " +
                    "AND source_id = ? ORDER BY created_at ASC, id ASC",
                arrayOf(titleNorm, authorNorm, sourceId),
            ) { row -> DuplicateNovel(row.getLong(0), row.getLong(1), row.getString(2)) }
            groups += DedupKeyGroup(titleNorm, authorNorm, sourceId, novels)
        }
        groups
    }

    override suspend fun coverFileRefs(): List<CoverFileRef> = withContext(Dispatchers.IO) {
        read(
            "SELECT id, cover_file FROM novels " +
                "WHERE cover_file IS NOT NULL AND TRIM(cover_file) <> ''",
        ) { cursor -> CoverFileRef(cursor.getLong(0), cursor.getString(1)) }
    }

    override suspend fun invalidRatings(): List<Long> = withContext(Dispatchers.IO) {
        read("SELECT id FROM novels WHERE rating IS NOT NULL AND (rating < 0 OR rating > 10) ORDER BY id") { it.getLong(0) }
    }

    override suspend fun emptyTitles(): List<Long> = withContext(Dispatchers.IO) {
        read("SELECT id FROM novels WHERE TRIM(title) = '' ORDER BY id") { it.getLong(0) }
    }

    override suspend fun deleteOrphanTagLinks(): Int = withContext(Dispatchers.IO) {
        transactionRunner.run {
            val orphanCount = readInt(
                "SELECT COUNT(*) FROM novel_tags nt " +
                    "LEFT JOIN novels n ON n.id = nt.novel_id " +
                    "LEFT JOIN tags t ON t.id = nt.tag_id " +
                    "WHERE n.id IS NULL OR t.id IS NULL",
            )
            if (orphanCount > 0) {
                db.execSQL(
                    "DELETE FROM novel_tags WHERE novel_id NOT IN (SELECT id FROM novels) " +
                        "OR tag_id NOT IN (SELECT id FROM tags)",
                )
            }
            orphanCount
        }
    }

    private fun readInt(sql: String): Int {
        db.query(sql).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }

    private fun <T> read(sql: String, mapper: (Cursor) -> T): List<T> {
        val result = mutableListOf<T>()
        db.query(sql).use { cursor ->
            while (cursor.moveToNext()) result += mapper(cursor)
        }
        return result
    }

    private fun <T> read(sql: String, args: Array<out Any?>, mapper: (Cursor) -> T): List<T> {
        val result = mutableListOf<T>()
        db.query(sql, args).use { cursor ->
            while (cursor.moveToNext()) result += mapper(cursor)
        }
        return result
    }
}