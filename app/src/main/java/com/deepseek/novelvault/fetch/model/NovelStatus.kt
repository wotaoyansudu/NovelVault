package com.deepseek.novelvault.fetch.model

/**
 * 抓取层识别出的连载状态（docs/02 §3.1）。
 *
 * 落库值：SERIALIZING=0、FINISHED=1、UNKNOWN=2 —— novels.status 是 INTEGER，
 * 存 2 不需要改列类型、也不需要写迁移（用户决策 2026-11-24）。
 *
 * 站点没有暴露状态（如飞卢）时返回 [UNKNOWN]，绝不再猜成「连载」或「完结」；
 * 数据显示为「未知」，由用户手改。
 */
enum class NovelStatus(val dbValue: Int) {
    SERIALIZING(0),
    FINISHED(1),
    UNKNOWN(2),
}

/**
 * 落库整数 → 状态。
 *
 * 0/1/2 之外的旧值、脏值或未来新增值一律回落到 [NovelStatus.UNKNOWN]（>=3、负数同样回落），
 * 避免把未知数据静默显示成「连载」。
 */
fun statusFromInt(value: Int): NovelStatus = when (value) {
    0 -> NovelStatus.SERIALIZING
    1 -> NovelStatus.FINISHED
    else -> NovelStatus.UNKNOWN
}

/** 状态 → 落库整数（UNKNOWN=2）。 */
fun intFromStatus(status: NovelStatus): Int = status.dbValue
