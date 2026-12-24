package com.deepseek.novelvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 同步配置：默认值就是已建好的私有仓库与固定路径，改完持久化。 */
class SyncSettingsTest {

    private val storage = InMemorySyncStore()

    @Test
    fun defaultsPointAtPrivateRepoAndFixedPath() {
        val config = PreferencesSyncSettings(storage).config.value

        assertEquals("example-user", config.owner)
        assertEquals("novelvault-data", config.repo)
        assertEquals("main", config.branch)
        assertEquals("novelvault/bookshelf.json", config.path)
        assertEquals("example-user/novelvault-data", config.repoFullName)
        assertTrue(config.isConfigured)
    }

    @Test
    fun updatePersistsAndSurvivesNewInstance() {
        val settings = PreferencesSyncSettings(storage)

        settings.update("me", "my-data", "backup", "novelvault/bookshelf.json")

        assertEquals("me", settings.config.value.owner)
        assertEquals("my-data", settings.config.value.repo)
        assertEquals("backup", settings.config.value.branch)

        val reopened = PreferencesSyncSettings(storage)
        assertEquals("me", reopened.config.value.owner)
        assertEquals("backup", reopened.config.value.branch)
        assertEquals("novelvault/bookshelf.json", reopened.config.value.path)
    }

    @Test
    fun updateNormalizesWhitespaceAndSlashes() {
        val settings = PreferencesSyncSettings(storage)

        settings.update("  me  ", " my-data ", " dev ", " /backup/shelf.json/ ")

        val config = settings.config.value
        assertEquals("me", config.owner)
        assertEquals("my-data", config.repo)
        assertEquals("dev", config.branch)
        assertEquals("backup/shelf.json", config.path)
    }

    @Test
    fun blankFieldsFallBackToDefaults() {
        val settings = PreferencesSyncSettings(storage)

        settings.update("", "  ", "", "/")

        val config = settings.config.value
        assertEquals(SyncConfig.DEFAULT_OWNER, config.owner)
        assertEquals(SyncConfig.DEFAULT_REPO, config.repo)
        assertEquals(SyncConfig.DEFAULT_BRANCH, config.branch)
        assertEquals(SyncConfig.DEFAULT_PATH, config.path)
    }

    @Test
    fun resetRestoresDefaults() {
        val settings = PreferencesSyncSettings(storage)
        settings.update("other", "other-repo", "dev", "tmp/x.json")

        settings.reset()

        assertEquals(SyncConfig.DEFAULT_OWNER, settings.config.value.owner)
        assertEquals(SyncConfig.DEFAULT_PATH, PreferencesSyncSettings(storage).config.value.path)
    }

    @Test
    fun storedJunkFallsBackToDefaults() {
        storage.putString(SyncSettingsCodec.KEY_OWNER, "")
        storage.putString(SyncSettingsCodec.KEY_REPO, "   ")
        storage.putString(SyncSettingsCodec.KEY_BRANCH, "")

        val config = PreferencesSyncSettings(storage).config.value

        assertEquals(SyncConfig.DEFAULT_OWNER, config.owner)
        assertEquals(SyncConfig.DEFAULT_REPO, config.repo)
        assertEquals(SyncConfig.DEFAULT_BRANCH, config.branch)
    }

    // ---------- 可配置 owner/repo（t30） ----------

    @Test
    fun updateRepoTargetPersistsAndKeepsBranchAndPath() {
        val settings = PreferencesSyncSettings(storage)
        settings.update("old", "old-repo", "main", "novelvault/bookshelf.json")

        val validation = settings.updateRepoTarget("  NewOwner/new-repo  ")

        assertTrue(validation.isValid)
        assertEquals("NewOwner/new-repo", settings.config.value.repoFullName)
        assertEquals("main", settings.config.value.branch)
        assertEquals("novelvault/bookshelf.json", settings.config.value.path)

        val reopened = PreferencesSyncSettings(storage)
        assertEquals("NewOwner", reopened.config.value.owner)
        assertEquals("new-repo", reopened.config.value.repo)
        assertEquals("NewOwner/new-repo", reopened.config.value.repoFullName)
    }

    @Test
    fun invalidRepoTargetIsRejectedAndNotPersisted() {
        val settings = PreferencesSyncSettings(storage)
        settings.updateRepoTarget("good/repo")
        val before = storage.allStrings()

        val validation = settings.updateRepoTarget("-bad/repo")

        assertEquals(RepoIssue.INVALID, validation.issue)
        assertEquals("good/repo", settings.config.value.repoFullName)
        assertEquals("非法值不得写存储", before, storage.allStrings())
        assertEquals("good", PreferencesSyncSettings(storage).config.value.owner)
        assertEquals("repo", PreferencesSyncSettings(storage).config.value.repo)
    }

    @Test
    fun emptyRepoTargetIsRejectedAndNotPersisted() {
        val settings = PreferencesSyncSettings(storage)
        val before = storage.allStrings()

        val validation = settings.updateRepoTarget("   ")

        assertEquals(RepoIssue.EMPTY, validation.issue)
        assertEquals(SyncConfig.DEFAULT_REPO_FULL_NAME, settings.config.value.repoFullName)
        assertEquals(before, storage.allStrings())
    }

    @Test
    fun resetAfterCustomTargetRestoresDefaultRepo() {
        val settings = PreferencesSyncSettings(storage)
        settings.updateRepoTarget("other/other-repo")

        settings.reset()

        assertEquals(SyncConfig.DEFAULT_REPO_FULL_NAME, settings.config.value.repoFullName)
        assertEquals(
            SyncConfig.DEFAULT_REPO_FULL_NAME,
            PreferencesSyncSettings(storage).config.value.repoFullName,
        )
    }

    @Test
    fun storedCustomRepoValuesSurviveReopen() {
        storage.putString(SyncSettingsCodec.KEY_OWNER, "existing-owner")
        storage.putString(SyncSettingsCodec.KEY_REPO, "existing.repo")

        val config = PreferencesSyncSettings(storage).config.value

        assertEquals("existing-owner", config.owner)
        assertEquals("existing.repo", config.repo)
        assertEquals("existing-owner/existing.repo", config.repoFullName)
        assertTrue(config.isConfigured)
    }

    @Test
    fun invalidStoredRepoMakesConfigUnconfigured() {
        storage.putString(SyncSettingsCodec.KEY_OWNER, "bad owner")
        storage.putString(SyncSettingsCodec.KEY_REPO, "repo")

        val config = PreferencesSyncSettings(storage).config.value

        assertEquals("bad owner", config.owner)
        assertFalse("非法存储值不能算已配置", config.isConfigured)
    }
}
