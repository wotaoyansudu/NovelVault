package com.deepseek.novelvault.data.repo

import com.deepseek.novelvault.core.text.FieldIssue

/** 数据层可预期的领域错误；UI 负责翻译成中文提示。 */
sealed class DataError(message: String) : Exception(message)

class NovelValidationException(val issues: List<FieldIssue>) :
    DataError("小说字段校验未通过：" + issues.joinToString { it.code })

class DuplicateNovelException(val existingNovelId: Long?) : DataError("同来源同书名同作者的书已存在")

class NovelNotFoundException(val novelId: Long) : DataError("小说不存在：" + novelId)

class SourceNotFoundException(val sourceId: Long) : DataError("来源不存在：" + sourceId)

class DuplicateSourceNameException(val name: String) : DataError("来源重名：" + name)

class SourceInUseException(val sourceId: Long, val bookCount: Int) :
    DataError("来源下还有 " + bookCount + " 本书，需先迁移")

class BuiltInSourceNotDeletableException(val sourceId: Long) :
    DataError("预置来源不可删除：" + sourceId)

class DuplicateTagNameException(val name: String) : DataError("标签重名：" + name)

class TagValidationException(val issues: List<FieldIssue>) :
    DataError("标签字段校验未通过：" + issues.joinToString { it.code })
