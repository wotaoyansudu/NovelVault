package com.deepseek.novelvault.data.sync

/**
 * 仓库目标（owner/repo）的格式校验与拆分。
 *
 * 用户决策 2026-11-27：GitHub 仓库改为可配置，但分支 main、路径
 * novelvault/bookshelf.json 仍固定；这里只负责「owner/repo」这一个字符串。
 *
 * 规则与 GitHub 账号/仓库名一致（见任务约束）：
 * - owner：字母或数字开头与结尾，中间可含连字符，总长 1~39；
 * - repo：字母、数字、点、下划线、连字符，长度 1~100；
 * - 必须且只能有一个 "/"；控制字符（含尾随换行）一律非法。
 */
enum class RepoIssue { NONE, EMPTY, INVALID }

data class RepoValidation(
    val issue: RepoIssue,
    val owner: String = "",
    val repo: String = "",
) {
    val isValid: Boolean get() = issue == RepoIssue.NONE

    val fullName: String
        get() = if (owner.isEmpty() && repo.isEmpty()) "" else owner + "/" + repo
}

object GitHubRepoTarget {

    // 用 \z 而非 $：Java 的 $ 允许匹配「末尾换行符之前」，会让 "owner/repo\n" 漏过。
    // owner 的首尾都必须是字母/数字（GitHub 用户名不能以 - 结尾）。
    val PATTERN: Regex = Regex(
        "^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?/[A-Za-z0-9._-]{1,100}\\z",
    )

    /** 空串与「格式不对」分开返回，UI 才能给不同提示；不抛异常。 */
    fun validate(raw: String?): RepoValidation {
        val text = raw.orEmpty()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return RepoValidation(RepoIssue.EMPTY)
        // 空白整串按 EMPTY 处理；但夹带换行/制表等控制字符的「非空」值必须判非法。
        if (text.any { it.isISOControl() }) return RepoValidation(RepoIssue.INVALID)
        if (!PATTERN.matches(trimmed)) return RepoValidation(RepoIssue.INVALID)
        val slash = trimmed.indexOf('/')
        return RepoValidation(
            issue = RepoIssue.NONE,
            owner = trimmed.substring(0, slash),
            repo = trimmed.substring(slash + 1),
        )
    }

    fun isValid(owner: String, repo: String): Boolean =
        validate(combine(owner, repo)).isValid

    fun combine(owner: String, repo: String): String = owner.trim() + "/" + repo.trim()
}
