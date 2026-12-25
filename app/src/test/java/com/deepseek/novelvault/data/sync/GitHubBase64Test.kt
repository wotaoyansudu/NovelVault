package com.deepseek.novelvault.data.sync

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** base64 往返（含中文与 GitHub 的折行格式）。 */
class GitHubBase64Test {

    @Test
    fun roundTripsAsciiText() {
        assertEquals("{\"schemaVersion\":1}", GitHubBase64.decode(GitHubBase64.encode("{\"schemaVersion\":1}")))
    }

    @Test
    fun roundTripsChineseText() {
        val json = "{\"title\":\"三体\",\"review\":\"黑暗森林法则\"}"
        assertEquals(json, GitHubBase64.decode(GitHubBase64.encode(json)))
    }

    @Test
    fun encodeMatchesStandardBase64OfUtf8Bytes() {
        val text = "书迹 NovelVault"
        assertEquals(
            Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)),
            GitHubBase64.encode(text),
        )
    }

    @Test
    fun decodeToleratesLineBreaksAddedByGitHub() {
        val text = "{\"a\":1}"
        val encoded = GitHubBase64.encode(text)
        val wrapped = encoded.chunked(4).joinToString("\n")
        assertTrue(wrapped.contains("\n"))
        assertEquals(text, GitHubBase64.decode(wrapped))
    }

    @Test
    fun decodeRejectsNonBase64Payload() {
        val error = expectSyncException(SyncErrorKind.PARSE) {
            GitHubBase64.decode("%%%not-base64%%%")
        }
        assertTrue(error.message!!.contains("base64"))
    }
}
