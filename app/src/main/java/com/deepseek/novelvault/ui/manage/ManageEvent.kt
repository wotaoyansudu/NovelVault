package com.deepseek.novelvault.ui.manage

/** 管理页一次性提示（错误统一走这里，页面不崩溃）。 */
sealed interface ManageEvent {
    data class Error(val kind: ManageErrorKind) : ManageEvent
}
