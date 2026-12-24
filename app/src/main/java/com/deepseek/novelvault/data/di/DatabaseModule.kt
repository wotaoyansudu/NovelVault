package com.deepseek.novelvault.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.deepseek.novelvault.core.time.Clock
import com.deepseek.novelvault.core.time.SystemEpochClock
import com.deepseek.novelvault.data.cover.CoverFileStore
import com.deepseek.novelvault.data.cover.FileCoverStore
import com.deepseek.novelvault.data.db.AppDatabase
import com.deepseek.novelvault.data.db.DatabaseContract
import com.deepseek.novelvault.data.db.NovelDao
import com.deepseek.novelvault.data.db.NovelTagDao
import com.deepseek.novelvault.data.db.SourceDao
import com.deepseek.novelvault.data.db.SourceSeed
import com.deepseek.novelvault.data.db.TagDao
import com.deepseek.novelvault.data.repo.RoomTransactionRunner
import com.deepseek.novelvault.data.repo.TransactionRunner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** data 层的 Hilt 装配：单例数据库、DAO、事务模板、时钟与封面存储。 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, DatabaseContract.NAME)
            // docs/02 §2.1：开启 WAL。
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(SourceSeedCallback)
            .build()

    @Provides
    fun provideSourceDao(database: AppDatabase): SourceDao = database.sourceDao()

    @Provides
    fun provideNovelDao(database: AppDatabase): NovelDao = database.novelDao()

    @Provides
    fun provideTagDao(database: AppDatabase): TagDao = database.tagDao()

    @Provides
    fun provideNovelTagDao(database: AppDatabase): NovelTagDao = database.novelTagDao()

    @Provides
    @Singleton
    fun provideTransactionRunner(database: AppDatabase): TransactionRunner =
        RoomTransactionRunner(database)

    @Provides
    @Singleton
    fun provideClock(): Clock = SystemEpochClock

    @Provides
    @Singleton
    fun provideCoverFileStore(@ApplicationContext context: Context): CoverFileStore =
        FileCoverStore(File(context.filesDir, "covers"))
}

/**
 * 首次建库时写入 7 条预置来源（docs/04 §1）。
 *
 * 选择用 SupportSQLiteDatabase 而不是 DAO：onCreate 发生时依赖图还没准备好，
 * 而表结构此时已由 Room 建好；语句与参数都来自 [SourceSeed]，与文档口径同源。
 */
private object SourceSeedCallback : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) db.execSQL(SourceSeed.UPGRADE_SFACG_SQL)
    }

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        SourceSeed.INITIAL.forEach { seed ->
            db.execSQL(SourceSeed.INSERT_SQL, SourceSeed.seedArgs(seed))
        }
    }
}
