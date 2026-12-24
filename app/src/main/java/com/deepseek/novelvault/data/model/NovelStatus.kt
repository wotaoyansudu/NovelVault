package com.deepseek.novelvault.data.model

/**
 * 连载状态（docs/04 §2、§5.1）：SERIALIZING 落库 0、COMPLETED 落库 1、UNKNOWN 落库 2。
 *
 * UNKNOWN 是「站点没暴露状态」的显式值（如飞卢），不是兜底垃圾值：
 * 落库 2、备份导出与用户手改都依赖它。用户决策 2026-11-24：绝不把未知静默算成连载。
 */
enum class NovelStatus(val dbValue: Int) {
    SERIALIZING(0),
    COMPLETED(1),
    UNKNOWN(2),
    ;

    /** 写库用的整数（与 [dbValue] 同源，读起来比直接取属性更明确）。 */
    fun toDb(): Int = dbValue

    companion object {
        /**
         * 落库值 → 状态：0 连载、1 完结、2 未知。
         *
         * 其余历史脏值（>= 3、负数、-1 之类的占位）一律回落 [UNKNOWN]：
         * 宁可显示「未知」让用户手改，也不要静默显示成「连载」。
         */
        fun fromDb(value: Int): NovelStatus = entries.firstOrNull { it.dbValue == value } ?: UNKNOWN

        /**
         * 备份 JSON 里的状态字符串 → 状态：大小写不敏感、容忍首尾空白。
         *
         * 缺失（null/空串）与无法识别的字符串（手改过的备份、未来新增值）一律 [UNKNOWN]，
         * 与 [fromDb] 同一原则：不猜连载。
         */
        fun fromLabel(raw: String?): NovelStatus {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return UNKNOWN
            return entries.firstOrNull { it.name.equals(text, ignoreCase = true) } ?: UNKNOWN
        }
    }
}
