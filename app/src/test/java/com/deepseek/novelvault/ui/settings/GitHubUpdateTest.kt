package com.deepseek.novelvault.ui.settings

import org.junit.Assert.*
import org.junit.Test

class GitHubUpdateTest {
    @Test fun repositoryRequiresExplicitSelection() {
        val oldDefault = "wotaoyansudu/NovelVault"
        assertEquals("", GitHubUpdate.savedRepository(null, null))
        assertEquals("", GitHubUpdate.savedRepository(null, oldDefault))
        assertEquals("reader/books", GitHubUpdate.savedRepository(null, "reader/books"))
        assertEquals(oldDefault, GitHubUpdate.savedRepository(oldDefault, null))
        assertNull(GitHubUpdate.repository(""))
    }

    private val json = """{"tag_name":"v2.0.10","assets":[{"name":"debug.apk"},
        {"name":"app.apk","size":203,"browser_download_url":"https://github.com/user/repo/releases/download/v2.0.10/app.apk"}]}"""

    @Test fun repositoryAndVersion() {
        assertEquals("user/repo", GitHubUpdate.repository("https://github.com/user/repo/releases/latest"))
        assertNull(GitHubUpdate.repository("https://github.com.evil/user/repo"))
        assertEquals("v2.0.10", GitHubUpdate.parse("user/repo", json, "2.0.8")?.tag)
        assertNull(GitHubUpdate.parse("user/repo", json, "2.0.10"))
        assertNull(GitHubUpdate.parse("user/repo", json, "2.1.0"))
    }

    @Test fun rejectsUntrustedDownloads() {
        assertTrue(runCatching { GitHubUpdate.parse("user/other", json, "2.0.8") }.isFailure)
        assertTrue(runCatching { GitHubUpdate.parse("user/repo", json.replace("app.apk","debug.apk"), "2.0.8") }.isFailure)
    }
}
