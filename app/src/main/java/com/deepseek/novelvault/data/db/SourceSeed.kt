package com.deepseek.novelvault.data.db

/**
 * 预置来源的数据定义（docs/04 §1「预置数据（首次建库插入）」、docs/01 FR-SRC-01）。
 *
 * 7 个预置来源：前 5 个绑定抓取适配器，后 2 个（次元姬、其它）为纯分类来源，
 * site_key = NULL，只能手动录入。建库回调与单元测试共用这一份定义，避免文档与代码漂移。
 */
data class SeedSource(
    val name: String,
    val siteKey: String?,
    val sortOrder: Int,
    val builtIn: Boolean,
) {
    fun toEntity(): SourceEntity = SourceEntity(
        name = name,
        siteKey = siteKey,
        sortOrder = sortOrder,
        builtIn = builtIn,
    )
}

object SourceSeed {

    /** 有抓取适配器的 site_key（docs/01 §2.3）：起点/番茄/刺猬猫/飞卢/菠萝包。 */
    val FETCHABLE_SITE_KEYS: Set<String> = setOf("qidian", "fanqie", "ciweimao", "faloo", "sfacg")

    // 只升级未改名且尚未绑定适配器的内置来源，保留原 id 与书籍关联。
    const val UPGRADE_SFACG_SQL =
        "UPDATE sources SET site_key = 'sfacg' WHERE built_in = 1 AND site_key IS NULL AND name = '菠萝包轻小说'"

    /** 首次建库按 sort_order 升序写入的 7 条来源。顺序即展示顺序。 */
    val INITIAL: List<SeedSource> = listOf(
        SeedSource(name = "起点中文网", siteKey = "qidian", sortOrder = 10, builtIn = true),
        SeedSource(name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true),
        SeedSource(name = "刺猬猫", siteKey = "ciweimao", sortOrder = 30, builtIn = true),
        SeedSource(name = "飞卢", siteKey = "faloo", sortOrder = 40, builtIn = true),
        SeedSource(name = "菠萝包轻小说", siteKey = "sfacg", sortOrder = 50, builtIn = true),
        SeedSource(name = "次元姬", siteKey = null, sortOrder = 60, builtIn = true),
        SeedSource(name = "其它", siteKey = null, sortOrder = 999, builtIn = true),
    )

    /**
     * 该来源是否有抓取适配器；供添加页决定是否显示「搜索」按钮。
     * null / 空串 / 未知 site_key 一律视为纯分类（仅手动）。
     */
    fun isFetchable(siteKey: String?): Boolean =
        siteKey != null && siteKey in FETCHABLE_SITE_KEYS

    /**
     * 建库回调用的参数化 INSERT。
     * Room 的 onCreate 回调拿不到 DAO，只能走 SupportSQLiteDatabase；
     * 绑定参数而非拼接字符串，和仓库层的写入纪律保持一致。
     */
    const val INSERT_SQL: String =
        "INSERT INTO sources (name, site_key, sort_order, built_in) VALUES (?, ?, ?, ?)"

    /** [INSERT_SQL] 的绑定参数，顺序必须与语句中的占位符一致。 */
    fun seedArgs(seed: SeedSource): Array<Any?> = arrayOf(
        seed.name,
        seed.siteKey,
        seed.sortOrder,
        if (seed.builtIn) 1 else 0,
    )
}
