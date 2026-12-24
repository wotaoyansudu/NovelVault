package com.deepseek.novelvault.data.maint

import com.deepseek.novelvault.data.cover.CoverStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 一键清理（docs/04 §11）。
 *
 * 注意：封面文件删除必须在 Room 事务**之外**执行（docs/02 §2.5：删文件失败只记日志、不回滚数据），
 * 因此 [cleanOrphanCovers] 先取数据库当前引用集合，再调用 [CoverStore.deleteOrphans]，
 * 不要把文件 IO 包进 withTransaction。
 */
@Singleton
class DataMaintenance @Inject constructor(
    private val gateway: MaintenanceGateway,
    private val coverStore: CoverStore,
) {

    suspend fun cleanOrphanTagLinks(): Int = gateway.deleteOrphanTagLinks()

    /**
     * 在事务之外删除孤儿封面，返回实际删除的文件数。
     * [report] 仅用于快速判断是否有孤儿；实际以数据库当前引用集合为准（可能包含报告后新增的孤儿）。
     */
    suspend fun cleanOrphanCovers(report: IssueReport): Int {
        if (report.orphanCovers.isEmpty()) return 0
        val validNames = gateway.coverFileRefs().map { it.coverFile }.toSet()
        return coverStore.deleteOrphans(validNames)
    }
}
