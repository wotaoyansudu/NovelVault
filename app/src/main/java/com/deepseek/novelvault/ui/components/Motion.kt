package com.deepseek.novelvault.ui.components

/**
 * 动效常量（design/paper-study-spec.md §6 / docs/03 §1.4「克制」）。
 *
 * 全项目只允许两组时长：页面切换 240ms 淡入 + 8dp 位移、列表项删除 180ms 淡出；
 * 无弹跳、无缩放回弹。所有动画走 Compose 动画 API，系统「减少动画」
 * （animator duration scale = 0）时 Compose 的 MotionDurationScale 会把 tween 时长缩到 0，
 * 因此这里不再自己加 delay，避免出现「系统已关动画但代码还在等」的第二套时长。
 */
object PaperMotion {

    /** 页面（导航）切换时长：240ms。 */
    const val PAGE_TRANSITION_MILLIS: Int = 240

    /** 页面进入的轻微位移：8dp（不要写成更大的滑屏）。 */
    const val PAGE_TRANSITION_OFFSET_DP: Int = 8

    /** 列表项删除淡出时长：180ms。 */
    const val DELETE_FADE_MILLIS: Int = 180

    // 「减少动画」不在这里自建第二套计时：Compose 的 WindowRecomposer 读取系统
    // animator_duration_scale 并驱动 MotionDurationScale，scale=0 时 tween 直接归零。
}
