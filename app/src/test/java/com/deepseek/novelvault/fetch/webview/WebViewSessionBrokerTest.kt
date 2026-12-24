package com.deepseek.novelvault.fetch.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

/**
 * 会话交接的配套状态：使用中计数（决定宿主 Activity 何时空闲退出）与退出入口（t11）。
 *
 * 这里只测不碰 WebView 的部分——正是「Activity 该不该退出」的全部判定依据。
 */
class WebViewSessionBrokerTest {

    private val token = Any()
    private val staleToken = Any()

    @After
    fun tearDown() {
        WebViewSessionBroker.detachExitHook(token)
        WebViewSessionBroker.detachExitHook(staleToken)
        repeat(8) { WebViewSessionBroker.endUse() }
    }

    @Test
    fun `退出钩子被请求时执行`() {
        var exits = 0
        WebViewSessionBroker.attachExitHook(token) { exits++ }

        WebViewSessionBroker.requestHostExit()

        assertEquals("抓取结束必须能让宿主退出（t11 的 ANR 根因）", 1, exits)
    }

    @Test
    fun `注销后不再被请求退出`() {
        var exits = 0
        WebViewSessionBroker.attachExitHook(token) { exits++ }
        WebViewSessionBroker.detachExitHook(token)

        WebViewSessionBroker.requestHostExit()

        assertEquals(0, exits)
    }

    @Test
    fun `旧宿主不能清掉新宿主的退出钩子`() {
        var oldExits = 0
        var newExits = 0
        WebViewSessionBroker.attachExitHook(staleToken) { oldExits++ }
        // 新 Activity 覆盖旧钩子（singleTop + noHistory 下旧实例的 onDestroy 可能后到）。
        WebViewSessionBroker.attachExitHook(token) { newExits++ }

        WebViewSessionBroker.detachExitHook(staleToken)
        WebViewSessionBroker.requestHostExit()

        assertEquals("旧实例的 detach 不能把新实例的钩子清掉", 1, newExits)
        assertEquals(0, oldExits)
    }

    @Test
    fun `使用中计数决定是否空闲`() {
        assertFalse("初始应视为空闲", WebViewSessionBroker.isInUse())

        WebViewSessionBroker.beginUse()
        assertTrue("加载期间宿主不能空闲退出", WebViewSessionBroker.isInUse())

        WebViewSessionBroker.endUse()
        assertFalse("加载结束即回到空闲", WebViewSessionBroker.isInUse())
    }

    @Test
    fun `重复结束使用不会变成负数`() {
        repeat(3) { WebViewSessionBroker.endUse() }
        WebViewSessionBroker.beginUse()
        assertTrue("计数下限为 0，否则一次 begin 就永远“使用中”", WebViewSessionBroker.isInUse())
        WebViewSessionBroker.endUse()
        assertFalse(WebViewSessionBroker.isInUse())
    }

    @Test
    fun `没有宿主时请求退出是安全的`() {
        WebViewSessionBroker.detachExitHook(token)
        // 不抛异常即可：抓取可能在宿主 Activity 还没建好时就失败了。
        WebViewSessionBroker.requestHostExit()
    }
}
