package com.deepseek.novelvault.core.time

/**
 * 时间源抽象（docs/02 §1 core/time）：业务代码只依赖本接口，
 * 单测注入固定时钟，避免 DateTimeFormatter 与 System.currentTimeMillis() 散落各处。
 */
fun interface Clock {
    fun nowMillis(): Long
}

/** 生产实现：UTC epoch 毫秒（docs/04 §0：时间统一存 epoch 毫秒）。 */
object SystemEpochClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
