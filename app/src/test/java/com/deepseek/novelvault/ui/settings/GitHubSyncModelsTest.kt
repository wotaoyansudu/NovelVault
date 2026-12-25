package com.deepseek.novelvault.ui.settings

import com.deepseek.novelvault.data.sync.SyncConfig
import com.deepseek.novelvault.data.sync.SyncErrorKind
import com.deepseek.novelvault.data.sync.SyncState
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「GitHub 备份」分组的纯逻辑测试（无 Robolectric）：
 * 状态机（未配置/已配置/上次结果）、Token 校验、三动作启用条件、格式化。
 */
class GitHubSyncModelsTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    // ---------- 状态机 ----------

    @Test
    fun `没有 token 时永远是未配置`() {
        assertEquals(
            GitHubSyncStatus.NOT_CONFIGURED,
            githubSyncStatus(SyncConfig(owner = "example-user", repo = "novelvault-data"), hasToken = false),
        )
    }

    @Test
    fun `有 token 且配置齐全时是已配置`() {
        assertEquals(
            GitHubSyncStatus.READY,
            githubSyncStatus(SyncConfig(owner = "example-user", repo = "novelvault-data"), hasToken = true),
        )
    }

    @Test
    fun `配置缺项时即便有 token 也算未配置`() {
        val broken = SyncConfig(owner = "", repo = "novelvault-data")
        assertEquals(GitHubSyncStatus.NOT_CONFIGURED, githubSyncStatus(broken, hasToken = true))
    }

    @Test
    fun `上次同步摘要区分成功与失败`() {
        val success = SyncState(
            lastSyncAtMillis = millis(2026, 11, 25, 18, 40),
            success = true,
            sizeBytes = 12_700,
            message = "已上传到 example-user/novelvault-data",
        )
        val summary = summarizeLastSync(success, nowMillis = millis(2026, 12, 1, 9, 0), zone = zone)
        assertNotNull(summary)
        assertEquals("11-25 18:40", summary!!.timeText)
        assertTrue(summary.success)
        assertEquals("12.4 KB", summary.sizeText)
        assertEquals("已上传到 example-user/novelvault-data", summary.message)

        val failure = success.copy(success = false, sizeBytes = 0, message = "网络连接失败：超时")
        val failedSummary = summarizeLastSync(failure, nowMillis = millis(2026, 12, 1, 9, 0), zone = zone)
        assertFalse(failedSummary!!.success)
        assertEquals("0 B", failedSummary.sizeText)
        assertEquals("网络连接失败：超时", failedSummary.message)
    }

    @Test
    fun `从未同步返回空摘要`() {
        assertNull(summarizeLastSync(null, nowMillis = millis(2026, 11, 25, 18, 40), zone = zone))
    }

    // ---------- Token 校验与掩码 ----------

    @Test
    fun `空与空白 token 判为空`() {
        assertEquals(TokenIssue.EMPTY, validateTokenDraft(null))
        assertEquals(TokenIssue.EMPTY, validateTokenDraft(""))
        assertEquals(TokenIssue.EMPTY, validateTokenDraft("    "))
    }

    @Test
    fun `过短 token 单独提示`() {
        assertEquals(TokenIssue.TOO_SHORT, validateTokenDraft("ghp_1234567890"))
        assertEquals(TokenIssue.TOO_SHORT, validateTokenDraft("a".repeat(GITHUB_TOKEN_MIN_LENGTH - 1)))
    }

    @Test
    fun `达到下限即通过且首尾空白会被忽略`() {
        assertEquals(TokenIssue.NONE, validateTokenDraft("a".repeat(GITHUB_TOKEN_MIN_LENGTH)))
        assertEquals(TokenIssue.NONE, validateTokenDraft("  ghp_" + "x".repeat(36) + "  "))
    }

    @Test
    fun `掩码只暴露末四位`() {
        assertNull(maskTokenTail(null))
        assertNull(maskTokenTail("   "))
        assertEquals("••••3f2a", maskTokenTail("ghp_abcdefghijklmnopqrstuvwxyz013f2a"))
        assertEquals("••••abc", maskTokenTail("abc"))
    }

    // ---------- 三动作启用条件 ----------

    @Test
    fun `未保存 token 时三个动作都禁用而保存可用`() {
        val actions = githubSyncActions(
            hasToken = false,
            config = SyncConfig(owner = "example-user", repo = "novelvault-data"),
            busy = null,
            tokenIssue = TokenIssue.NONE,
        )
        assertFalse(actions.testConnection)
        assertFalse(actions.upload)
        assertFalse(actions.restore)
        assertTrue(actions.saveToken)
        assertFalse(actions.clearToken)
    }

    @Test
    fun `草稿为空时保存不可用`() {
        val actions = githubSyncActions(
            hasToken = false,
            config = SyncConfig(owner = "example-user", repo = "novelvault-data"),
            busy = null,
            tokenIssue = TokenIssue.EMPTY,
        )
        assertFalse(actions.saveToken)
    }

    @Test
    fun `已配置空闲时三个动作与清除都可用`() {
        val actions = githubSyncActions(
            hasToken = true,
            config = SyncConfig(owner = "example-user", repo = "novelvault-data"),
            busy = null,
            tokenIssue = TokenIssue.NONE,
        )
        assertTrue(actions.testConnection)
        assertTrue(actions.upload)
        assertTrue(actions.restore)
        assertTrue(actions.clearToken)
    }

    @Test
    fun `任一动作进行中整组禁用`() {
        for (busy in GitHubSyncAction.entries) {
            val actions = githubSyncActions(
                hasToken = true,
                config = SyncConfig(owner = "example-user", repo = "novelvault-data"),
                busy = busy,
                tokenIssue = TokenIssue.NONE,
            )
            assertFalse("busy=" + busy, actions.testConnection)
            assertFalse("busy=" + busy, actions.upload)
            assertFalse("busy=" + busy, actions.restore)
            assertFalse("busy=" + busy, actions.saveToken)
            assertFalse("busy=" + busy, actions.clearToken)
        }
    }

    @Test
    fun `配置缺项时动作禁用`() {
        val actions = githubSyncActions(
            hasToken = true,
            config = SyncConfig(path = ""),
            busy = null,
            tokenIssue = TokenIssue.NONE,
        )
        assertFalse(actions.testConnection)
        assertFalse(actions.upload)
        assertFalse(actions.restore)
    }

    // ---------- 格式化与 URL ----------

    @Test
    fun `文件大小按档位格式化`() {
        assertEquals("0 B", formatFileSize(0))
        assertEquals("512 B", formatFileSize(512))
        assertEquals("1.0 KB", formatFileSize(1024))
        assertEquals("12.4 KB", formatFileSize(12_700))
        assertEquals("2.0 MB", formatFileSize(2 * 1024 * 1024))
    }

    @Test
    fun `同年只显示月日跨年补年份`() {
        assertEquals(
            "11-25 18:40",
            formatSyncTime(millis(2026, 11, 25, 18, 40), millis(2026, 12, 1, 9, 0), zone),
        )
        assertEquals(
            "2025-11-25 18:40",
            formatSyncTime(millis(2025, 11, 25, 18, 40), millis(2026, 12, 1, 9, 0), zone),
        )
    }

    @Test
    fun `gitHub 文件页 URL 使用固定四段`() {
        assertEquals(
            "https://github.com/example-user/novelvault-data/blob/main/novelvault/bookshelf.json",
            githubFileUrl(SyncConfig(owner = "example-user", repo = "novelvault-data")),
        )
    }

    @Test
    fun `只有 404 未上传按空态处理`() {
        assertTrue(isNotUploaded(SyncErrorKind.NOT_UPLOADED))
        assertFalse(isNotUploaded(SyncErrorKind.NOT_FOUND))
        assertFalse(isNotUploaded(SyncErrorKind.UNAUTHORIZED))
        assertFalse(isNotUploaded(SyncErrorKind.NETWORK))
    }

    @Test
    fun `每种错误类型都有独立文案`() {
        val labels = SyncErrorKind.entries.map { syncErrorLabelRes(it) }.toSet()
        assertEquals(SyncErrorKind.entries.size, labels.size)
        assertFalse(labels.contains(0))
    }
}