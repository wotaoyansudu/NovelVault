package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.db.SourceDao
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.SourceWithCount
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** 来源仓库（docs/04 §1 规则：预置来源可改名不可删；自定义来源删除前必须迁移书籍）。 */
@Singleton
class SourceRepository @Inject constructor(
    private val sourceDao: SourceDao,
    private val novelDao: NovelDao,
    private val transactionRunner: TransactionRunner,
) {

    fun observeAll(): Flow<List<SourceEntity>> = sourceDao.observeAll()

    suspend fun all(): List<SourceEntity> = sourceDao.all()

    /** 来源管理列表：带每来源书籍数，顺序与书架筛选/来源页一致。 */
    fun observeAllWithCount(): Flow<List<SourceWithCount>> = sourceDao.observeAllWithCount()

    suspend fun allWithCount(): List<SourceWithCount> = sourceDao.allWithCountOnce()

    suspend fun byId(id: Long): SourceEntity? = sourceDao.byId(id)

    suspend fun create(
        name: String,
        siteKey: String? = null,
        sortOrder: Int? = null,
    ): Long {
        val displayName = name.trim()
        require(displayName.isNotEmpty()) { "来源名不能为空" }
        val normalizedSiteKey = siteKey?.trim()?.ifEmpty { null }
        require(normalizedSiteKey == null || normalizedSiteKey in KNOWN_SITE_KEYS) {
            "未知抓取器：" + normalizedSiteKey
        }
        if (sourceDao.byName(displayName) != null) throw DuplicateSourceNameException(displayName)

        val order = sortOrder ?: (sourceDao.maxSortOrder() + SORT_STEP)
        return sourceDao.insert(
            SourceEntity(
                name = displayName,
                siteKey = normalizedSiteKey,
                sortOrder = order,
                builtIn = false,
            ),
        )
    }

    /** 预置来源也允许改名（docs/04 §1 规则）。 */
    suspend fun rename(id: Long, newName: String) {
        val existing = sourceDao.byId(id) ?: throw SourceNotFoundException(id)
        val displayName = newName.trim()
        require(displayName.isNotEmpty()) { "来源名不能为空" }
        val duplicate = sourceDao.byName(displayName)
        if (duplicate != null && duplicate.id != id) throw DuplicateSourceNameException(displayName)
        sourceDao.update(existing.copy(name = displayName))
    }

    /**
     * 上移/下移一个来源：按当前显示顺序重排后把 sort_order 重新写成 10/20/30…
     * （不依赖两个值交换，遇到历史遗留的相同 sort_order 也能得到确定顺序）。
     */
    suspend fun move(id: Long, up: Boolean) {
        transactionRunner.run {
            val ordered = sourceDao.all().sortedWith(compareBy({ it.sortOrder }, { it.id }))
            val index = ordered.indexOfFirst { it.id == id }
            if (index < 0) throw SourceNotFoundException(id)
            val target = if (up) index - 1 else index + 1
            if (target !in ordered.indices) return@run
            val reordered = ordered.toMutableList().apply { add(target, removeAt(index)) }
            reordered.forEachIndexed { position, source ->
                val order = (position + 1) * SORT_STEP
                if (source.sortOrder != order) sourceDao.update(source.copy(sortOrder = order))
            }
        }
    }

    suspend fun delete(id: Long, migrateToSourceId: Long? = null) {
        val existing = sourceDao.byId(id) ?: throw SourceNotFoundException(id)
        if (existing.builtIn) throw BuiltInSourceNotDeletableException(id)

        val bookCount = novelDao.countBySource(id)
        if (bookCount == 0) {
            sourceDao.deleteById(id)
            return
        }
        if (migrateToSourceId == null || migrateToSourceId == id) {
            throw SourceInUseException(id, bookCount)
        }
        if (sourceDao.byId(migrateToSourceId) == null) throw SourceNotFoundException(migrateToSourceId)
        transactionRunner.run {
            novelDao.migrateSource(id, migrateToSourceId)
            sourceDao.deleteById(id)
        }
    }

    private companion object {
        const val SORT_STEP = 10
        val KNOWN_SITE_KEYS = com.deepseek.novelvault.data.db.SourceSeed.FETCHABLE_SITE_KEYS
    }
}