package com.deepseek.novelvault.data.backup

/** 备份/导入的可读错误（UI 直接展示 message）。 */
sealed class BackupException(message: String) : Exception(message)

class BackupParseException(message: String) : BackupException(message)

class BackupVersionTooNewException(val found: Int, val supported: Int) :
    BackupException("备份文件版本 " + found + " 高于当前支持的 " + supported + "，请升级 App 后再导入")

class BackupVersionTooOldException(val found: Int, val supported: Int) :
    BackupException("备份文件版本 " + found + " 过低，当前迁移器尚不支持（支持版本 " + supported + "）")

class BackupImportException(val novelIndex: Int, message: String) :
    BackupException("第 " + novelIndex + " 本书导入失败：" + message)
