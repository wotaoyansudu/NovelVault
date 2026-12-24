package com.deepseek.novelvault.data.cover

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * 封面文件存储（docs/02 §4）：文件名 = sha1(url) + .jpg，文件只落在 filesDir/covers。
 * 接口化是为了让仓库层在单测里替换为不碰磁盘的假实现。
 */
interface CoverFileStore {
    fun fileNameFor(url: String): String

    /** 删除失败只记日志，不影响数据库事务。 */
    fun delete(fileName: String): Boolean
}

object CoverFileNames {

    fun sha1Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> String.format(Locale.ROOT, "%02x", byte.toInt() and 0xFF) }
    }

    fun fileNameFor(url: String): String = sha1Hex(url) + ".jpg"

    /** 只接受裸文件名，防止从 DB 里的脏数据拼出目录穿越路径。 */
    fun isValidFileName(fileName: String): Boolean =
        fileName.isNotBlank() &&
            fileName == File(fileName).name &&
            !fileName.contains("..") &&
            fileName.endsWith(".jpg")
}

class FileCoverStore(coversDir: File) : CoverFileStore {

    private val directory = coversDir.apply { mkdirs() }

    override fun fileNameFor(url: String): String = CoverFileNames.fileNameFor(url)

    override fun delete(fileName: String): Boolean {
        if (!CoverFileNames.isValidFileName(fileName)) return false
        val file = File(directory, fileName)
        return file.isFile && file.delete()
    }
}