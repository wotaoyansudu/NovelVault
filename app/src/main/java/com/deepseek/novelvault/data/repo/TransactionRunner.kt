package com.deepseek.novelvault.data.repo

import androidx.room.withTransaction
import com.deepseek.novelvault.data.db.AppDatabase

/** Room 事务模板（docs/02 §2.5：所有写操作包在 withTransaction 里）。接口化便于单测替换。 */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

class RoomTransactionRunner(private val database: AppDatabase) : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = database.withTransaction { block() }
}
