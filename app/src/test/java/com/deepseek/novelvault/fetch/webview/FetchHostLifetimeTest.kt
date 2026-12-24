package com.deepseek.novelvault.fetch.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 透明 FetchActivity 的存续判定：空闲退出、寿命上限、使用中不退出（t11）。 */
class FetchHostLifetimeTest {

    private var now: Long = 1_000L

    private fun lifetime(
        idleExitMillis: Long = 3_000,
        maxLifetimeMillis: Long = 30_000,
    ) = FetchHostLifetime(
        idleExitMillis = idleExitMillis,
        maxLifetimeMillis = maxLifetimeMillis,
        clock = { now },
    )

    @Test
    fun `创建后刚拿到 WebView 时不应退出`() {
        val host = lifetime()
        assertEquals(0L, host.ageMillis(now))
        assertFalse("刚建好、还没开始抓取时不能立刻退出", host.shouldExit(now = now, inUse = false))
    }

    @Test
    fun `空闲超过阈值后退出`() {
        val host = lifetime(idleExitMillis = 3_000)
        assertFalse(host.shouldExit(now = now + 2_999, inUse = false))
        assertTrue("空闲 3s 就应该让出栈顶", host.shouldExit(now = now + 3_000, inUse = false))
    }

    @Test
    fun `使用中不因空闲退出`() {
        val host = lifetime(idleExitMillis = 3_000)
        assertFalse(
            "抓取正在进行时不能退出，否则会杀掉正在加载的 WebView",
            host.shouldExit(now = now + 10_000, inUse = true),
        )
    }

    @Test
    fun `寿命上限到点无条件退出`() {
        val host = lifetime(idleExitMillis = 3_000, maxLifetimeMillis = 30_000)
        assertFalse(host.shouldExit(now = now + 29_999, inUse = true))
        assertTrue(
            "WebView 卡死、一直显示使用中也要在寿命上限退出",
            host.shouldExit(now = now + 30_000, inUse = true),
        )
    }

    @Test
    fun `默认阈值与起点最长抓取兼容`() {
        val host = FetchHostLifetime(clock = { now })
        assertTrue(
            "默认寿命上限必须容得下起点 25s 的单次抓取",
            FetchHostLifetime.DEFAULT_MAX_LIFETIME_MS > FetchRequest.QIDIAN_TIMEOUT_MS,
        )
        assertTrue("默认空闲阈值应远小于寿命上限", FetchHostLifetime.DEFAULT_IDLE_EXIT_MS < FetchHostLifetime.DEFAULT_MAX_LIFETIME_MS)
        assertFalse(host.shouldExit(now = now + 1_000, inUse = true))
    }
}
