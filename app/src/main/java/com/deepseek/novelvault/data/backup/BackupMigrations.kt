package com.deepseek.novelvault.data.backup

/**
 * 旧版本备份迁移占位（docs/02 §5.2 规则 1：低版本走迁移函数）。
 * 当前只有 schemaVersion=1；<1 的版本没有可迁移路径，抛可读错误。
 */
object BackupMigrations {

    fun migrate(document: BackupDocument): BackupDocument {
        if (document.schemaVersion == BackupJson.SCHEMA_VERSION) return document
        throw BackupVersionTooOldException(document.schemaVersion, BackupJson.SCHEMA_VERSION)
    }
}
