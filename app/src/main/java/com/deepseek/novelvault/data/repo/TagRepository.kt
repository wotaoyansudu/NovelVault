package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.core.text.NovelValidator
import com.deepseek.novelvault.core.text.hasBlocking
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.db.TagWithCount
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** 标签仓库（docs/04 §3）：重命名、合并（计数相加、书不受影响）。 */
@Singleton
class TagRepository @Inject constructor(
    private val tagDao: TagDao,
    private val transactionRunner: TransactionRunner,
) {

    fun observeAllWithCount(): Flow<List<TagWithCount>> = tagDao.allWithCount()

    suspend fun allWithCount(): List<TagWithCount> = tagDao.allWithCountOnce()

    suspend fun create(raw: String) {
        val name = NovelValidator.tagName(raw)
        if (name.issues.hasBlocking) throw TagValidationException(name.issues)
        transactionRunner.run {
            val key = NovelValidator.tagNameForCompare(name.value)
            if (allWithCount().any { NovelValidator.tagNameForCompare(it.tag.name) == key }) {
                throw DuplicateTagNameException(name.value)
            }
            val tag = com.deepseek.novelvault.data.db.TagEntity(name = name.value, createdAt = System.currentTimeMillis())
            if (tagDao.insertIgnore(tag) == -1L) throw DuplicateTagNameException(name.value)
        }
    }

    suspend fun rename(id: Long, newName: String) {
        val sanitized = NovelValidator.tagName(newName)
        if (sanitized.issues.hasBlocking) throw TagValidationException(sanitized.issues)
        val duplicate = tagDao.byName(sanitized.value)
        if (duplicate != null && duplicate.id != id) throw DuplicateTagNameException(sanitized.value)
        tagDao.rename(id, sanitized.value)
    }

    /** 合并：先把 from 的书关联并入 into（已存在则跳过），再删 from 的关联与标签本身。 */
    suspend fun merge(from: Long, into: Long) {
        if (from == into) return
        transactionRunner.run {
            tagDao.moveLinks(from, into)
            tagDao.deleteLinks(from)
            tagDao.deleteById(from)
        }
    }

    /** 删除标签：先解除所有书籍关联，再删标签本身（书不受影响）。 */
    suspend fun delete(id: Long) {
        transactionRunner.run {
            tagDao.deleteLinks(id)
            tagDao.deleteById(id)
        }
    }
}
