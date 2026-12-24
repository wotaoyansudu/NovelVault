package com.deepseek.novelvault.fetch.model

/**
 * 抓取失败的五类原因（docs/02 §3.1）；M5 的 UI 每种错误都有独立文案与「手动填写」出口（T5.5）。
 * 继承 Exception 是为了能在协程里直接 throw / catch，而不是另造一套 Result 类型。
 */
sealed class FetchError(message: String) : Exception(message) {
    class Timeout : FetchError("搜索超时")
    class Network : FetchError("网络不可用")
    class Blocked : FetchError("站点要求人机验证")

    /**
     * 页面结构变化；也可携带更具体的可读原因（例如「不是番茄书籍链接」），
     * 默认文案保持与 docs/02 §3.1 一致。
     */
    class Parse(message: String = "页面结构已变化") : FetchError(message)
    class Empty(keyword: String) : FetchError("没有找到《$keyword》")
}
