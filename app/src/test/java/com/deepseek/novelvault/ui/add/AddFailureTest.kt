package com.deepseek.novelvault.ui.add

import com.deepseek.novelvault.fetch.model.FetchError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 五类失败态 → 文案与出口：不允许「只弹一个 Toast」或白屏。 */
class AddFailureTest {

    private fun failure(error: FetchError, mode: AddBookMode = AddBookMode.SEARCH, keyword: String = "") =
        AddFailures.fromError(error, mode, sourceName = "起点中文网", keyword = keyword)

    @Test
    fun 五类抓取失败一一映射到失败态() {
        val mappings = listOf(
            FetchError.Timeout() to AddFailureKind.TIMEOUT,
            FetchError.Blocked() to AddFailureKind.BLOCKED,
            FetchError.Network() to AddFailureKind.NETWORK,
            FetchError.Parse() to AddFailureKind.PARSE,
            FetchError.Empty("斗罗大陆") to AddFailureKind.EMPTY,
        )

        for ((error, kind) in mappings) {
            val mapped = failure(error)
            assertEquals(kind, mapped.kind)
            assertTrue("失败态必须有可读文案", mapped.message.isNotBlank())
        }
    }

    @Test
    fun 超时与网络都允许重试且都能转手动填写() {
        for (error in listOf(FetchError.Timeout(), FetchError.Network(), FetchError.Blocked())) {
            val mapped = failure(error)
            assertTrue(mapped.kind.name + " 应允许重试", mapped.canRetry)
            assertTrue(mapped.kind.name + " 应提供手动填写出口", mapped.canFillManually)
            assertFalse(mapped.kind.name + " 不该显示「换个关键词」", mapped.canChangeKeyword)
        }
    }

    @Test
    fun 无结果给换个关键词而不是重试() {
        val mapped = failure(FetchError.Empty("斗罗大陆"), keyword = "斗罗大陆")

        assertEquals(AddFailureKind.EMPTY, mapped.kind)
        assertFalse("同一个词重搜没有意义", mapped.canRetry)
        assertTrue(mapped.canChangeKeyword)
        assertTrue(mapped.canFillManually)
        assertTrue(mapped.message.contains("斗罗大陆"))
        assertTrue(mapped.message.contains("起点中文网"))
    }

    @Test
    fun 无结果在没有来源名时也能成句() {
        val mapped = AddFailures.fromError(FetchError.Empty("x"), AddBookMode.SEARCH, sourceName = "", keyword = "x")

        assertTrue(mapped.message.startsWith("没搜到"))
    }

    @Test
    fun 超时文案区分搜索与粘贴链接() {
        val searching = failure(FetchError.Timeout(), AddBookMode.SEARCH)
        val parsing = failure(FetchError.Timeout(), AddBookMode.PASTE_LINK)

        assertTrue(searching.message.contains("搜索超时"))
        assertTrue(parsing.message.contains("详情页超时"))
    }

    @Test
    fun 解析失败在粘贴链接模式下换成链接专用文案() {
        val searching = failure(FetchError.Parse(), AddBookMode.SEARCH)
        val parsing = failure(FetchError.Parse("不是番茄书籍链接"), AddBookMode.PASTE_LINK)

        assertTrue(searching.message.contains("页面结构"))
        assertEquals("没能从该链接取到书籍信息", parsing.message)
        assertTrue(parsing.canRetry)
        assertTrue(parsing.canFillManually)
    }

    @Test
    fun 番茄链接非法不重试但可手动填写() {
        val mapped = AddFailures.invalidLink()

        assertEquals(AddFailureKind.INVALID_LINK, mapped.kind)
        assertFalse("没发请求，重试没有意义", mapped.canRetry)
        assertFalse(mapped.canChangeKeyword)
        assertTrue(mapped.canFillManually)
        assertTrue(mapped.message.contains("fanqienovel.com/page/"))
        assertTrue(mapped.message.contains("番茄"))
    }

    @Test
    fun 每种失败态都提供手动填写出口() {
        val all = listOf(
            failure(FetchError.Timeout()),
            failure(FetchError.Blocked()),
            failure(FetchError.Network()),
            failure(FetchError.Parse()),
            failure(FetchError.Empty("x")),
            AddFailures.invalidLink(),
        )

        assertTrue(all.all { it.canFillManually })

        // 抓取类失败还必须有「重试」或「换个关键词」之一；链接非法不发请求，只留手动出口。
        val fetchFailures = all.filter { it.kind != AddFailureKind.INVALID_LINK }
        assertEquals(5, fetchFailures.size)
        assertTrue(fetchFailures.all { it.canRetry || it.canChangeKeyword })
    }
}
