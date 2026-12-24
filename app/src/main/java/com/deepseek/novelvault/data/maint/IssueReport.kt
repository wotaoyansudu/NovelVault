package com.deepseek.novelvault.data.maint

data class DuplicateNovel(val id: Long, val createdAt: Long, val title: String = "")

/** 同一去重键（title_norm, author_norm, source_id）下的重复书组，供用户决定保留哪本。 */
data class DedupKeyGroup(
    val titleNorm: String,
    val authorNorm: String,
    val sourceId: Long,
    val novels: List<DuplicateNovel>,
)

/** docs/04 §11 数据完整性检查结果（只读快照）。 */
data class IssueReport(
    val orphanTagLinks: Int,
    val duplicateNovels: List<DedupKeyGroup>,
    val orphanCovers: List<String>,
    val missingCovers: List<Long>,
    val invalidRatings: List<Long>,
    val emptyTitles: List<Long>,
    val checkedAt: Long,
    val totalNovels: Int,
) {
    /**
     * 缺失封面允许存在（docs/04 §11：展示时回退外链），因此不计入不健康；
     * 其余五类问题全空即健康。
     */
    fun isHealthy(): Boolean =
        orphanTagLinks == 0 &&
            duplicateNovels.isEmpty() &&
            orphanCovers.isEmpty() &&
            invalidRatings.isEmpty() &&
            emptyTitles.isEmpty()
}
