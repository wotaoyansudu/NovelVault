package com.deepseek.novelvault.ui.shelf

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * 批量删除的计划与执行（m2-logic-regression L2 / A.1）。
 *
 * 规则（用户 2026-11-25 更新）：
 * - 允许全选，不做数量上限拦截；
 * - 单次 >200 时先走原有确认框，再弹一次「二次强确认」（独立状态，不是改数字）；
 * - 实际删除按 200 一批提交：每批 byIds/deleteByIds 的 IN 列表 ≤200，
 *   避免 SQLite 999 绑定变量上限；批间 yield，保证不长时间独占线程。
 * - 整个删除在 IO 上执行（L4：事务提交后的封面 File.delete 不得回到主线程）。
 */
const val DELETE_BATCH_SIZE: Int = 200

data class DeletePlan(
    val total: Int,
    val batches: Int,
    /** 是否需要第二次强确认：total > 200。 */
    val requiresSecondConfirm: Boolean,
)

fun planDelete(ids: Collection<Long>, batchSize: Int = DELETE_BATCH_SIZE): DeletePlan {
    require(batchSize > 0) { "batchSize 必须为正数" }
    val total = ids.distinct().size
    val batches = if (total == 0) 0 else (total + batchSize - 1) / batchSize
    return DeletePlan(total = total, batches = batches, requiresSecondConfirm = total > batchSize)
}

/**
 * 按 [batchSize] 分批执行删除，返回实际删除总数。
 *
 * @param dispatcher 生产传 [Dispatchers.IO]；单测注入可观测的 dispatcher。
 * @param deleteBatch 单批删除（生产即 NovelRepository.delete，其内部按 IN ≤200 执行）。
 */
suspend fun deleteNovelsInBatches(
    ids: List<Long>,
    batchSize: Int = DELETE_BATCH_SIZE,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    deleteBatch: suspend (List<Long>) -> Int,
): Int = withContext(dispatcher) {
    var deleted = 0
    val unique = ids.distinct()
    for (batch in unique.chunked(batchSize)) {
        deleted += deleteBatch(batch)
        yield()
    }
    deleted
}
