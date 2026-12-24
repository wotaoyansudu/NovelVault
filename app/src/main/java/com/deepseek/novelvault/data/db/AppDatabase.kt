package com.deepseek.novelvault.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/** 数据库契约：文件名与 schema 版本集中一处，构建脚本、日志与迁移测试都引用它。 */
object DatabaseContract {
    /** docs/02 §2.1：单库 novelvault.db。 */
    const val NAME: String = "novelvault.db"

    /** 初始 schema 版本；升版必须同时提供 Migration。 */
    const val VERSION: Int = 2
}

/**
 * novelvault.db 的 Room 入口（docs/04 §1~§3、§9）。
 *
 * - v1 含 sources / novels / tags / novel_tags 四表与全部索引、外键。
 * - 不开启 destructive fallback：缺迁移时宁可启动失败暴露问题，也不静默清空用户数据。
 * - exportSchema = true，app/schemas/.../<version>.json 是评审与迁移测试的基准。
 *
 * 说明：M0 阶段 v1 只有 sources 表，属于预发布脚手架（无任何已安装版本），
 * 因此 M1 直接把 v1 补全为 docs 规定的完整初始 schema，而不是引入一次多余的 1→2 迁移。
 */
@Database(
    entities = [
        SourceEntity::class,
        NovelEntity::class,
        TagEntity::class,
        NovelTagEntity::class,
    ],
    version = DatabaseContract.VERSION,
    exportSchema = true,
    autoMigrations = [androidx.room.AutoMigration(from = 1, to = 2, spec = ReadingMigration::class)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun coverDao(): CoverDao

    abstract fun sourceDao(): SourceDao

    abstract fun novelDao(): NovelDao

    abstract fun tagDao(): TagDao

    abstract fun novelTagDao(): NovelTagDao
}

class ReadingMigration : androidx.room.migration.AutoMigrationSpec {
    override fun onPostMigrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("UPDATE novels SET read_state = 3 WHERE finished_at IS NOT NULL")
    }
}
