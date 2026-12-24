package com.deepseek.novelvault.ui.detail

import com.deepseek.novelvault.data.repo.NovelRepository

/**
 * 表单 → 仓库的唯一保存入口（新建 create / 编辑 update）。
 *
 * 抽成 suspend 纯函数是为了让 JVM 单测能直接验证「新建模式保存即插入」，
 * 不必启动 Compose/Android 主线程。
 */
internal suspend fun persistNovelForm(
    form: NovelFormState,
    repository: NovelRepository,
): EditSaveOutcome {
    val draft = form.toDraft()
    val id = form.novelId
    val result = if (id == null) {
        repository.create(draft)
    } else {
        repository.update(id, draft)
    }
    return result.toEditSaveOutcome(created = id == null)
}
