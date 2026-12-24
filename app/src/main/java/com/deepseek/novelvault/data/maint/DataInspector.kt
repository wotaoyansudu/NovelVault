package com.deepseek.novelvault.data.maint

import com.deepseek.novelvault.core.time.Clock
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 数据完整性自检（docs/04 §11）。只读：不删除、不更新任何数据，只返回 [IssueReport]。
 */
class DataInspector(
    private val gateway: MaintenanceGateway,
    private val coversDirectory: File,
    private val clock: Clock,
) {

    suspend fun check(): IssueReport = withContext(Dispatchers.IO) {
        val references = gateway.coverFileRefs()
        val referencedNames = references.map { it.coverFile }.toSet()
        val filesOnDisk = coversDirectory.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.toSet()
            .orEmpty()

        val orphanCovers = (filesOnDisk - referencedNames).sorted()
        val missingCovers = references
            .filter { it.coverFile !in filesOnDisk }
            .map { it.novelId }
            .sorted()

        IssueReport(
            orphanTagLinks = gateway.orphanTagLinkCount(),
            duplicateNovels = gateway.duplicateGroups(),
            orphanCovers = orphanCovers,
            missingCovers = missingCovers,
            invalidRatings = gateway.invalidRatings(),
            emptyTitles = gateway.emptyTitles(),
            checkedAt = clock.nowMillis(),
            totalNovels = gateway.totalNovels(),
        )
    }
}
