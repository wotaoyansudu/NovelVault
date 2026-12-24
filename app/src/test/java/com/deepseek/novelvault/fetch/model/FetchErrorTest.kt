package com.deepseek.novelvault.fetch.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约测试：FetchError 五类错误齐备（docs/02 §3.1），UI 五种文案各有出口。 */
class FetchErrorTest {

    @Test
    fun `五类抓取错误齐备且可区分`() {
        val errors: List<FetchError> = listOf(
            FetchError.Timeout(),
            FetchError.Network(),
            FetchError.Blocked(),
            FetchError.Parse(),
            FetchError.Empty("诡秘之主"),
        )

        assertEquals(5, errors.map { it::class }.toSet().size)
        assertEquals("搜索超时", errors[0].message)
        assertEquals("网络不可用", errors[1].message)
        assertEquals("站点要求人机验证", errors[2].message)
        assertEquals("页面结构已变化", errors[3].message)
        assertTrue(errors[4].message!!.contains("诡秘之主"))
    }
}
