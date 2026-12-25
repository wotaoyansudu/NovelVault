package com.deepseek.novelvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** owner/repo 格式校验：合法/非法、拆分、长度边界。 */
class GitHubRepoTargetTest {

    @Test
    fun defaultRepoIsValidAndSplits() {
        val validation = GitHubRepoTarget.validate("example-user/novelvault-data")

        assertTrue(validation.isValid)
        assertEquals(RepoIssue.NONE, validation.issue)
        assertEquals("example-user", validation.owner)
        assertEquals("novelvault-data", validation.repo)
        assertEquals("example-user/novelvault-data", validation.fullName)
    }

    @Test
    fun acceptsAllowedCharacters() {
        listOf(
            "a/b",
            "Owner123/repo_1",
            "me/my.data",
            "my-org/my-repo",
            "A1/b.c_d-e",
        ).forEach { raw ->
            val validation = GitHubRepoTarget.validate(raw)
            assertTrue("应合法：$raw", validation.isValid)
            assertEquals("应保留原值：$raw", raw, validation.fullName)
        }
    }

    @Test
    fun acceptsMaxLengths() {
        val owner39 = "a" + "b".repeat(38)
        val repo100 = "r".repeat(100)
        assertTrue(GitHubRepoTarget.validate(owner39 + "/" + repo100).isValid)
    }

    @Test
    fun rejectsEmptyAndBlank() {
        listOf(null, "", "   ", "\t\n").forEach { raw ->
            val validation = GitHubRepoTarget.validate(raw)
            assertEquals("空值应单独分类：$raw", RepoIssue.EMPTY, validation.issue)
            assertFalse(validation.isValid)
        }
    }

    @Test
    fun rejectsMalformedTargets() {
        listOf(
            "owner",
            "owner/",
            "/repo",
            "owner/repo/extra",
            "-owner/repo",
            "owner-/repo",
            "owner/re po",
            "owner/repo\n",
            "中文/repo",
            "owner/répo",
            "owner/" + "r".repeat(101),
            "a".repeat(40) + "/repo",
        ).forEach { raw ->
            val validation = GitHubRepoTarget.validate(raw)
            assertEquals("应判非法：$raw", RepoIssue.INVALID, validation.issue)
            assertFalse(validation.isValid)
        }
    }

    @Test
    fun isValidRejectsBlankPair() {
        assertFalse(GitHubRepoTarget.isValid("", ""))
        assertFalse(GitHubRepoTarget.isValid("  ", "repo"))
        assertTrue(GitHubRepoTarget.isValid(" owner ", " repo "))
    }

    @Test
    fun combineTrimsBothSegments() {
        assertEquals("owner/repo", GitHubRepoTarget.combine(" owner ", " repo "))
    }
}
