package com.deepseek.novelvault.fetch.webview

/**
 * 透明 [FetchActivity] 的存续判定（纯逻辑、不碰 Android，JVM 可秒级单测）。
 *
 * 两条退出条件，任一满足就让宿主退出：
 *
 * 1. **空闲退出**：创建后 [idleExitMillis]（默认 3s）内**没有**抓取在使用 WebView。
 *    抓取结束（[WebViewSessionBroker.endUse]）后，Activity 必须尽快让出栈顶：
 *    它的窗口是 NOT_FOCUSABLE 的 1dp 窗口，停在栈顶时整个 App 没有可聚焦窗口，
 *    用户一摸屏幕就是 Input dispatching timed out (Application does not have a focused window)
 *    —— t3/m72 实测的 ANR；
 * 2. **寿命上限**：[maxLifetimeMillis]（默认 30s）到点无条件退出。
 *    兜底 WebView 卡死、onPageFinished 永不回调、拿不到会话等所有「没人来收尾」的情况。
 *
 * 正常路径不依赖这里：WebViewHost 一次加载结束就调用 [WebViewSessionBroker.requestHostExit] 直接退出；
 * 本类只保证「万一没人叫它退出，它也一定会走」。
 */
internal class FetchHostLifetime(
    private val idleExitMillis: Long = DEFAULT_IDLE_EXIT_MS,
    private val maxLifetimeMillis: Long = DEFAULT_MAX_LIFETIME_MS,
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MILLI },
) {

    private val createdAt: Long = clock()

    /** 宿主已存在多久（毫秒）。 */
    fun ageMillis(now: Long = clock()): Long = now - createdAt

    /**
     * 是否应当退出。
     *
     * @param now 当前时间（毫秒，与 [clock] 同源；测试直接传入）。
     * @param inUse 是否还有抓取在使用 WebView（[WebViewSessionBroker.isInUse]）。
     */
    fun shouldExit(now: Long = clock(), inUse: Boolean): Boolean {
        val age = ageMillis(now)
        if (age >= maxLifetimeMillis) return true
        return !inUse && age >= idleExitMillis
    }

    companion object {
        /** 空闲多久就退出（正常路径由 requestHostExit 立即退出，这里只是兜底）。 */
        const val DEFAULT_IDLE_EXIT_MS: Long = 3_000L

        /** 无条件退出的寿命上限：比最长的单次抓取（起点 25s）再宽 5s。 */
        const val DEFAULT_MAX_LIFETIME_MS: Long = 30_000L

        private const val NANOS_PER_MILLI: Long = 1_000_000L
    }
}
