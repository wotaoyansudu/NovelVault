package com.deepseek.novelvault.data.cover

import com.deepseek.novelvault.data.db.CoverDao
import com.deepseek.novelvault.data.db.PendingCover
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update

/** 进程内单个消费者，Room 保存成功后异步下载。未完成项留在数据库中，下次启动接着处理。 */
class CoverSync(private val dao: CoverDao, private val store: CoverStore) {
    private val networkGeneration = MutableStateFlow(0L)

    fun retryPending() = networkGeneration.update { it + 1 }

    suspend fun run(changes: Flow<*>) {
        dao.linkedFiles().filter { store.localFile(it) == null }.chunked(200).forEach { dao.unlinkMissing(it) }
        var generation = networkGeneration.value
        val failed = mutableSetOf<String>()
        // 先合并通知再查询，避免大量导入时每写入一个文件就重新读取全部待下载记录。
        changes.combine(networkGeneration) { _, version -> version }
            .conflate()
            .collect { version ->
                if (generation != version) {
                    failed.clear()
                    generation = version
                }
                val groups = dao.pending().groupBy(PendingCover::url)
                failed.retainAll(groups.keys)
                // 同一地址只请求一次，最多同时解码两张，避免导入大书库时挤占内存。
                for (batch in groups.filterKeys { it !in failed }.values.chunked(2)) {
                    val results = coroutineScope {
                        batch.map { books ->
                            async {
                                val first = books.first()
                                books to store.save(first.id, first.url)
                            }
                        }.awaitAll()
                    }
                    for ((books, file) in results) {
                        if (file == null) failed.add(books.first().url)
                        else books.forEach { dao.attach(it.id, it.url, file) }
                    }
                }
            }
    }
}
